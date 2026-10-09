from contextlib import asynccontextmanager
from datetime import date, datetime, timedelta, time, timezone
from zoneinfo import ZoneInfo
import asyncio
import threading
import time
from fastapi import FastAPI, APIRouter, Depends, HTTPException, Query
from fastapi.responses import Response
from auth import verify_api_token
from sqlalchemy import create_engine, text
from sqlalchemy.orm import sessionmaker
from models import Base, TelemetryRaw, DailyEnergyStats, DailyBatteryHealth
from collector import DeyeCollector, DATABASE_URL, SessionLocal
from g12w_calculator import G12WCalculator
from advisor import NightChargingAdvisor
from diagnostics import SystemDiagnostics
from forecast import PVForecaster
from battery_range import BatteryRangeCalculator
from equipment import build_voltage_snapshot
from energy_prices import build_sales_snapshot, refresh_sales_data
from report import build_report_pdf
from battery_health import BatteryHealthTracker, backfill_battery_health

# Initialize database session
engine = create_engine(DATABASE_URL, connect_args={"check_same_thread": False})
Base.metadata.create_all(bind=engine)


def _ensure_daily_pv_columns(bind):
    """Add the per-string PV columns to an existing daily_energy_stats table."""
    with bind.connect() as conn:
        columns = [row[1] for row in conn.execute(text("PRAGMA table_info(daily_energy_stats)")).fetchall()]
        if not columns:
            return
        if "pv1_kwh" not in columns:
            conn.execute(text("ALTER TABLE daily_energy_stats ADD COLUMN pv1_kwh FLOAT DEFAULT 0.0"))
        if "pv2_kwh" not in columns:
            conn.execute(text("ALTER TABLE daily_energy_stats ADD COLUMN pv2_kwh FLOAT DEFAULT 0.0"))
        conn.commit()


_ensure_daily_pv_columns(engine)
SessionLocalMaker = sessionmaker(autocommit=False, autoflush=False, bind=engine)
calculator = G12WCalculator()
advisor = NightChargingAdvisor()
diagnostics = SystemDiagnostics(battery_capacity_kwh=16.0)
forecaster = PVForecaster()
range_calculator = BatteryRangeCalculator(battery_capacity_kwh=16.0, reserve_soc=15.0)
health_tracker = BatteryHealthTracker(
    capacity_kwh=16.0,
    nominal_cycles=6000,
    eol_soh_pct=80.0
)

# Tariff rates (brutto PLN/kWh)
RATE_T1 = 0.7221
RATE_T2 = 0.5271
RATE_G11 = 0.6189

# Battery (AC-side stats)
BATTERY_CAPACITY_KWH = 16.0
BATTERY_RESERVE_SOC = 15.0
USABLE_BATTERY_KWH = BATTERY_CAPACITY_KWH * (1.0 - BATTERY_RESERVE_SOC / 100.0)
ETA_CH = 0.96  # estimated charger AC->DC efficiency (charging losses)
ETA_DIS = 0.92  # estimated discharge DC->AC efficiency (discharge losses)
# Below this length dSOC noise dominates the round-trip figure (PLAN-obliczenia.md 9.3),
# so short ranges fall back to their containing month.
MIN_EFFICIENCY_DAYS = 7

REFRESH_INTERVAL_S = 20 * 60

WARSAW = ZoneInfo("Europe/Warsaw")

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

def _battery_efficiency(records, soc_start, soc_end):
    """Real AC-to-AC round-trip battery efficiency corrected for SOC drift.

    The inverter reports battery energy at the DC terminals, so naive
    E_out/E_in (e.g. 83.8/86.4 = 97%) overstates the real round trip.
    Rebuild the AC-side balance first (charge through a ~96% charger,
    discharge through a ~92% inverter), then apply the SOC-corrected formula

        n = (E_out_ac + dSOC * C_usable * eta_dis) / E_in_ac

    where dSOC = (soc_end - soc_start) / 100, since soc is stored in
    percent. Real AC-to-AC lands around 80-88%, not 97-100%.
    """
    e_in = sum(r.battery_charge_kwh for r in records)
    e_out = sum(r.battery_discharge_kwh for r in records)
    if e_in <= 0:
        return 0.0, e_in, e_out
    e_in_ac = e_in / ETA_CH
    e_out_ac = e_out * ETA_DIS
    if soc_start is None or soc_end is None:
        eff = (e_out_ac / e_in_ac) * 100.0
    else:
        corr = ((soc_end - soc_start) / 100.0) * USABLE_BATTERY_KWH * ETA_DIS
        eff = ((e_out_ac + corr) / e_in_ac) * 100.0
    return round(min(100.0, max(0.0, eff)), 1), e_in, e_out

def _boundary_soc(db, d_from, d_to):
    soc_start = _soc_at(db, datetime.combine(d_from, datetime.min.time()))
    soc_end = _soc_at(db, datetime.combine(d_to + timedelta(days=1), datetime.min.time()))
    return soc_start, soc_end

def _efficiency_range(d_from, d_to):
    """Range used for the Sprawnosc AC->AC figure.

    Over a short window dSOC dominates the numerator, so the result swings
    wildly; report the containing month instead (PLAN-obliczenia.md 9.3).
    The month range starts on the 1st and ends on d_to, which is exactly
    what the "Miesiac" tab queries, so both views agree.
    """
    if (d_to - d_from).days + 1 >= MIN_EFFICIENCY_DAYS:
        return d_from, d_to
    return d_to.replace(day=1), d_to

def _sales_refresher_loop():
    while True:
        try:
            db = SessionLocalMaker()
            try:
                refresh_sales_data(db)
            finally:
                db.close()
        except Exception as exc:
            print(f"energy-prices refresh failed: {exc}")
        time.sleep(REFRESH_INTERVAL_S)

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
            finally:
                db.close()
        except Exception as exc:
            print(f"backfill failed: {exc}")

    collector = DeyeCollector(health_tracker=health_tracker)
    collector_task = asyncio.create_task(collector.run())
    threading.Thread(target=_sales_refresher_loop, daemon=True).start()
    threading.Thread(target=run_backfill, daemon=True).start()
    yield
    collector_task.cancel()

app = FastAPI(title="Deye Local Monitor API", version="1.0.0", lifespan=lifespan)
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
    """Integrate pv1/pv2 power (W) over time (trapezoid rule) and bucket by day."""
    if d_from > d_to:
        d_from, d_to = d_to, d_from
    start = datetime.combine(d_from, datetime.min.time())
    end = datetime.combine(d_to + timedelta(days=1), datetime.min.time())

    rows = (
        db.query(TelemetryRaw)
        .filter(TelemetryRaw.timestamp >= start, TelemetryRaw.timestamp < end)
        .order_by(TelemetryRaw.timestamp.asc())
        .all()
    )

    days = {}
    prev = None
    for r in rows:
        if prev is None:
            prev = r
            continue
        gap = (r.timestamp - prev.timestamp).total_seconds()
        if 0 < gap <= 600:
            e1 = ((prev.pv1_power + r.pv1_power) / 2.0) * gap / 3600000.0
            e2 = ((prev.pv2_power + r.pv2_power) / 2.0) * gap / 3600000.0
            day = r.timestamp.date()
            if day not in days:
                days[day] = [0.0, 0.0]
            days[day][0] += e1
            days[day][1] += e2
        prev = r
    return days

def backfill_pv_strings(db):
    """One-time fill of DailyEnergyStats.pv1_kwh/pv2_kwh from telemetry_raw.

    Rows recorded before the per-string columns existed only carry pv_kwh;
    rebuild pv1/pv2 from raw (trapezoid integration) once so the
    /stats/solar-strings endpoint never has to rescan raw telemetry.
    """
    rows = db.query(DailyEnergyStats).filter(DailyEnergyStats.pv_kwh > 0).all()
    targets = [r for r in rows if not (r.pv1_kwh or 0.0) and not (r.pv2_kwh or 0.0)]
    if not targets:
        return 0
    d_from = min(r.date for r in targets)
    d_to = max(r.date for r in targets)
    days = _pv_energy_by_day(db, d_from, d_to)
    filled = 0
    for r in targets:
        v = days.get(r.date)
        if v:
            r.pv1_kwh = round(v[0], 4)
            r.pv2_kwh = round(v[1], 4)
            filled += 1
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

@api.get("/api/v1/live")
def get_live_data(db = Depends(get_db)):
    latest = db.query(TelemetryRaw).order_by(TelemetryRaw.timestamp.desc()).first()
    if not latest:
        return {
            "timestamp": datetime.utcnow().isoformat(),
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
        "timestamp": latest.timestamp.isoformat(),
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
    house = stats.house_consumption_kwh if stats else 0.0

    battery_efficiency_pct = round((bat_dch / bat_ch * 100.0), 1) if bat_ch > 0 else 0.0
    battery_losses_kwh = round(max(0.0, bat_ch - bat_dch), 2)

    cost_g12w = (t1 * RATE_T1) + (t2 * RATE_T2)
    cost_g11 = (t1 + t2) * RATE_G11
    savings_vs_g11 = max(0.0, cost_g11 - cost_g12w)
    self_consumed_pv = max(0.0, pv - grid_exp)
    pv_savings = self_consumed_pv * RATE_G11
    total_day_savings = savings_vs_g11 + pv_savings

    return {
        "date": date_str,
        "pv_kwh": pv,
        "battery_charge_kwh": bat_ch,
        "battery_discharge_kwh": bat_dch,
        "battery_efficiency_pct": battery_efficiency_pct,
        "battery_losses_kwh": battery_losses_kwh,
        "grid_export_kwh": grid_exp,
        "grid_import_t1_kwh": t1,
        "grid_import_t2_kwh": t2,
        "house_consumption_kwh": house,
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
    house = sum(r.house_consumption_kwh for r in records)

    eff_from, eff_to = _efficiency_range(d_from, d_to)
    if (eff_from, eff_to) == (d_from, d_to):
        eff_records = records
    else:
        eff_records = (
            db.query(DailyEnergyStats)
            .filter(DailyEnergyStats.date >= eff_from, DailyEnergyStats.date <= eff_to)
            .all()
        )

    soc_start, soc_end = _boundary_soc(db, eff_from, eff_to)
    battery_efficiency_pct, _, _ = _battery_efficiency(eff_records, soc_start, soc_end)
    battery_losses_kwh = round(max(0.0, bat_ch - bat_dch), 2)

    cost_g12w = (t1 * RATE_T1) + (t2 * RATE_T2)
    cost_g11 = (t1 + t2) * RATE_G11
    savings_vs_g11 = max(0.0, cost_g11 - cost_g12w)
    self_consumed_pv = max(0.0, pv - grid_exp)
    pv_savings = self_consumed_pv * RATE_G11
    total_period_savings = savings_vs_g11 + pv_savings

    return {
        "from": d_from.isoformat(),
        "to": d_to.isoformat(),
        "pv_kwh": pv,
        "battery_charge_kwh": bat_ch,
        "battery_discharge_kwh": bat_dch,
        "battery_efficiency_pct": battery_efficiency_pct,
        "battery_losses_kwh": battery_losses_kwh,
        "grid_export_kwh": grid_exp,
        "grid_import_t1_kwh": t1,
        "grid_import_t2_kwh": t2,
        "house_consumption_kwh": house,
        "cost_g12w_pln": round(cost_g12w, 2),
        "cost_g11_pln": round(cost_g11, 2),
        "period_savings_pln": round(total_period_savings, 2)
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
    sales = build_sales_snapshot(db)
    pdf = build_report_pdf(summary, sales)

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
    total_charged = sum(r.battery_charge_kwh for r in records)
    total_discharged = sum(r.battery_discharge_kwh for r in records)

    if from_date and to_date:
        soc_start, soc_end = _boundary_soc(db, d_from, d_to)
        efficiency, _, _ = _battery_efficiency(records, soc_start, soc_end)
    else:
        efficiency, _, _ = _battery_efficiency(records, None, None)
    losses = round(max(0.0, total_charged - total_discharged), 2)

    return {
        "total_charged_kwh": round(total_charged, 2),
        "total_discharged_kwh": round(total_discharged, 2),
        "battery_efficiency_pct": efficiency,
        "battery_losses_kwh": losses,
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

    cum_weighted = 0.0
    daily = []
    for r in rows[-90:]:
        cum_weighted += r.weighted_discharge_kwh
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

@api.get("/api/v1/diagnostics")
def get_system_diagnostics(db = Depends(get_db)):
    latest = db.query(TelemetryRaw).order_by(TelemetryRaw.timestamp.desc()).first()
    total_discharge = sum(r.battery_discharge_kwh for r in db.query(DailyEnergyStats).all())

    telemetry_dict = {
        "pv1_power": latest.pv1_power if latest else 0.0,
        "pv2_power": latest.pv2_power if latest else 0.0,
        "inverter_temp": latest.inverter_temp if latest else 30.0,
        "battery_temp": latest.battery_temp if latest else 25.0,
    }

    report = diagnostics.analyze_telemetry(telemetry_dict, total_discharge)
    return report

@api.get("/api/v1/forecast")
def get_pv_forecast(db = Depends(get_db)):
    forecast = forecaster.get_forecast()
    actual = _pv_actual_w_by_hour(db, date.today())
    for item in forecast.get("hourly_forecast", []):
        try:
            h = int(item["time"][11:13])
        except (ValueError, IndexError):
            h = None
        item["actual_w"] = actual.get(h) if h is not None else None
    return forecast

@api.get("/api/v1/battery/range")
def get_battery_range(db = Depends(get_db)):
    return range_calculator.calculate_range(db)

@api.get("/api/v1/self-sufficiency")
def get_self_sufficiency(db = Depends(get_db)):
    records = db.query(DailyEnergyStats).order_by(DailyEnergyStats.date.desc()).all()
    
    today_record = records[0] if records else None
    today_self_suff = 0.0
    if today_record and (today_record.house_consumption_kwh or 0.0) > 0:
        import_today = (today_record.grid_import_t1_kwh or 0.0) + (today_record.grid_import_t2_kwh or 0.0)
        self_consumed = max(0.0, today_record.house_consumption_kwh - import_today)
        today_self_suff = round(min(100.0, (self_consumed / today_record.house_consumption_kwh) * 100.0), 1)

    current_month = datetime.utcnow().strftime("%Y-%m")
    month_records = [r for r in records if r.date.strftime("%Y-%m") == current_month]
    month_house = sum((r.house_consumption_kwh or 0.0) for r in month_records)
    month_import = sum(((r.grid_import_t1_kwh or 0.0) + (r.grid_import_t2_kwh or 0.0)) for r in month_records)
    month_self_consumed = max(0.0, month_house - month_import)
    month_self_suff = round(min(100.0, (month_self_consumed / month_house) * 100.0), 1) if month_house > 0 else 0.0

    current_streak = 0
    m_streak = 0
    cur_m = 0
    
    chrono_records = sorted(records, key=lambda x: x.date)
    for r in chrono_records:
        imp = (r.grid_import_t1_kwh or 0.0) + (r.grid_import_t2_kwh or 0.0)
        if imp < 0.2:
            cur_m += 1
            if cur_m > m_streak:
                m_streak = cur_m
        else:
            cur_m = 0

    for r in records:
        imp = (r.grid_import_t1_kwh or 0.0) + (r.grid_import_t2_kwh or 0.0)
        if imp < 0.2:
            current_streak += 1
        else:
            break

    last_7_days = []
    for r in records[:7]:
        imp = (r.grid_import_t1_kwh or 0.0) + (r.grid_import_t2_kwh or 0.0)
        house = r.house_consumption_kwh or 0.0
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
        {"title": "Bunkir Energetyczny", "unlocked": m_streak >= 7, "desc": "Passa 7 dni bez poboru z sieci"},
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

@api.get("/api/v1/alerts")
def get_system_alerts(db = Depends(get_db)):
    latest = db.query(TelemetryRaw).order_by(TelemetryRaw.timestamp.desc()).first()
    alerts = []
    if latest:
        total_pv = latest.pv1_power + latest.pv2_power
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
        # 3. Off-grid grid loss alert
        if latest.grid_power == 0.0 and latest.house_power > 100.0:
            alerts.append({
                "title": "Zanik sieci (Off-grid)",
                "message": "PGE wyłączyło prąd, falownik przeszedł w tryb awaryjny (Off-grid).",
                "type": "error"
            })
    return {"alerts": alerts}

app.include_router(api)

if __name__ == "__main__":
    import uvicorn
    uvicorn.run("main:app", host="0.0.0.0", port=8000, reload=True)
