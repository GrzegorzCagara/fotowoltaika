"""Translation of the charging plan into Deye time-of-use registers."""
import math
from dataclasses import dataclass, replace
from datetime import timedelta

from charge_plan import (
    CHARGE, HOLD, NOMINAL_VOLTAGE, RECOMMENDED_CHARGE_A, USE,
    natural_battery_change, simulate_hour, slot_boundaries,
)

MAX_CHARGE_A = 108
GRID_CHARGE_A = 128
GRID_CHARGE_ENABLED = 130
SCHEDULE_DAYS = 146
SLOT_TIMES = 148
SLOT_SOCS = 166  # six SOC targets followed by six grid charging switches
GRID_LIMIT = 191  # Grid Peak Shaving, Deye Cloud keeps changing it
FIRST_REGISTER, LAST_REGISTER = 108, GRID_LIMIT

SLOTS = 6
EVERY_DAY = 0xFF
MIN_SOC, MAX_SOC = 20, 100
MIN_CHARGE_A = 40
GENTLE_GRID_A = 20
FINISH_BEFORE_TARIFF_END = 1.1
CLOCK_STEP_MIN = 5
GRID_LIMIT_W = 12_500  # the grid connection allows 14 kW
MATERIAL_SOC_CHANGE, MATERIAL_SOC_CHANGE_LATER = 5, 15
MATERIAL_AMPS_CHANGE, MATERIAL_AMPS_CHANGE_LATER = 10, 30
SOON_MIN = 60


class UnsafeSettings(ValueError):
    pass


@dataclass(frozen=True)
class InverterSettings:
    times: tuple
    socs: tuple
    grid_charge: tuple
    max_charge_a: int
    grid_charge_a: int
    grid_limit_w: int = GRID_LIMIT_W

    def blocks(self):
        self.validate()
        return [
            (MAX_CHARGE_A, (self.max_charge_a,)),
            (GRID_CHARGE_A, (self.grid_charge_a,)),
            (SLOT_TIMES, self.times),
            (SLOT_SOCS, self.socs + self.grid_charge),
            (GRID_LIMIT, (self.grid_limit_w,)),
        ]

    def validate(self):
        problems = [
            (len(self.times) != SLOTS or list(self.times) != sorted(set(self.times)), "godziny"),
            (any(t // 100 > 23 or t % 100 > 59 or t < 0 for t in self.times), "godziny"),
            (len(self.socs) != SLOTS or any(not MIN_SOC <= s <= MAX_SOC for s in self.socs), "poziom baterii"),
            (len(self.grid_charge) != SLOTS or any(g not in (0, 1) for g in self.grid_charge), "ładowanie z sieci"),
            (not 0 < self.max_charge_a <= RECOMMENDED_CHARGE_A, "prąd ładowania"),
            (not 0 < self.grid_charge_a <= RECOMMENDED_CHARGE_A, "prąd ładowania z sieci"),
            (self.grid_limit_w != GRID_LIMIT_W, "limit poboru z sieci"),
        ]
        wrong = [name for bad, name in problems if bad]
        if wrong:
            raise UnsafeSettings(f"Niedozwolone ustawienia: {', '.join(wrong)}")


def parse_settings(registers):
    """registers: values of FIRST_REGISTER..LAST_REGISTER."""
    def at(address, count=1):
        return tuple(registers[address - FIRST_REGISTER:address - FIRST_REGISTER + count])

    return InverterSettings(
        times=at(SLOT_TIMES, SLOTS),
        socs=at(SLOT_SOCS, SLOTS),
        grid_charge=at(SLOT_SOCS + SLOTS, SLOTS),
        max_charge_a=at(MAX_CHARGE_A)[0],
        grid_charge_a=at(GRID_CHARGE_A)[0],
        grid_limit_w=at(GRID_LIMIT)[0],
    )


def segment_starts(day):
    morning, afternoon, evening, night = slot_boundaries(day)
    return (0, morning, afternoon, evening, night, night + 1)


def self_use_settings(day):
    return InverterSettings(
        times=tuple(h * 100 for h in segment_starts(day)),
        socs=(MIN_SOC,) * SLOTS,
        grid_charge=(0,) * SLOTS,
        max_charge_a=RECOMMENDED_CHARGE_A,
        grid_charge_a=GENTLE_GRID_A,
    )


def in_inverter_time(settings, minutes_ahead, current):
    """Move the slots by the error of the inverter clock, without rewriting them for every small drift."""
    nearest = round(minutes_ahead / CLOCK_STEP_MIN) * CLOCK_STEP_MIN
    for step in (nearest, nearest - CLOCK_STEP_MIN, nearest + CLOCK_STEP_MIN):
        moved = _moved(settings, step)
        if abs(minutes_ahead - step) < CLOCK_STEP_MIN and moved.times == current.times:
            return moved
    return _moved(settings, nearest)


def _moved(settings, minutes):
    def move(time):
        hour, minute = divmod((time // 100 * 60 + time % 100 + minutes) % (24 * 60), 60)
        return hour * 100 + minute

    slots = sorted(zip(map(move, settings.times), settings.socs, settings.grid_charge))
    times, socs, grid_charge = zip(*slots)
    return replace(settings, times=times, socs=socs, grid_charge=grid_charge)


def with_override(slots, action, soc):
    if action is None:
        return slots
    target = MAX_SOC if action == CHARGE else round(soc)
    return [replace(slots[0], mode=action, target_soc=target), *slots[1:]]


def settings_for(slots, hours, now, soc, planner):
    starts = segment_starts(now)
    by_segment = [_first_slot_in_segment(slots, now, starts, i) for i in range(SLOTS)]
    grid_a = _grid_charge_amps(slots, now, soc, planner)
    return InverterSettings(
        times=tuple(h * 100 for h in starts),
        socs=tuple(max(MIN_SOC, min(MAX_SOC, s.target_soc)) for s in by_segment),
        grid_charge=tuple(int(s.mode == CHARGE) for s in by_segment),
        max_charge_a=max(grid_a, _gentle_sun_amps(hours, soc, planner)),
        grid_charge_a=grid_a,
    )


def _first_slot_in_segment(slots, now, starts, index):
    first, end = starts[index], (*starts, 24)[index + 1]
    hour = now.replace(minute=0, second=0, microsecond=0)
    for offset in range(24):
        at = hour + timedelta(hours=offset)
        if first <= at.hour < end:
            slot = next((s for s in slots if s.start <= at < s.end), None)
            if slot is not None:
                return slot
    raise UnsafeSettings("Plan jest nieaktualny")


def _grid_charge_amps(slots, now, soc, planner):
    for slot in slots:
        if slot.mode == CHARGE:
            hours = max(0.25, (slot.end - max(slot.start, now)).total_seconds() / 3600.0)
            amps = planner.kwh(slot.target_soc - soc) * 1000.0 / hours / NOMINAL_VOLTAGE
            return max(GENTLE_GRID_A, min(RECOMMENDED_CHARGE_A, _round_up(amps * FINISH_BEFORE_TARIFF_END)))
        soc = slot.expected_end_soc
    return GENTLE_GRID_A


def _round_up(amps):
    return math.ceil(amps / 5.0) * 5


def _gentle_sun_amps(hours, soc, planner):
    """Lowest current that still stores as much of today's sun as the full one."""
    today = [h for h in hours if h.start.date() == hours[0].start.date()]
    sunny = [i for i, h in enumerate(today) if natural_battery_change(h, planner) > 0]
    if not sunny:
        return MIN_CHARGE_A
    until_sunset = today[:sunny[-1] + 1]

    def stored(amps):
        limited = replace(planner, max_charge_kw=amps * NOMINAL_VOLTAGE / 1000.0)
        battery = planner.kwh(soc)
        for hour in until_sunset:
            battery = simulate_hour(hour, battery, USE, planner.reserve_soc, limited).battery_kwh
        return battery

    enough = stored(RECOMMENDED_CHARGE_A) - planner.kwh(2)
    return next(a for a in range(MIN_CHARGE_A, RECOMMENDED_CHARGE_A + 1, 5) if stored(a) >= enough)


def needs_write(current, wanted, clock):
    """Ignore small corrections, and bigger ones for later hours, so the inverter memory is not rewritten all the time."""
    if current.times != wanted.times or current.grid_limit_w != wanted.grid_limit_w:
        return True
    soon = [_starts_soon(wanted.times, i, clock) for i in range(SLOTS)]
    if _amps_differ(current, wanted, any(near and grid for near, grid in zip(soon, wanted.grid_charge))):
        return True
    return any(
        abs(soc - new_soc) >= (MATERIAL_SOC_CHANGE if near else MATERIAL_SOC_CHANGE_LATER)
        or (grid != new_grid and new_soc <= MIN_SOC)
        for soc, new_soc, grid, new_grid, near
        in zip(current.socs, wanted.socs, current.grid_charge, wanted.grid_charge, soon)
    )


def _starts_soon(times, index, clock):
    """True also for the slot that is active now."""
    def minutes_until(time):
        return (time // 100 * 60 + time % 100 - clock.hour * 60 - clock.minute) % (24 * 60)

    until_start, until_end = minutes_until(times[index]), minutes_until(times[(index + 1) % SLOTS])
    active = until_start == 0 or 0 < until_end < until_start
    return active or until_start <= SOON_MIN


def _amps_differ(current, wanted, grid_charging_soon):
    allowed = MATERIAL_AMPS_CHANGE if grid_charging_soon else MATERIAL_AMPS_CHANGE_LATER
    sun_needs_more = wanted.max_charge_a - current.max_charge_a >= MATERIAL_AMPS_CHANGE
    return (sun_needs_more
            or abs(wanted.max_charge_a - current.max_charge_a) >= allowed
            or abs(wanted.grid_charge_a - current.grid_charge_a) >= allowed)
