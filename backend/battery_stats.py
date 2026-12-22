"""How the battery was really used in a period, for judging its long-term health."""
from datetime import timedelta

from sqlalchemy import case, func

from charge_plan import NOMINAL_VOLTAGE, RECOMMENDED_CHARGE_A
from energy_flow import ETA_CH
from models import DailyEnergyStats, TelemetryRaw

ABSOLUTE_CHARGE_A = 160
ACTIVE_W = 100
COLD_C = 10
FULL_SOC = 95
CHARGE_BANDS_KW = ((0.1, 2.5), (2.5, 4.9), (4.9, 8.2), (8.2, None))
SOC_BANDS = ((0, 20), (20, 50), (50, 80), (80, 95), (95, None))


def _count(condition):
    return func.coalesce(func.sum(case((condition, 1), else_=0)), 0)


def _between(column, low, high):
    return column >= low if high is None else (column >= low) & (column < high)


def _day_columns():
    power, soc = TelemetryRaw.battery_power, TelemetryRaw.soc
    charging, discharging = power <= -ACTIVE_W, power >= ACTIVE_W
    return {
        "samples": func.count(TelemetryRaw.id),
        "charging": _count(charging),
        "discharging": _count(discharging),
        "charge_w_sum": func.sum(case((charging, -power), else_=0)),
        "discharge_w_sum": func.sum(case((discharging, power), else_=0)),
        "max_charge_w": func.max(-power),
        "max_discharge_w": func.max(power),
        "above_recommended": _count(-power > RECOMMENDED_CHARGE_A * NOMINAL_VOLTAGE),
        "above_limit": _count(-power > ABSOLUTE_CHARGE_A * NOMINAL_VOLTAGE),
        "cold_charging": _count(charging & (TelemetryRaw.battery_temp < COLD_C)),
        "soc_min": func.min(soc),
        "soc_max": func.max(soc),
        "soc_sum": func.sum(soc),
        "temp_min": func.min(TelemetryRaw.battery_temp),
        "temp_max": func.max(TelemetryRaw.battery_temp),
        "temp_sum": func.sum(TelemetryRaw.battery_temp),
        "temp_samples": func.count(TelemetryRaw.battery_temp),
        **{f"charge_band_{i}": _count(_between(-power, low * 1000, high and high * 1000))
           for i, (low, high) in enumerate(CHARGE_BANDS_KW)},
        **{f"soc_band_{i}": _count(_between(soc, low, high)) for i, (low, high) in enumerate(SOC_BANDS)},
    }


def _read_day(db, day, bounds):
    columns = _day_columns()
    start, end = bounds(day)
    values = (db.query(*columns.values())
              .filter(TelemetryRaw.timestamp >= start, TelemetryRaw.timestamp < end).one())
    return dict(zip(columns, values))


def _charged_from_grid_dc_kwh(record):
    ac_kwh = (record.grid_battery_charge_t1_kwh or 0.0) + (record.grid_battery_charge_t2_kwh or 0.0)
    return ac_kwh * ETA_CH


def _percent(part, whole):
    return 100.0 * part / whole if whole else 0.0


def battery_stats(db, d_from, d_to, bounds, capacity_kwh):
    """bounds: function giving the naive UTC start and end of a local day."""
    records = (db.query(DailyEnergyStats)
               .filter(DailyEnergyStats.date >= d_from, DailyEnergyStats.date <= d_to)
               .order_by(DailyEnergyStats.date).all())
    days = []
    for record in records:
        raw = _read_day(db, record.date, bounds)
        if raw["samples"]:
            days.append((record, raw))
    if not days:
        return None

    def total(key):
        return sum(raw[key] or 0 for _, raw in days)

    def known(key):
        return [raw[key] for _, raw in days if raw[key] is not None]

    samples, charging = total("samples"), total("charging")
    discharge_kwh = sum(r.battery_discharge_kwh or 0.0 for r, _ in days)
    cycles = discharge_kwh / capacity_kwh
    return {
        "days": len(days),
        "cycles": cycles,
        "cycles_per_year": cycles / len(days) * 365,
        "charge_kwh": sum(r.battery_charge_kwh or 0.0 for r, _ in days),
        "discharge_kwh": discharge_kwh,
        "charge_from_grid_kwh": sum(_charged_from_grid_dc_kwh(r) for r, _ in days),
        "avg_charge_kw": total("charge_w_sum") / charging / 1000.0 if charging else 0.0,
        "max_charge_kw": max(known("max_charge_w")) / 1000.0,
        "avg_discharge_kw": total("discharge_w_sum") / total("discharging") / 1000.0 if total("discharging") else 0.0,
        "max_discharge_kw": max(known("max_discharge_w")) / 1000.0,
        "above_recommended_pct": _percent(total("above_recommended"), charging),
        "above_limit_pct": _percent(total("above_limit"), charging),
        "cold_charging_pct": _percent(total("cold_charging"), charging),
        "charge_bands": [(band, _percent(total(f"charge_band_{i}"), charging)) for i, band in enumerate(CHARGE_BANDS_KW)],
        "soc_bands": [(band, _percent(total(f"soc_band_{i}"), samples)) for i, band in enumerate(SOC_BANDS)],
        "soc_avg": total("soc_sum") / samples,
        "soc_min": min(known("soc_min")),
        "soc_max": max(known("soc_max")),
        "temp_min": min(known("temp_min"), default=None),
        "temp_max": max(known("temp_max"), default=None),
        "temp_avg": total("temp_sum") / total("temp_samples") if total("temp_samples") else None,
        "daily": [_day_row(record, raw) for record, raw in days],
    }


def _day_row(record, raw):
    return {
        "date": record.date,
        "pv_kwh": record.pv_kwh or 0.0,
        "charge_kwh": record.battery_charge_kwh or 0.0,
        "from_grid_kwh": _charged_from_grid_dc_kwh(record),
        "discharge_kwh": record.battery_discharge_kwh or 0.0,
        "max_charge_kw": max(0.0, raw["max_charge_w"] or 0.0) / 1000.0,
        "soc_min": raw["soc_min"],
        "soc_max": raw["soc_max"],
        "full_pct": _percent(raw[f"soc_band_{len(SOC_BANDS) - 1}"], raw["samples"]),
        "temp_min": raw["temp_min"],
        "temp_max": raw["temp_max"],
        "import_t1_kwh": record.grid_import_t1_kwh or 0.0,
    }
