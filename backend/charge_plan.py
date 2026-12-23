"""Battery charging plan for G12W: buy in T2 only what the next T1 hours need."""
from dataclasses import dataclass
from datetime import datetime, timedelta

from energy_flow import ETA_CH, ETA_DIS, ETA_PV

CHARGE = "charge"
HOLD = "hold"
USE = "use"


NOMINAL_VOLTAGE = 51.2
# Deye SE-F16 allows 160 A / 230 A; these are the values Deye recommends for the SE-F16-A.
RECOMMENDED_CHARGE_A = 95
RECOMMENDED_DISCHARGE_A = 157


@dataclass(frozen=True)
class PlannerSettings:
    capacity_kwh: float = 16.0
    reserve_soc: float = 20.0
    max_soc: float = 100.0
    max_charge_kw: float = RECOMMENDED_CHARGE_A * NOMINAL_VOLTAGE / 1000.0
    max_discharge_kw: float = RECOMMENDED_DISCHARGE_A * NOMINAL_VOLTAGE / 1000.0

    def kwh(self, soc):
        return self.capacity_kwh * soc / 100.0

    def soc(self, kwh):
        return 100.0 * kwh / self.capacity_kwh


@dataclass(frozen=True)
class HourForecast:
    start: datetime
    zone: str
    load_kwh: float
    pv_kwh: float


@dataclass(frozen=True)
class PlanSlot:
    start: datetime
    end: datetime
    zone: str
    mode: str
    target_soc: int
    expected_end_soc: int
    load_kwh: float
    pv_kwh: float


@dataclass(frozen=True)
class HourResult:
    battery_kwh: float
    import_kwh: float
    export_kwh: float


def slot_boundaries(day):
    afternoon = 15 if 4 <= day.month <= 9 else 13
    return (6, afternoon, afternoon + 2, 22)


def split_into_slots(hours):
    slots = []
    for hour in hours:
        if not slots or hour.start.hour in slot_boundaries(hour.start):
            slots.append([])
        slots[-1].append(hour)
    return slots


def natural_battery_change(hour, settings):
    """DC energy the battery gains (+) or gives (-) when it covers the house."""
    surplus_ac = hour.pv_kwh * ETA_PV - hour.load_kwh
    change = surplus_ac * ETA_CH if surplus_ac > 0 else surplus_ac / ETA_DIS
    return max(-settings.max_discharge_kw, min(settings.max_charge_kw, change))


def required_energy(hours, settings, use_grid=True):
    """Energy needed at the start of each hour (and after the last one)."""
    reserve, full = settings.kwh(settings.reserve_soc), settings.kwh(settings.max_soc)
    needed = [reserve]
    for hour in reversed(hours):
        change = natural_battery_change(hour, settings)
        if hour.zone == "T2":
            change = settings.max_charge_kw if use_grid else max(change, 0.0)
        needed.append(min(full, max(reserve, needed[-1] - change)))
    return needed[::-1]


def simulate_hour(hour, battery_kwh, mode, target_soc, settings):
    full, target = settings.kwh(settings.max_soc), settings.kwh(target_soc)
    change = natural_battery_change(hour, settings)
    if change < 0:
        change = max(change, min(0.0, target - battery_kwh))
    if mode == CHARGE and battery_kwh + change < target:
        change = min(target - battery_kwh, settings.max_charge_kw)
    change = min(change, full - battery_kwh)
    battery_ac = change / ETA_CH if change > 0 else change * ETA_DIS
    grid = hour.load_kwh - hour.pv_kwh * ETA_PV + battery_ac
    return HourResult(battery_kwh + change, max(grid, 0.0), max(-grid, 0.0))


def _decide(slot, battery_kwh, required_kwh, required_without_grid_kwh, settings):
    if slot[0].zone == "T1":
        return USE, settings.reserve_soc
    if required_kwh > battery_kwh:
        return CHARGE, settings.soc(required_kwh)
    if required_without_grid_kwh < battery_kwh:
        return USE, settings.soc(required_without_grid_kwh)
    return HOLD, settings.soc(battery_kwh)


def build_plan(hours, soc, settings, slot_count=None):
    needed = required_energy(hours, settings)
    needed_without_grid = required_energy(hours, settings, use_grid=False)
    battery = settings.kwh(soc)
    slots, position = [], 0
    for slot in split_into_slots(hours)[:slot_count]:
        position += len(slot)
        mode, target = _decide(slot, battery, needed[position], needed_without_grid[position], settings)
        for hour in slot:
            battery = simulate_hour(hour, battery, mode, target, settings).battery_kwh
        slots.append(PlanSlot(
            start=slot[0].start,
            end=slot[-1].start + timedelta(hours=1),
            zone=slot[0].zone,
            mode=mode,
            target_soc=round(target),
            expected_end_soc=round(settings.soc(battery)),
            load_kwh=round(sum(h.load_kwh for h in slot), 1),
            pv_kwh=round(sum(h.pv_kwh for h in slot), 1),
        ))
    return slots
