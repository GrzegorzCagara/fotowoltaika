from datetime import date, datetime, timedelta, timezone
from math import ceil
import time
from zoneinfo import ZoneInfo

from models import TelemetryRaw

WARSAW = ZoneInfo("Europe/Warsaw")


def _local_today():
    return datetime.now(WARSAW).date()


def _localize_utc(ts):
    """Naive UTC timestamp from SQLite -> aware Warsaw datetime."""
    return ts.replace(tzinfo=timezone.utc).astimezone(WARSAW)


def _local_day_bounds_utc(day):
    """Naive-UTC [start, end) bounds for a Warsaw local calendar day."""
    start_local = datetime.combine(day, datetime.min.time()).replace(tzinfo=WARSAW)
    end_local = datetime.combine(day + timedelta(days=1), datetime.min.time()).replace(tzinfo=WARSAW)
    return (
        start_local.astimezone(timezone.utc).replace(tzinfo=None),
        end_local.astimezone(timezone.utc).replace(tzinfo=None),
    )


def _fmt_local_hhmm(ts):
    return _localize_utc(ts).strftime("%H:%M")

# Grid voltage thresholds (V). Above 253 V the inverter must limit export
# to protect the user's supply fuse ("strażnik bezpiecznika").
VOLTAGE_GOOD_MAX = 248.0
VOLTAGE_CRIT_MAX = 253.0
VOLTAGE_CRIT_BAND = 10.0      # volts above 253 -> export fully clipped at 253+band
VOLTAGE_LOSS_RATE = 0.25      # PLN/kWh used for the loss estimate (approx. RCE)

SERIES_MAX_POINTS = 120
MAX_SAMPLE_GAP_S = 600
_MONTH_TTL_S = 300

_MONTH_CACHE = {}


def _max_v(r):
    vals = [v for v in (r.l1_voltage, r.l2_voltage, r.l3_voltage) if v is not None]
    return max(vals) if vals else None


def _phases_of(r):
    return [r.l1_voltage, r.l2_voltage, r.l3_voltage]


def _estimate_losses(rows):
    """Estimated export energy curtailed by the >253 V protection.

    When the grid voltage rises above 253 V the inverter derates export
    roughly proportionally (full limit at ~263 V). We apply that factor to
    the potential surplus (pv - house - battery) that would otherwise have
    been exported. This is an estimate — the inverter never reports the
    un-clipped value.
    """
    total_kwh = 0.0
    prev = None
    for r in rows:
        if prev is not None:
            gap = (r.timestamp - prev.timestamp).total_seconds()
            if 0 < gap <= MAX_SAMPLE_GAP_S:
                v_cur = _max_v(r)
                v_prev = _max_v(prev)
                over = (v_cur or 0.0) > VOLTAGE_CRIT_MAX or (v_prev or 0.0) > VOLTAGE_CRIT_MAX
                if over and v_cur and v_prev:
                    v_avg = (v_prev + v_cur) / 2.0
                    derating = min(1.0, max(0.0, (v_avg - VOLTAGE_CRIT_MAX) / VOLTAGE_CRIT_BAND))
                    pv_avg = ((prev.pv1_power + prev.pv2_power) + (r.pv1_power + r.pv2_power)) / 2.0
                    house_avg = (prev.house_power + r.house_power) / 2.0
                    batt_avg = (prev.battery_power + r.battery_power) / 2.0
                    # battery_power: + discharge, - charge; surplus sent to grid
                    # is pv + battery discharge - house consumption.
                    potential = max(0.0, pv_avg + batt_avg - house_avg)
                    total_kwh += derating * potential * gap / 3600000.0
        prev = r
    return round(total_kwh, 2)


def _fuse_guard(rows, latest_phase):
    active = any((v or 0.0) > VOLTAGE_CRIT_MAX for v in latest_phase)
    count = 0
    last_time = None
    prev_over = False
    for r in rows:
        v = _max_v(r)
        if v is None:
            continue
        over = v > VOLTAGE_CRIT_MAX
        if over and not prev_over:
            count += 1
        if over:
            last_time = r.timestamp
        prev_over = over

    if latest_phase and any(v is not None for v in latest_phase):
        if active:
            status = "aktywny"
        elif count > 0:
            status = "chronił dziś"
        else:
            status = "bezpiecznie"
    else:
        status = "—"

    return {
        "status": status,
        "active": active,
        "today_count": count,
        "last_event_time": (_fmt_local_hhmm(last_time) if last_time else None),
    }


def build_voltage_month_stats(db, day=None):
    """Per-day overvoltage losses for the (current) month — for the "Straty
    przez 253 V" card. Cached, since old days never change."""
    day = day or _local_today()
    key = day.strftime("%Y-%m")
    now = time.time()
    cached = _MONTH_CACHE.get(key)
    if cached and now - cached[0] < _MONTH_TTL_S:
        return cached[1]

    month_start = day.replace(day=1)
    start, _ = _local_day_bounds_utc(month_start)
    _, end = _local_day_bounds_utc(day)
    rows = (
        db.query(TelemetryRaw)
        .filter(TelemetryRaw.timestamp >= start, TelemetryRaw.timestamp < end)
        .order_by(TelemetryRaw.timestamp.asc())
        .all()
    )

    def bucket(r):
        return days.setdefault(_localize_utc(r.timestamp).date(), {"kwh": 0.0, "episodes": 0, "over_sec": 0})

    days = {}
    prev = None
    for r in rows:
        b = bucket(r)
        v_cur = _max_v(r)
        over = v_cur is not None and v_cur > VOLTAGE_CRIT_MAX
        if prev is not None:
            gap = (r.timestamp - prev.timestamp).total_seconds()
            v_prev = _max_v(prev)
            prev_over = v_prev is not None and v_prev > VOLTAGE_CRIT_MAX
            if 0 < gap <= MAX_SAMPLE_GAP_S:
                if over and not prev_over:
                    b["episodes"] += 1
                if over or prev_over:
                    b["over_sec"] += gap
            if over and v_cur and v_prev:
                b["kwh"] += _interval_loss_kwh(prev, r)
        prev = r

    series = []
    total_kwh = 0.0
    total_ep = 0
    days_with_events = 0
    cur = month_start
    while cur <= day:
        b = days.get(cur, {"kwh": 0.0, "episodes": 0, "over_sec": 0})
        series.append({"date": cur.isoformat(), "kwh": round(b["kwh"], 2)})
        total_kwh += b["kwh"]
        total_ep += b["episodes"]
        if b["episodes"] > 0:
            days_with_events += 1
        cur += timedelta(days=1)

    result = {
        "period": key,
        "sum_kwh": round(total_kwh, 2),
        "sum_pln": round(total_kwh * VOLTAGE_LOSS_RATE, 2),
        "episodes": total_ep,
        "days_with_events": days_with_events,
        "series": series,
        "estimated": True,
    }
    _MONTH_CACHE[key] = (now, result)
    return result


def _interval_loss_kwh(prev, r):
    """Derated export loss (kWh) for a single telemetry interval."""
    gap = (r.timestamp - prev.timestamp).total_seconds()
    if gap <= 0 or gap > MAX_SAMPLE_GAP_S:
        return 0.0
    v_prev = _max_v(prev)
    v_cur = _max_v(r)
    if not (v_prev and v_cur):
        return 0.0
    v_avg = (v_prev + v_cur) / 2.0
    if v_avg <= VOLTAGE_CRIT_MAX:
        return 0.0
    derating = min(1.0, max(0.0, (v_avg - VOLTAGE_CRIT_MAX) / VOLTAGE_CRIT_BAND))
    pv_avg = ((prev.pv1_power + prev.pv2_power) + (r.pv1_power + r.pv2_power)) / 2.0
    house_avg = (prev.house_power + r.house_power) / 2.0
    batt_avg = (prev.battery_power + r.battery_power) / 2.0
    # battery_power: + discharge, - charge -> surplus exportable = pv + batt - house.
    potential = max(0.0, pv_avg + batt_avg - house_avg)
    return derating * potential * gap / 3600000.0


def build_voltage_snapshot(db, day=None):
    day = day or _local_today()
    start, end = _local_day_bounds_utc(day)

    rows = (
        db.query(TelemetryRaw)
        .filter(TelemetryRaw.timestamp >= start, TelemetryRaw.timestamp < end)
        .order_by(TelemetryRaw.timestamp.asc())
        .all()
    )

    latest_phase = [None, None, None]
    for r in reversed(rows):
        vals = _phases_of(r)
        if any(v is not None for v in vals):
            latest_phase = vals
            break

    if not rows or all(v is None for v in latest_phase):
        return {
            "latest": None,
            "status": "brak",
            "today_max": None,
            "series": [],
            "overvoltage_seconds": 0,
            "losses": {"kwh": 0.0, "pln": 0.0, "estimated": True},
            "fuse_guard": {"status": "—", "active": False, "today_count": 0, "last_event_time": None},
            "month": build_voltage_month_stats(db, day),
        }

    phase_vals = [v for v in latest_phase if v is not None]
    if any(v > VOLTAGE_CRIT_MAX for v in phase_vals):
        status = "crit"
    elif any(v >= VOLTAGE_GOOD_MAX for v in phase_vals):
        status = "warn"
    else:
        status = "ok"

    # Highest single-phase reading of the day + its time.
    best = None
    best_time = None
    for r in rows:
        v = _max_v(r)
        if v is not None and (best is None or v > best):
            best = v
            best_time = r.timestamp

    # Downsampled daily series (avg and max of the phases per sample).
    step = max(1, ceil(len(rows) / SERIES_MAX_POINTS))
    series = []
    for i in range(0, len(rows), step):
        r = rows[i]
        vals = [v for v in _phases_of(r) if v is not None]
        if not vals:
            continue
        avg = sum(vals) / len(vals)
        series.append({
            "time": _fmt_local_hhmm(r.timestamp),
            "avg": round(avg, 1),
            "max": round(max(vals), 1),
        })
    last_idx = ((len(rows) - 1) // step) * step
    if last_idx != len(rows) - 1:
        r = rows[-1]
        vals = [v for v in _phases_of(r) if v is not None]
        if vals:
            series.append({
                "time": _fmt_local_hhmm(r.timestamp),
                "avg": round(sum(vals) / len(vals), 1),
                "max": round(max(vals), 1),
            })

    # Time spent above the critical threshold.
    over_seconds = 0
    prev = None
    for r in rows:
        if prev is not None:
            gap = (r.timestamp - prev.timestamp).total_seconds()
            if 0 < gap <= MAX_SAMPLE_GAP_S:
                v_cur = _max_v(r)
                v_prev = _max_v(prev)
                if (v_cur or 0.0) > VOLTAGE_CRIT_MAX or (v_prev or 0.0) > VOLTAGE_CRIT_MAX:
                    over_seconds += gap
        prev = r

    losses_kwh = _estimate_losses(rows)

    return {
        "latest": {
            "time": _fmt_local_hhmm(([r for r in reversed(rows) if any(v is not None for v in _phases_of(r))][0]).timestamp),
            "l1": latest_phase[0],
            "l2": latest_phase[1],
            "l3": latest_phase[2],
            "avg": round(sum(v for v in latest_phase if v is not None) / len([v for v in latest_phase if v is not None]), 1),
            "max": round(max(v for v in latest_phase if v is not None), 1),
        },
        "status": status,
        "today_max": {
            "time": _fmt_local_hhmm(best_time),
            "voltage": round(best, 1),
        } if best is not None else None,
        "series": series,
        "overvoltage_seconds": int(over_seconds),
        "losses": {
            "kwh": losses_kwh,
            "pln": round(losses_kwh * VOLTAGE_LOSS_RATE, 2),
            "estimated": True,
        },
        "fuse_guard": _fuse_guard(rows, latest_phase),
        "month": build_voltage_month_stats(db, day),
    }