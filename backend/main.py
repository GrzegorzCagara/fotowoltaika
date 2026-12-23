from contextlib import asynccontextmanager
from datetime import date, datetime, timedelta, time, timezone
from zoneinfo import ZoneInfo
import asyncio
import logging
import threading
import time
from fastapi import FastAPI, APIRouter, Depends, HTTPException, Query
from fastapi.responses import Response
from auth import verify_api_token, verify_control_token
from sqlalchemy import text
from models import Base, TelemetryRaw, DailyEnergyStats, DailyBatteryHealth, BackfillState
from collector import DeyeCollector, DATABASE_URL, engine, SessionLocal, backfill_grid_charge_stats
from energy_flow import (
    ETA_CH,
    ETA_DIS,
    ETA_PV,
    ENERGY_FLOW_ESTIMATE_NOTE,
    battery_period_metrics,
    house_consumption_ac_kwh,
    inverter_period_metrics,
    is_inverter_measured,
)
from g12w_calculator import G12WCalculator
from advisor import NightChargingAdvisor
from charge_shadow import REFRESH_INTERVAL_S as PLAN_REFRESH_INTERVAL_S, ChargePlanService, Rates
from diagnostics import SystemDiagnostics
from forecast import PVForecaster
from inverter_control import AUTO, ControlError, InverterControl
from inverter_link import InverterLink, LifetimeDischarge
from battery_range import BatteryRangeCalculator
from equipment import build_voltage_snapshot
from energy_prices import build_sales_snapshot, export_value_pln, refresh_sales_data
from report import build_report_pdf
from battery_stats import battery_stats
from battery_health import BatteryHealthTracker, backfill_battery_health

# Initialize database session using the single shared SQLite engine
# (WAL + busy_timeout are configured in collector.py).
Base.metadata.create_all(bind=engine)


def _ensure_daily_pv_columns(bind):
    """Add the per-string PV columns to an existing daily_energy_stats table."""
    with bind.connect() as conn:
        columns = [row[1] for row in conn.execute(text("PRAGMA table_info(daily_energy_stats)")).fetchall()]
        if not columns:
            return
        for col in (
            "pv1_kwh",
            "pv2_kwh",
            "grid_battery_charge_t1_kwh",
            "grid_battery_charge_t2_kwh",
            "battery_from_grid_kwh",
            "grid_charge_pool_kwh",
        ):
            if col not in columns:
                conn.execute(text(f"ALTER TABLE daily_energy_stats ADD COLUMN {col} FLOAT DEFAULT 0.0"))
        conn.commit()


_ensure_daily_pv_columns(engine)
SessionLocalMaker = SessionLocal
calculator = G12WCalculator()
forecaster = PVForecaster()
advisor = NightChargingAdvisor(forecaster=forecaster)
range_calculator = BatteryRangeCalculator(battery_capacity_kwh=16.0, reserve_soc=15.0)
health_tracker = BatteryHealthTracker(
    capacity_kwh=16.0,
    nominal_cycles=6000,
    eol_soh_pct=80.0
)
diagnostics = SystemDiagnostics(battery_capacity_kwh=16.0, health_tracker=health_tracker)

# Tariff rates (brutto PLN/kWh) - single source of truth for bills.
# G11 from invoice; G12W provisional until the first invoice arrives.
RATE_T1 = 1.29
RATE_T2 = 0.68
RATE_G11 = 1.09

# Below this length dSOC noise dominates the round-trip figure (PLAN-obliczenia.md 9.3),
# so short ranges use a rolling window ending on the same day.
MIN_EFFICIENCY_DAYS = 7
EFFICIENCY_WINDOW_DAYS = 30

STALE_AFTER_S = 300

REFRESH_INTERVAL_S = 20 * 60
CONTROL_INTERVAL_S = 30

WARSAW = ZoneInfo("Europe/Warsaw")
logger = logging.getLogger("DeyeMonitor")


charge_plan_service = ChargePlanService(SessionLocal, forecaster, G12WCalculator(), Rates(RATE_T1, RATE_T2))
inverter_link = InverterLink()
lifetime_discharge = LifetimeDischarge(inverter_link)
inverter_control = InverterControl(SessionLocal, charge_plan_service, inverter_link)


def _localize_utc(ts):
    """Convert a naive UTC datetime (as stored in SQLite) to Warsaw time."""
    return ts.replace(tzinfo=timezone.utc).astimezone(WARSAW)


def _local_today():
    """Current calendar date in Warsaw, independent of server timezone."""
    return datetime.now(WARSAW).date()


def _local_day_bounds_utc(day):
    """Naive-UTC [start, end) bounds for a Warsaw local calendar day."""
    start_local = datetime.combine(day, datetime.min.time()).replace(tzinfo=WARSAW)
    end_local = datetime.combine(day + timedelta(days=1), datetime.min.time()).replace(tzinfo=WARSAW)
    return (
        start_local.astimezone(timezone.utc).replace(tzinfo=None),
        end_local.astimezone(timezone.utc).replace(tzinfo=None),
    )


def _pv_actual_w_by_hour(db, target_date):
    """Average produced PV power (W) per delivery hour for the given local day.

    TODAY's real production curve, used by the app to overlay "rzeczywista"
    (solid) over the forecast (dashed) without them being identical.
    """
    midnight_local = datetime.combine(target_date, datetime.min.time()).replace(tzinfo=WARSAW)
    start_utc = midnight_local.astimezone(timezone.utc).replace(tzinfo=None)

    rows = (
        db.query(TelemetryRaw)
        .filter(TelemetryRaw.timestamp >= start_utc, TelemetryRaw.timestamp < start_utc + timedelta(days=1, hours=4))
        .order_by(TelemetryRaw.timestamp.asc())
        .all()
    )

    buckets = {}
    for r in rows:
        local = r.timestamp.replace(tzinfo=timezone.utc).astimezone(WARSAW)
        if local.date() != target_date:
            continue
        b = buckets.setdefault(local.hour, [0.0, 0])
        b[0] += (r.pv1_power or 0.0) + (r.pv2_power or 0.0)
        b[1] += 1

    return {h: round(sums / cnt) for h, (sums, cnt) in buckets.items() if cnt > 0}

MAX_HOURLY_POWER_GAP_S = 600


def _house_power_ac_w(row, inverter_measured=False):
    """Instantaneous AC-side house load from the inverter power registers.

    Mirrors house_consumption_ac_kwh() so the hourly chart does not use the
    derived register 653 (which mixes DC battery flow with AC grid flow).
    """
    pv_w = (row.pv1_power or 0.0) + (row.pv2_power or 0.0)
    bat_w = row.battery_power or 0.0
    grid_w = row.grid_power or 0.0
    if inverter_measured and row.inverter_power is not None:
        return max(0.0, row.inverter_power + grid_w)
    return max(0.0, (
        pv_w * ETA_PV
        + max(bat_w, 0.0) * ETA_DIS
        - max(-bat_w, 0.0) / ETA_CH
        + grid_w
    ))


def _hourly_power(db, target_date):
    """Average power and integrated energy per local delivery hour.

    Averages (W) feed the bars; energy (kWh) is integrated with the trapezoid
    rule only across real sample intervals (<= 600 s), so a partial hour or
    an isolated glitch sample is not counted as a full hour.
    """
    midnight_local = datetime.combine(target_date, datetime.min.time()).replace(tzinfo=WARSAW)
    start_utc = midnight_local.astimezone(timezone.utc).replace(tzinfo=None)

    rows = (
        db.query(TelemetryRaw)
        .filter(TelemetryRaw.timestamp >= start_utc, TelemetryRaw.timestamp < start_utc + timedelta(days=1, hours=4))
        .order_by(TelemetryRaw.timestamp.asc())
        .all()
    )

    day_stats = db.query(DailyEnergyStats).filter(DailyEnergyStats.date == target_date).first()
    inverter_measured = is_inverter_measured(day_stats)

    buckets = {}
    energies = {}
    prev_local = prev_pv = prev_house = None
    for r in rows:
        local = r.timestamp.replace(tzinfo=timezone.utc).astimezone(WARSAW)
        if local.date() != target_date:
            prev_local = None
            continue
        pv_w = (r.pv1_power or 0.0) + (r.pv2_power or 0.0)
        house_w = _house_power_ac_w(r, inverter_measured)
        b = buckets.setdefault(local.hour, [0.0, 0.0, 0])
        b[0] += pv_w
        b[1] += house_w
        b[2] += 1

        if prev_local is not None:
            gap = (local - prev_local).total_seconds()
            if 0 < gap <= MAX_HOURLY_POWER_GAP_S:
                mid_local = prev_local + (local - prev_local) / 2
                e = energies.setdefault(mid_local.hour, [0.0, 0.0])
                factor = gap / 3600000.0
                e[0] += ((prev_pv + pv_w) / 2.0) * factor
                e[1] += ((prev_house + house_w) / 2.0) * factor
        prev_local, prev_pv, prev_house = local, pv_w, house_w

    result = {}
    for h, (pv_sum, house_sum, cnt) in buckets.items():
        e = energies.get(h, (0.0, 0.0))
        result[h] = (pv_sum / cnt, house_sum / cnt, e[0], e[1])
    for h, e in energies.items():
        result.setdefault(h, (0.0, 0.0, e[0], e[1]))
    return result

def _soc_at(db, local_dt):
    """Battery SOC (%) nearest before the given local datetime, or None."""
    when_utc = local_dt.replace(tzinfo=WARSAW).astimezone(timezone.utc).replace(tzinfo=None)
    row = (
        db.query(TelemetryRaw.soc)
        .filter(TelemetryRaw.timestamp <= when_utc)
        .order_by(TelemetryRaw.timestamp.desc())
        .first()
    )
    return row.soc if row else None

def _house_ac_kwh(record):
    """Canonical AC-side house consumption for one DailyEnergyStats row."""
    if is_inverter_measured(record):
        return max(0.0, (
            record.pv_kwh + record.battery_discharge_kwh - record.battery_charge_kwh
            - record.inverter_loss_kwh
            + record.grid_import_t1_kwh + record.grid_import_t2_kwh - record.grid_export_kwh
        ))
    return house_consumption_ac_kwh(
        getattr(record, "pv_kwh", 0.0),
        getattr(record, "battery_charge_kwh", 0.0),
        getattr(record, "battery_discharge_kwh", 0.0),
        (getattr(record, "grid_import_t1_kwh", 0.0) or 0.0)
        + (getattr(record, "grid_import_t2_kwh", 0.0) or 0.0),
        getattr(record, "grid_export_kwh", 0.0),
    )


def _battery_metrics_for_range(db, d_from, d_to, records=None):
    """Battery metrics for a period from the canonical accounting helper.

    Losses and delta SOC use the requested range boundaries. The AC-to-AC
    efficiency applies the min-7-days rule: short ranges borrow the rolling
    window ending on d_to (PLAN-obliczenia.md 9.3).
    """
    if records is None:
        records = (
            db.query(DailyEnergyStats)
            .filter(DailyEnergyStats.date >= d_from, DailyEnergyStats.date <= d_to)
            .all()
        )
    soc_start, soc_end = _boundary_soc(db, d_from, d_to)
    metrics = battery_period_metrics(records, soc_start, soc_end)

    eff_from, eff_to = _efficiency_range(d_from, d_to)
    if (eff_from, eff_to) != (d_from, d_to):
        eff_records = (
            db.query(DailyEnergyStats)
            .filter(DailyEnergyStats.date >= eff_from, DailyEnergyStats.date <= eff_to)
            .all()
        )
        eff_soc_start, eff_soc_end = _boundary_soc(db, eff_from, eff_to)
        eff_metrics = battery_period_metrics(eff_records, eff_soc_start, eff_soc_end)
        metrics["battery_efficiency_pct"] = eff_metrics["battery_efficiency_pct"]
        metrics["battery_dc_efficiency_pct"] = eff_metrics["battery_dc_efficiency_pct"]
        metrics["battery_efficiency_soc_corrected"] = eff_metrics["battery_soc_corrected"]
        metrics["battery_efficiency_from"] = eff_from.isoformat()
        metrics["battery_efficiency_to"] = eff_to.isoformat()
    else:
        metrics["battery_efficiency_soc_corrected"] = metrics["battery_soc_corrected"]
        metrics["battery_efficiency_from"] = d_from.isoformat()
        metrics["battery_efficiency_to"] = d_to.isoformat()
    return metrics

def _savings_vs_no_pv(house_kwh, import_cost):
    """House bill on G11 without PV minus the actual import bill (export excluded)."""
    return house_kwh * RATE_G11 - import_cost


def _energy_flow_totals(records):
    grid_charge_t1 = sum((getattr(r, "grid_battery_charge_t1_kwh", 0.0) or 0.0) for r in records)
    grid_charge_t2 = sum((getattr(r, "grid_battery_charge_t2_kwh", 0.0) or 0.0) for r in records)
    grid_charge = grid_charge_t1 + grid_charge_t2
    bat_dch = sum((r.battery_discharge_kwh or 0.0) for r in records)
    battery_ac = bat_dch * ETA_DIS
    battery_from_grid = min(
        battery_ac,
        sum((getattr(r, "battery_from_grid_kwh", 0.0) or 0.0) for r in records),
    )
    grid_import = sum(
        (r.grid_import_t1_kwh or 0.0) + (r.grid_import_t2_kwh or 0.0)
        for r in records
    )
    return {
        "grid_battery_charge_t1_kwh": grid_charge_t1,
        "grid_battery_charge_t2_kwh": grid_charge_t2,
        "grid_battery_charge_kwh": grid_charge,
        "battery_from_grid_kwh": battery_from_grid,
        "battery_from_pv_kwh": max(0.0, battery_ac - battery_from_grid),
        "battery_ac_kwh": battery_ac,
        "house_grid_import_kwh": max(0.0, grid_import - grid_charge),
        # Conversion losses only: energy still in the battery is not lost.
        "grid_battery_losses_kwh": (
            grid_charge * (1.0 - ETA_CH) + battery_from_grid * (1.0 / ETA_DIS - 1.0)
        ),
    }


def _energy_flow_payload(records):
    flow = {key: round(value, 2) for key, value in _energy_flow_totals(records).items()}
    flow["energy_flow_estimated"] = True
    flow["energy_flow_note"] = ENERGY_FLOW_ESTIMATE_NOTE
    return flow


def _soc_first_in_range(db, d_from, d_to):
    """Earliest SOC sample inside the local date range, or None."""
    start_local = datetime.combine(d_from, datetime.min.time())
    end_local = datetime.combine(d_to + timedelta(days=1), datetime.min.time())
    start_utc = start_local.replace(tzinfo=WARSAW).astimezone(timezone.utc).replace(tzinfo=None)
    end_utc = end_local.replace(tzinfo=WARSAW).astimezone(timezone.utc).replace(tzinfo=None)
    row = (
        db.query(TelemetryRaw.soc)
        .filter(TelemetryRaw.timestamp >= start_utc, TelemetryRaw.timestamp < end_utc)
        .order_by(TelemetryRaw.timestamp.asc())
        .first()
    )
    return row.soc if row else None


def _boundary_soc(db, d_from, d_to):
    soc_start = _soc_at(db, datetime.combine(d_from, datetime.min.time()))
    if soc_start is None:
        # No telemetry before the range (start of collection / fresh install):
        # fall back to the first sample that actually belongs to the range.
        soc_start = _soc_first_in_range(db, d_from, d_to)
    soc_end = _soc_at(db, datetime.combine(d_to + timedelta(days=1), datetime.min.time()))
    return soc_start, soc_end

def _efficiency_range(d_from, d_to):
    """Range used for battery efficiency; short ranges use a rolling window."""
    if (d_to - d_from).days + 1 >= MIN_EFFICIENCY_DAYS:
        return d_from, d_to
    return d_to - timedelta(days=EFFICIENCY_WINDOW_DAYS - 1), d_to

def _sales_refresher_loop():
    while True:
        try:
            db = SessionLocalMaker()
            try:
                refresh_sales_data(db)
            finally:
                db.close()
        except Exception:
            logger.exception("energy-prices refresh failed")
        time.sleep(REFRESH_INTERVAL_S)

def _charge_plan_loop():
    refreshed_at = None
    while True:
        try:
            due = refreshed_at is None or time.monotonic() - refreshed_at >= PLAN_REFRESH_INTERVAL_S
            if due:
                refreshed_at = time.monotonic()
                charge_plan_service.refresh()
            if due or inverter_control.needs_retry():
                inverter_control.tick()
            inverter_control.protect_connection()
        except Exception:
            logger.exception("charging plan loop failed")
        time.sleep(CONTROL_INTERVAL_S)


@asynccontextmanager
async def lifespan(app: FastAPI):
    def run_backfill():
        try:
            db = SessionLocalMaker()
            try:
                backfill_battery_health(db, health_tracker)
                filled = backfill_pv_strings(db)
                if filled:
                    print(f"pv strings: backfilled {filled} days")
                grid_filled = backfill_grid_charge_stats(db)
                if grid_filled:
                    print(f"grid charging: backfilled {grid_filled} days")
            finally:
                db.close()
        except Exception:
            logger.exception("backfill failed")

    collector = DeyeCollector(health_tracker=health_tracker)
    collector_task = asyncio.create_task(collector.run())
    threading.Thread(target=_sales_refresher_loop, daemon=True).start()
    threading.Thread(target=run_backfill, daemon=True).start()
    threading.Thread(target=_charge_plan_loop, daemon=True).start()
    yield
    collector_task.cancel()

app = FastAPI(title="Deye Local Monitor API", version="1.0.0", lifespan=lifespan,
              docs_url=None, redoc_url=None, openapi_url=None)
api = APIRouter(dependencies=[Depends(verify_api_token)])

def get_db():
    db = SessionLocalMaker()
    try:
        yield db
    finally:
        db.close()

# --- PV string (Południe/Zachód) energy integration from telemetry ---
POLL_INTERVAL_S = 10  # fallback window when telemetry gaps are abnormal

def _pv_energy_by_day(db, d_from, d_to):
    """Integrate pv1/pv2 power (W) over time (trapezoid rule) and bucket by local day.

    Streams rows in batches so long ranges do not hold all telemetry in memory.
    """
    if d_from > d_to:
        d_from, d_to = d_to, d_from
    start, _ = _local_day_bounds_utc(d_from)
    _, end = _local_day_bounds_utc(d_to)

    rows = (
        db.query(
            TelemetryRaw.timestamp,
            TelemetryRaw.pv1_power,
            TelemetryRaw.pv2_power,
        )
        .filter(TelemetryRaw.timestamp >= start, TelemetryRaw.timestamp < end)
        .order_by(TelemetryRaw.timestamp.asc())
        .yield_per(1000)
    )

    days = {}
    prev_ts = prev_pv1 = prev_pv2 = None
    for ts, pv1, pv2 in rows:
        pv1 = pv1 or 0.0
        pv2 = pv2 or 0.0
        if prev_ts is not None:
            gap = (ts - prev_ts).total_seconds()
            if 0 < gap <= 600:
                e1 = ((prev_pv1 + pv1) / 2.0) * gap / 3600000.0
                e2 = ((prev_pv2 + pv2) / 2.0) * gap / 3600000.0
                day = _localize_utc(ts).date()
                if day not in days:
                    days[day] = [0.0, 0.0]
                days[day][0] += e1
                days[day][1] += e2
        prev_ts, prev_pv1, prev_pv2 = ts, pv1, pv2
    return days

def backfill_pv_strings(db):
    """One-time fill of DailyEnergyStats.pv1_kwh/pv2_kwh from telemetry_raw.

    Rows recorded before the per-string columns existed only carry pv_kwh;
    rebuild pv1/pv2 from raw (trapezoid integration) once so the
    /stats/solar-strings endpoint never has to rescan raw telemetry.
    """
    if db.query(BackfillState).filter_by(name="pv_strings").first():
        return 0
    rows = db.query(DailyEnergyStats).filter(DailyEnergyStats.pv_kwh > 0).all()
    targets = [r for r in rows if not (r.pv1_kwh or 0.0) and not (r.pv2_kwh or 0.0)]
    filled = 0
    if targets:
        d_from = min(r.date for r in targets)
        d_to = max(r.date for r in targets)
        days = _pv_energy_by_day(db, d_from, d_to)
        for r in targets:
            v = days.get(r.date)
            if v:
                r.pv1_kwh = round(v[0], 4)
                r.pv2_kwh = round(v[1], 4)
                filled += 1
    db.add(BackfillState(name="pv_strings"))
    db.commit()
    return filled

@api.get("/api/v1/stats/solar-strings")
def get_solar_strings_stats(
    from_date: str = Query(..., alias="from"),
    to_date: str = Query(..., alias="to"),
    db = Depends(get_db)
):
    try:
        d_from = date.fromisoformat(from_date)
        d_to = date.fromisoformat(to_date)
    except ValueError:
        raise HTTPException(status_code=400, detail="Invalid date format. Use YYYY-MM-DD")

    if d_from > d_to:
        d_from, d_to = d_to, d_from

    # Fast path: aggregate the pre-computed daily table (O(days), no raw scan).
    daily_rows = (
        db.query(DailyEnergyStats)
        .filter(DailyEnergyStats.date >= d_from, DailyEnergyStats.date <= d_to)
        .all()
    )
    days = {}
    for r in daily_rows:
        v1 = r.pv1_kwh or 0.0
        v2 = r.pv2_kwh or 0.0
        if v1 or v2:
            days[r.date] = (v1, v2)

    # Safety fallback for history written before the backfill completed.
    if not days and any((r.pv_kwh or 0.0) > 0.001 for r in daily_rows):
        days = _pv_energy_by_day(db, d_from, d_to)

    if not days:
        return {
            "from": from_date, "to": to_date,
            "pv1_kwh": 0.0, "pv2_kwh": 0.0, "total_kwh": 0.0,
            "pv1_pct": 0.0, "pv2_pct": 0.0, "days_included": 0, "series": []
        }

    total1 = round(sum(v[0] for v in days.values()), 2)
    total2 = round(sum(v[1] for v in days.values()), 2)
    total = round(total1 + total2, 2)

    # Chart series: last up-to-60 days of the requested range (zeros allowed for continuity)
    data_start = min(days)
    series_first = max(data_start, d_to - timedelta(days=59))
    series = []
    cur = series_first
    while cur <= d_to:
        e1, e2 = days.get(cur, (0.0, 0.0))
        series.append({
            "date": cur.isoformat(),
            "pv1_kwh": round(e1, 2),
            "pv2_kwh": round(e2, 2)
        })
        cur += timedelta(days=1)

    return {
        "from": from_date,
        "to": to_date,
        "pv1_kwh": total1,
        "pv2_kwh": total2,
        "total_kwh": total,
        "pv1_pct": round(total1 / total * 100.0, 1) if total > 0 else 0.0,
        "pv2_pct": round(total2 / total * 100.0, 1) if total > 0 else 0.0,
        "days_included": len(days),
        "series": series
    }

@api.get("/api/v1/stats/monthly-production")
def get_monthly_production(year: int = Query(..., ge=2000, le=2100), db = Depends(get_db)):
    d_from = date(year, 1, 1)
    d_to = date(year, 12, 31)
    rows = (
        db.query(DailyEnergyStats)
        .filter(DailyEnergyStats.date >= d_from, DailyEnergyStats.date <= d_to)
        .all()
    )
    months = {m: [0.0, 0.0, 0.0] for m in range(1, 13)}
    for r in rows:
        m = r.date.month
        months[m][0] += (r.pv_kwh or 0.0)
        months[m][1] += (r.pv1_kwh or 0.0)
        months[m][2] += (r.pv2_kwh or 0.0)
    series = [
        {
            "month": m,
            "pv_kwh": round(months[m][0], 2),
            "pv1_kwh": round(months[m][1], 2),
            "pv2_kwh": round(months[m][2], 2)
        }
        for m in range(1, 13)
    ]
    total = round(sum(s["pv_kwh"] for s in series), 2)
    return {"year": year, "total_kwh": total, "series": series}

def _sample_age_s(sample):
    return max(0.0, (datetime.utcnow() - sample.timestamp).total_seconds())


def _is_stale(sample):
    return _sample_age_s(sample) > STALE_AFTER_S


@api.get("/api/v1/live")
def get_live_data(db = Depends(get_db)):
    latest = db.query(TelemetryRaw).order_by(TelemetryRaw.timestamp.desc()).first()
    if not latest:
        return {
            "timestamp": None,
            "age_seconds": None,
            "stale": True,
            "pv1_power": 0.0,
            "pv2_power": 0.0,
            "total_pv_power": 0.0,
            "battery_power": 0.0,
            "grid_power": 0.0,
            "house_power": 0.0,
            "soc": 0.0,
            "battery_temp": 25.0,
            "inverter_temp": 30.0,
            "tariff_zone": calculator.get_tariff_zone()
        }

    return {
        "timestamp": latest.timestamp.isoformat() + "Z",
        "age_seconds": round(_sample_age_s(latest)),
        "stale": _is_stale(latest),
        "pv1_power": latest.pv1_power,
        "pv2_power": latest.pv2_power,
        "total_pv_power": latest.pv1_power + latest.pv2_power,
        "battery_power": latest.battery_power,
        "grid_power": latest.grid_power,
        "house_power": latest.house_power,
        "soc": latest.soc,
        "battery_temp": latest.battery_temp,
        "inverter_temp": latest.inverter_temp,
        "tariff_zone": latest.tariff_zone
    }

@api.get("/api/v1/stats/daily")
def get_daily_stats(date_str: str = Query(..., alias="date", description="Format YYYY-MM-DD"), db = Depends(get_db)):
    try:
        target_date = date.fromisoformat(date_str)
    except ValueError:
        raise HTTPException(status_code=400, detail="Invalid date format. Use YYYY-MM-DD")

    stats = db.query(DailyEnergyStats).filter_by(date=target_date).first()
    
    pv = stats.pv_kwh if stats else 0.0
    bat_ch = stats.battery_charge_kwh if stats else 0.0
    bat_dch = stats.battery_discharge_kwh if stats else 0.0
    grid_exp = stats.grid_export_kwh if stats else 0.0
    t1 = stats.grid_import_t1_kwh if stats else 0.0
    t2 = stats.grid_import_t2_kwh if stats else 0.0
    house = _house_ac_kwh(stats) if stats else 0.0
    flow = _energy_flow_payload([stats] if stats else [])

    battery_metrics = _battery_metrics_for_range(
        db, target_date, target_date, [stats] if stats else []
    )
    battery_efficiency_pct = battery_metrics["battery_efficiency_pct"]
    battery_losses_kwh = battery_metrics["battery_losses_kwh"]
    inverter_metrics = inverter_period_metrics([stats] if stats else [])

    cost_t1 = t1 * RATE_T1
    cost_t2 = t2 * RATE_T2
    cost_g12w = cost_t1 + cost_t2
    cost_g11 = (t1 + t2) * RATE_G11
    total_day_savings = _savings_vs_no_pv(house, cost_g12w)

    return {
        "date": date_str,
        **flow,
        "pv_kwh": pv,
        "battery_charge_kwh": bat_ch,
        "battery_discharge_kwh": bat_dch,
        "battery_efficiency_pct": battery_efficiency_pct,
        "battery_dc_efficiency_pct": battery_metrics["battery_dc_efficiency_pct"],
        "battery_losses_kwh": battery_losses_kwh,
        "battery_delta_soc_kwh": battery_metrics["battery_delta_soc_kwh"],
        "battery_soc_corrected": battery_metrics["battery_soc_corrected"],
        "battery_efficiency_soc_corrected": battery_metrics["battery_efficiency_soc_corrected"],
        "battery_efficiency_from": battery_metrics["battery_efficiency_from"],
        "battery_efficiency_to": battery_metrics["battery_efficiency_to"],
        **inverter_metrics,
        "grid_export_kwh": grid_exp,
        "grid_import_t1_kwh": t1,
        "grid_import_t2_kwh": t2,
        "house_consumption_kwh": house,
        "cost_t1_pln": round(cost_t1, 2),
        "cost_t2_pln": round(cost_t2, 2),
        "cost_g12w_pln": round(cost_g12w, 2),
        "cost_g11_pln": round(cost_g11, 2),
        "today_savings_pln": round(total_day_savings, 2)
    }

def _compute_summary(db, d_from, d_to):
    """Aggregate DailyEnergyStats over a range (shared by summary + PDF)."""
    records = db.query(DailyEnergyStats).filter(DailyEnergyStats.date >= d_from, DailyEnergyStats.date <= d_to).all()

    pv = sum(r.pv_kwh for r in records)
    bat_ch = sum(r.battery_charge_kwh for r in records)
    bat_dch = sum(r.battery_discharge_kwh for r in records)
    grid_exp = sum(r.grid_export_kwh for r in records)
    t1 = sum(r.grid_import_t1_kwh for r in records)
    t2 = sum(r.grid_import_t2_kwh for r in records)
    house = sum(_house_ac_kwh(r) for r in records)
    flow = _energy_flow_payload(records)

    battery_metrics = _battery_metrics_for_range(db, d_from, d_to, records)
    battery_efficiency_pct = battery_metrics["battery_efficiency_pct"]
    battery_losses_kwh = battery_metrics["battery_losses_kwh"]
    inverter_metrics = inverter_period_metrics(records)

    cost_t1 = t1 * RATE_T1
    cost_t2 = t2 * RATE_T2
    cost_g12w = cost_t1 + cost_t2
    cost_g11 = (t1 + t2) * RATE_G11
    total_period_savings = _savings_vs_no_pv(house, cost_g12w)

    return {
        "from": d_from.isoformat(),
        "to": d_to.isoformat(),
        **flow,
        "pv_kwh": pv,
        "battery_charge_kwh": bat_ch,
        "battery_discharge_kwh": bat_dch,
        "battery_efficiency_pct": battery_efficiency_pct,
        "battery_dc_efficiency_pct": battery_metrics["battery_dc_efficiency_pct"],
        "battery_losses_kwh": battery_losses_kwh,
        "battery_delta_soc_kwh": battery_metrics["battery_delta_soc_kwh"],
        "battery_soc_corrected": battery_metrics["battery_soc_corrected"],
        "battery_efficiency_soc_corrected": battery_metrics["battery_efficiency_soc_corrected"],
        "battery_efficiency_from": battery_metrics["battery_efficiency_from"],
        "battery_efficiency_to": battery_metrics["battery_efficiency_to"],
        **inverter_metrics,
        "grid_export_kwh": grid_exp,
        "grid_import_t1_kwh": t1,
        "grid_import_t2_kwh": t2,
        "house_consumption_kwh": house,
        "cost_t1_pln": round(cost_t1, 2),
        "cost_t2_pln": round(cost_t2, 2),
        "cost_g12w_pln": round(cost_g12w, 2),
        "cost_g11_pln": round(cost_g11, 2),
        "period_savings_pln": round(total_period_savings, 2),
        "export_value_pln": export_value_pln(db, d_from, d_to)
    }


@api.get("/api/v1/stats/summary")
def get_summary_stats(
    from_date: str = Query(..., alias="from"),
    to_date: str = Query(..., alias="to"),
    db = Depends(get_db)
):
    try:
        d_from = date.fromisoformat(from_date)
        d_to = date.fromisoformat(to_date)
    except ValueError:
        raise HTTPException(status_code=400, detail="Invalid date format. Use YYYY-MM-DD")

    return _compute_summary(db, d_from, d_to)


def _soh_at(db, day):
    rows = db.query(DailyBatteryHealth.weighted_discharge_kwh).filter(DailyBatteryHealth.date <= day).all()
    return health_tracker.soh_for(sum(w or 0.0 for (w,) in rows)) if rows else None


@api.get("/api/v1/report/pdf")
def download_report_pdf(
    from_date: str = Query(..., alias="from"),
    to_date: str = Query(..., alias="to"),
    db = Depends(get_db)
):
    try:
        d_from = date.fromisoformat(from_date)
        d_to = date.fromisoformat(to_date)
    except ValueError:
        raise HTTPException(status_code=400, detail="Invalid date format. Use YYYY-MM-DD")

    summary = _compute_summary(db, d_from, d_to)
    battery = battery_stats(db, d_from, d_to, _local_day_bounds_utc, health_tracker.capacity_kwh)
    pdf = build_report_pdf(summary, battery=battery, soh_pct=_soh_at(db, d_to),
                           lifetime_discharge_kwh=lifetime_discharge.latest() if battery else None)

    filename = f"raport_{from_date}_{to_date}.pdf"
    return Response(
        content=pdf,
        media_type="application/pdf",
        headers={"Content-Disposition": f'attachment; filename="{filename}"'}
    )

@api.get("/api/v1/battery/efficiency")
def get_battery_efficiency_stats(
    from_date: str = Query(None, alias="from"),
    to_date: str = Query(None, alias="to"),
    db = Depends(get_db)
):
    query = db.query(DailyEnergyStats)
    if from_date and to_date:
        try:
            d_from = date.fromisoformat(from_date)
            d_to = date.fromisoformat(to_date)
            query = query.filter(DailyEnergyStats.date >= d_from, DailyEnergyStats.date <= d_to)
        except ValueError:
            raise HTTPException(status_code=400, detail="Invalid date format. Use YYYY-MM-DD")

    records = query.all()
    if records:
        if not (from_date and to_date):
            dates = [r.date for r in records]
            d_from, d_to = min(dates), max(dates)
        metrics = _battery_metrics_for_range(db, d_from, d_to, records)
    else:
        metrics = battery_period_metrics([], None, None)
        metrics["battery_efficiency_soc_corrected"] = False
        metrics["battery_efficiency_from"] = None
        metrics["battery_efficiency_to"] = None

    return {
        "total_charged_kwh": round(metrics["battery_charge_kwh"], 2),
        "total_discharged_kwh": round(metrics["battery_discharge_kwh"], 2),
        "battery_efficiency_pct": metrics["battery_efficiency_pct"],
        "battery_dc_efficiency_pct": metrics["battery_dc_efficiency_pct"],
        "battery_losses_kwh": metrics["battery_losses_kwh"],
        "battery_delta_soc_kwh": metrics["battery_delta_soc_kwh"],
        "battery_soc_corrected": metrics["battery_soc_corrected"],
        "battery_efficiency_soc_corrected": metrics["battery_efficiency_soc_corrected"],
        "battery_efficiency_from": metrics["battery_efficiency_from"],
        "battery_efficiency_to": metrics["battery_efficiency_to"],
        "records_count": len(records)
    }

@api.get("/api/v1/inverter/efficiency")
def get_inverter_efficiency_stats(
    from_date: str = Query(None, alias="from"),
    to_date: str = Query(None, alias="to"),
    db = Depends(get_db)
):
    query = db.query(DailyEnergyStats)
    if from_date and to_date:
        try:
            d_from = date.fromisoformat(from_date)
            d_to = date.fromisoformat(to_date)
            query = query.filter(DailyEnergyStats.date >= d_from, DailyEnergyStats.date <= d_to)
        except ValueError:
            raise HTTPException(status_code=400, detail="Invalid date format. Use YYYY-MM-DD")

    records = query.all()
    metrics = inverter_period_metrics(records)
    return {
        "total_input_kwh": metrics["inverter_input_kwh"],
        "total_output_kwh": metrics["inverter_output_kwh"],
        **metrics,
        "records_count": len(records)
    }

@api.get("/api/v1/battery/health")
def get_battery_health(db = Depends(get_db)):
    rows = db.query(DailyBatteryHealth).order_by(DailyBatteryHealth.date.asc()).all()

    total_discharged = sum(r.discharge_kwh for r in rows)
    total_weighted = sum(r.weighted_discharge_kwh for r in rows)
    actual_cycles = total_discharged / health_tracker.capacity_kwh if health_tracker.capacity_kwh else 0.0
    weighted_cycles = total_weighted / health_tracker.capacity_kwh if health_tracker.capacity_kwh else 0.0
    soh = health_tracker.soh_for(total_weighted)

    harsh = {
        "low_temp_min": round(sum(r.minutes_temp_low for r in rows), 1),
        "high_temp_min": round(sum(r.minutes_temp_high for r in rows), 1),
        "charge_cold_min": round(sum(r.minutes_charge_cold for r in rows), 1),
        "high_crate_min": round(sum(r.minutes_high_crate for r in rows), 1),
    }

    cumulative_weighted = sum((r.weighted_discharge_kwh or 0.0) for r in rows[:-90])
    cum_weighted = cumulative_weighted
    daily = []
    for r in rows[-90:]:
        cum_weighted += r.weighted_discharge_kwh or 0.0
        daily.append({
            "date": r.date.isoformat(),
            "discharge_kwh": round(r.discharge_kwh or 0.0, 2),
            "weighted_kwh": round(r.weighted_discharge_kwh or 0.0, 2),
            "soh_percent": round(health_tracker.soh_for(cum_weighted), 2),
            "low_temp_min": round(r.minutes_temp_low or 0.0, 1),
            "high_temp_min": round(r.minutes_temp_high or 0.0, 1),
            "charge_cold_min": round(r.minutes_charge_cold or 0.0, 1),
            "high_crate_min": round(r.minutes_high_crate or 0.0, 1),
            "temp_min": round(r.temp_min or 0.0, 1),
            "temp_max": round(r.temp_max or 0.0, 1),
            "temp_avg": round((r.temp_sum or 0.0) / r.temp_samples, 1) if r.temp_samples else None,
        })

    return {
        "capacity_kwh": float(health_tracker.capacity_kwh),
        "total_discharged_kwh": round(total_discharged, 2),
        "weighted_discharged_kwh": round(total_weighted, 2),
        "actual_cycles": round(actual_cycles, 2),
        "weighted_cycles": round(weighted_cycles, 2),
        "estimated_soh_percent": round(soh, 2),
        "harsh": harsh,
        "daily": daily,
    }

@api.get("/api/v1/advisor")
def get_night_advisor(db = Depends(get_db)):
    latest = db.query(TelemetryRaw).order_by(TelemetryRaw.timestamp.desc()).first()
    soc = latest.soc if latest else 50.0
    return advisor.get_advice(soc)

@api.get("/api/v1/charge-plan")
def get_charge_plan(db = Depends(get_db)):
    control = inverter_control.status(db)
    return {**charge_plan_service.snapshot(db), "dry_run": control["mode"] != AUTO, "control": control}


def _control(action, db):
    try:
        action()
    except ControlError as error:
        raise HTTPException(status_code=409, detail=str(error))
    except Exception:
        logger.exception("inverter control request failed")
        raise HTTPException(status_code=502, detail="Falownik nie odpowiedział")
    db.expire_all()
    return inverter_control.status(db)


@api.post("/api/v1/control/probe", dependencies=[Depends(verify_control_token)])
def probe_control(db = Depends(get_db)):
    return _control(inverter_control.probe, db)


@api.post("/api/v1/control/clock", dependencies=[Depends(verify_control_token)])
def correct_inverter_clock(db = Depends(get_db)):
    return _control(inverter_control.correct_clock, db)


@api.post("/api/v1/control/mode/{mode}", dependencies=[Depends(verify_control_token)])
def set_control_mode(mode: str, db = Depends(get_db)):
    return _control(lambda: inverter_control.set_mode(mode), db)


@api.post("/api/v1/control/override/{action}", dependencies=[Depends(verify_control_token)])
def override_control(action: str, db = Depends(get_db)):
    return _control(lambda: inverter_control.override(None if action == "plan" else action), db)


@api.get("/api/v1/diagnostics")
def get_system_diagnostics(db = Depends(get_db)):
    latest = db.query(TelemetryRaw).order_by(TelemetryRaw.timestamp.desc()).first()
    health_rows = db.query(DailyBatteryHealth).all()
    total_discharge = sum((r.discharge_kwh or 0.0) for r in health_rows)
    total_weighted = sum((r.weighted_discharge_kwh or 0.0) for r in health_rows)

    telemetry_dict = {
        "pv1_power": latest.pv1_power if latest else 0.0,
        "pv2_power": latest.pv2_power if latest else 0.0,
        "inverter_temp": latest.inverter_temp if latest else 30.0,
        "battery_temp": latest.battery_temp if latest else 25.0,
    }

    report = diagnostics.analyze_telemetry(telemetry_dict, total_discharge, total_weighted)
    return report

@api.get("/api/v1/forecast")
def get_pv_forecast(db = Depends(get_db)):
    forecast = forecaster.get_forecast()
    actual = _pv_actual_w_by_hour(db, _local_today())
    for item in forecast.get("hourly_forecast", []):
        try:
            h = int(item["time"][11:13])
        except (ValueError, IndexError):
            h = None
        item["actual_w"] = actual.get(h) if h is not None else None
    return forecast


@api.get("/api/v1/stats/hourly-power")
def get_hourly_power(
    date_str: str = Query(..., alias="date", description="Format YYYY-MM-DD"),
    db = Depends(get_db)
):
    try:
        target_date = date.fromisoformat(date_str)
    except ValueError:
        raise HTTPException(status_code=400, detail="Invalid date format. Use YYYY-MM-DD")

    powers = _hourly_power(db, target_date)
    series = []
    pv_kwh = 0.0
    consumption_kwh = 0.0
    for h in range(24):
        pv_w, house_w, pv_e, house_e = powers.get(h, (0.0, 0.0, 0.0, 0.0))
        pv_kwh += pv_e
        consumption_kwh += house_e
        series.append({
            "hour": h,
            "production_w": round(pv_w, 1),
            "consumption_w": round(house_w, 1)
        })

    return {
        "date": target_date.isoformat(),
        "series": series,
        "pv_kwh": round(pv_kwh, 2),
        "consumption_kwh": round(consumption_kwh, 2)
    }

@api.get("/api/v1/battery/range")
def get_battery_range(db = Depends(get_db)):
    return range_calculator.calculate_range(db)

@api.get("/api/v1/self-sufficiency")
def get_self_sufficiency(db = Depends(get_db)):
    records = db.query(DailyEnergyStats).order_by(DailyEnergyStats.date.desc()).all()

    def grid_sourced_home(record):
        flow = _energy_flow_totals([record])
        return flow["house_grid_import_kwh"] + flow["battery_from_grid_kwh"]

    def day_import_kwh(record):
        return (record.grid_import_t1_kwh or 0.0) + (record.grid_import_t2_kwh or 0.0)

    def day_is_grid_free(record):
        return day_import_kwh(record) < 0.2

    # Use the Polish local calendar day for "today" and the current month;
    # UTC midnight would shift the boundary on the first/last day of a month.
    today_local = datetime.now(WARSAW).date()
    records_by_date = {r.date: r for r in records}

    today_record = records_by_date.get(today_local)
    today_house = _house_ac_kwh(today_record) if today_record else 0.0
    today_self_suff = 0.0
    if today_house > 0:
        import_today = grid_sourced_home(today_record)
        self_consumed = max(0.0, today_house - import_today)
        today_self_suff = round(min(100.0, (self_consumed / today_house) * 100.0), 1)

    month_records = [
        r for r in records
        if (r.date.year, r.date.month) == (today_local.year, today_local.month)
    ]
    month_house = sum(_house_ac_kwh(r) for r in month_records)
    month_import = sum(grid_sourced_home(r) for r in month_records)
    month_self_consumed = max(0.0, month_house - month_import)
    month_self_suff = round(min(100.0, (month_self_consumed / month_house) * 100.0), 1) if month_house > 0 else 0.0

    # A streak requires consecutive calendar days; a missing day breaks it
    # instead of being silently treated as a grid-free day.
    current_streak = 0
    m_streak = 0
    cur_m = 0
    prev_date = None
    for r in sorted(records, key=lambda x: x.date):
        if prev_date is not None and r.date != prev_date + timedelta(days=1):
            cur_m = 0
        if day_is_grid_free(r):
            cur_m += 1
            if cur_m > m_streak:
                m_streak = cur_m
        else:
            cur_m = 0
        prev_date = r.date

    # Current streak counts consecutive grid-free days ending today.
    cursor_date = today_local
    while True:
        record = records_by_date.get(cursor_date)
        if record is None or not day_is_grid_free(record):
            break
        current_streak += 1
        cursor_date -= timedelta(days=1)

    last_7_days = []
    for r in reversed(records[:7]):
        imp = grid_sourced_home(r)
        house = _house_ac_kwh(r)
        sc = max(0.0, house - imp)
        pct = round(min(100.0, (sc / house) * 100.0), 1) if house > 0 else 0.0
        last_7_days.append({
            "date": r.date.isoformat(),
            "self_sufficiency_pct": pct,
            "house_kwh": round(house, 2),
            "import_kwh": round(imp, 2)
        })

    achievements = [
        {"title": "Pierwszy krok", "unlocked": m_streak >= 1, "desc": "1 dzień bez poboru z sieci"},
        {"title": "Niezależny dom", "unlocked": m_streak >= 3, "desc": "Passa 3 dni bez poboru z sieci"},
        {"title": "Bunkier Energetyczny", "unlocked": m_streak >= 7, "desc": "Passa 7 dni bez poboru z sieci"},
        {"title": "Pełna Autonomia", "unlocked": m_streak >= 30, "desc": "Passa 30 dni bez poboru z sieci"}
    ]

    return {
        "today_self_sufficiency_pct": today_self_suff,
        "month_self_sufficiency_pct": month_self_suff,
        "current_streak_days": current_streak,
        "max_streak_days": m_streak,
        "achievements": achievements,
        "last_7_days": last_7_days
    }

@api.get("/api/v1/energy-sales")
def get_energy_sales(db = Depends(get_db)):
    return build_sales_snapshot(db)

@api.get("/api/v1/equipment/voltage")
def get_equipment_voltage(db = Depends(get_db)):
    return build_voltage_snapshot(db)

GRID_LOSS_TOLERANCE_W = 10.0
GRID_LOSS_MIN_HOUSE_W = 100.0
GRID_LOSS_MIN_DURATION_S = 60.0
GRID_LOSS_MAX_SAMPLE_GAP_S = 120.0


def _has_grid_voltage(row):
    return any(v is not None for v in (row.l1_voltage, row.l2_voltage, row.l3_voltage))


def _is_sustained_grid_loss(db, latest):
    """True when no phase has had a valid voltage for >=60 s while the house runs.

    Near-zero grid power alone is normal when the battery covers the load.
    """
    if latest is None:
        return False
    if abs(latest.grid_power or 0.0) > GRID_LOSS_TOLERANCE_W:
        return False
    if (latest.house_power or 0.0) <= GRID_LOSS_MIN_HOUSE_W:
        return False
    if _has_grid_voltage(latest):
        return False

    rows = (
        db.query(
            TelemetryRaw.timestamp,
            TelemetryRaw.grid_power,
            TelemetryRaw.house_power,
            TelemetryRaw.l1_voltage,
            TelemetryRaw.l2_voltage,
            TelemetryRaw.l3_voltage,
        )
        .filter(TelemetryRaw.timestamp <= latest.timestamp)
        .order_by(TelemetryRaw.timestamp.desc())
        .limit(200)
        .all()
    )
    start_ts = latest.timestamp
    prev_ts = latest.timestamp
    for row in rows[1:]:
        ts, grid_power, house_power = row.timestamp, row.grid_power, row.house_power
        if _has_grid_voltage(row):
            break
        if abs(grid_power or 0.0) > GRID_LOSS_TOLERANCE_W:
            break
        if (house_power or 0.0) <= GRID_LOSS_MIN_HOUSE_W:
            break
        if (prev_ts - ts).total_seconds() > GRID_LOSS_MAX_SAMPLE_GAP_S:
            break
        start_ts = ts
        prev_ts = ts
    return (latest.timestamp - start_ts).total_seconds() >= GRID_LOSS_MIN_DURATION_S


@api.get("/api/v1/alerts")
def get_system_alerts(db = Depends(get_db)):
    latest = db.query(TelemetryRaw).order_by(TelemetryRaw.timestamp.desc()).first()
    alerts = []
    if latest and _is_stale(latest):
        alerts.append({
            "title": "Brak świeżych danych",
            "message": f"Ostatni odczyt z falownika był {_sample_age_s(latest) / 60:.0f} min temu.",
            "type": "error"
        })
    elif latest:
        total_pv = (latest.pv1_power or 0.0) + (latest.pv2_power or 0.0)
        # 1. Autoconsumption alert
        if total_pv > 3000.0 and latest.soc >= 95.0:
            alerts.append({
                "title": "Autokonsumpcja",
                "message": f"PV produkuje {total_pv / 1000.0:.1f}kW, bateria pełna.",
                "type": "success"
            })
        # 2. T1 Peak tariff alert
        if latest.tariff_zone == "T1" and latest.soc <= 20.0:
            alerts.append({
                "title": "Droga energia (T1)",
                "message": "Bateria spadła do 20% w szczycie T1. Zredukuj obciążenie, aby unikać drogiego prądu z sieci.",
                "type": "warning"
            })
        # 3. Off-grid grid loss alert (tolerance + sustained duration)
        if _is_sustained_grid_loss(db, latest):
            alerts.append({
                "title": "Zanik sieci (Off-grid)",
                "message": "PGE wyłączyło prąd, falownik przeszedł w tryb awaryjny (Off-grid).",
                "type": "error"
            })
    alerts += inverter_control.alerts(db)
    return {"alerts": alerts}

app.include_router(api)

if __name__ == "__main__":
    import uvicorn
    uvicorn.run("main:app", host="0.0.0.0", port=8000, reload=True)
