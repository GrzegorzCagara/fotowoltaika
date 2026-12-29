from dataclasses import replace
from datetime import datetime, timedelta, timezone

import pytest
from sqlalchemy.orm import sessionmaker

from charge_plan import HourForecast, PlannerSettings, build_plan
from charge_shadow import to_local
from g12w_calculator import G12WCalculator
from inverter_clock import ClockError, InverterClock, decode_time
from inverter_control import AUTO, CONFLICT, OFF, MIN_GRID_A, ControlError, InverterControl
from inverter_settings import (
    FIRST_REGISTER, InverterSettings, UnsafeSettings, needs_write, self_use_settings, settings_for,
)
from models import ControlState, ControlWrite, TelemetryRaw

EVENING = datetime(2026, 12, 8, 21, 5)   # 22:05 in Warsaw
LOCAL_EVENING = datetime(2026, 12, 8, 22, 5)
ALLOWED = {108, 128, *range(148, 154), *range(166, 178), 191}


def encode_time(at):
    return ((at.year - 2000) << 8 | at.month, at.day << 8 | at.hour, at.minute << 8 | at.second)


class FakeInverter:
    """Starts with the registers read from the real inverter on 2026-12-22."""

    def __init__(self):
        self.registers = [0] * 200
        self.registers[62:65] = encode_time(LOCAL_EVENING)
        self.registers[108:110] = [150, 150]
        self.registers[128:131] = [40, 0, 1]
        self.registers[141:147] = [1, 1, 6000, 0, 1, 255]
        self.registers[148:154] = [100, 500, 900, 1300, 1700, 2100]
        self.registers[154:160] = [12000] * 6
        self.registers[166:172] = [21] * 6
        self.registers[178], self.registers[191] = 11064, 1749
        self.writes = []
        self.offline = self.ignores_writes = False

    def read(self, start, quantity):
        if self.offline:
            raise TimeoutError("offline")
        return self.registers[start:start + quantity]

    def write(self, start, values):
        if self.offline:
            raise TimeoutError("offline")
        self.writes.append((start, tuple(values)))
        if not self.ignores_writes:
            self.registers[start:start + len(values)] = values


class FakePlanService:
    settings = PlannerSettings()

    def __init__(self, soc=50, load=1.5, pv=None):
        self.soc, self.load, self.pv, self.available = soc, load, pv or {}, True
        self.now = EVENING

    def current_plan(self):
        if not self.available:
            return None
        calculator, first = G12WCalculator(), self.now.replace(minute=0)
        hours = [HourForecast(at, calculator.get_tariff_zone(at), self.load, self.pv.get(at.hour, 0.0))
                 for at in (to_local(first + timedelta(hours=i)) for i in range(96))]
        return {"soc": self.soc, "hours": hours, "slots": build_plan(hours, self.soc, self.settings, 5)}


@pytest.fixture
def setup(db):
    inverter, plans = FakeInverter(), FakePlanService()
    control = InverterControl(sessionmaker(bind=db.get_bind()), plans, inverter,
                              InverterClock(inverter, lambda: LOCAL_EVENING))
    return control, inverter, plans


def enable(control):
    control.probe(EVENING)
    control.set_mode(AUTO, EVENING)


def state_of(db):
    db.expire_all()
    return db.get(ControlState, 1)


def test_nothing_is_written_while_control_is_off(setup):
    control, inverter, _ = setup
    control.tick(EVENING)
    control.protect_connection(EVENING)
    assert inverter.writes == []


def test_control_cannot_start_without_a_successful_probe(setup):
    control, inverter, _ = setup
    with pytest.raises(ControlError):
        control.set_mode(AUTO, EVENING)
    inverter.ignores_writes = True
    with pytest.raises(ControlError):
        control.probe(EVENING)
    with pytest.raises(ControlError):
        control.set_mode(AUTO, EVENING)


def test_probe_puts_the_old_value_back(setup):
    control, inverter, _ = setup
    before = list(inverter.registers)
    control.probe(EVENING)
    assert inverter.registers == before
    assert inverter.writes == [(128, (35,)), (128, (40,))]


def test_workday_schedule_is_written_and_confirmed(setup, db):
    control, inverter, _ = setup
    before = list(inverter.registers)
    enable(control)
    r = inverter.registers
    assert r[148:154] == [0, 600, 1300, 1500, 2200, 2300]
    assert r[172:178] == [1, 0, 1, 0, 1, 1]
    assert r[167] == r[169] == 20
    assert r[166] == r[170] == r[171] > 80
    assert r[108] <= 95 and r[128] <= 95
    assert r[191] == 12_500
    assert r[143] == 6000
    untouched = [i for i in range(200) if i not in ALLOWED]
    assert [r[i] for i in untouched] == [before[i] for i in untouched]
    assert db.query(ControlWrite).one().confirmed


def test_unchanged_plan_is_not_written_again(setup):
    control, inverter, plans = setup
    enable(control)
    count = len(inverter.writes)
    plans.soc = 52
    control.tick(EVENING + timedelta(minutes=15))
    assert len(inverter.writes) == count


def test_repeated_outside_changes_stop_the_control(setup, db):
    control, inverter, _ = setup
    enable(control)
    for i in range(3):
        inverter.registers[166:172] = [21] * 6
        control.tick(EVENING + timedelta(minutes=15 * (i + 1)))
    assert state_of(db).mode == CONFLICT
    count = len(inverter.writes)
    control.tick(EVENING + timedelta(hours=2))
    assert len(inverter.writes) == count
    assert control.alerts(db)[0]["title"] == "Sterowanie zatrzymane"


def test_rare_outside_changes_are_corrected(setup, db):
    control, inverter, plans = setup
    enable(control)
    for day in range(3):
        plans.now = EVENING + timedelta(days=day, hours=day, minutes=1)
        inverter.registers[166:172] = [21] * 6
        control.tick(plans.now)
    assert state_of(db).mode == AUTO
    assert inverter.registers[166] > 80


def test_offline_inverter_raises_an_alert_and_recovers(setup, db):
    control, inverter, _ = setup
    enable(control)
    inverter.offline = True
    control.tick(EVENING + timedelta(minutes=15))
    assert control.needs_retry()
    assert control.alerts(db, EVENING + timedelta(minutes=20)) == []
    db.expire_all()
    assert control.alerts(db, EVENING + timedelta(minutes=50))[0]["title"] == "Sterowanie nie działa"
    inverter.offline = False
    control.tick(EVENING + timedelta(minutes=55))
    assert not control.needs_retry()
    assert state_of(db).external_changes == 0


def test_missing_plan_keeps_the_schedule_in_the_inverter(setup):
    control, inverter, plans = setup
    enable(control)
    before = list(inverter.registers)
    plans.available = False
    control.tick(EVENING + timedelta(minutes=15))
    plans.available = True
    control.tick(EVENING + timedelta(days=9))
    assert inverter.registers == before
    assert control.needs_retry()


def test_switching_off_leaves_plain_self_use(setup, db):
    control, inverter, _ = setup
    enable(control)
    control.set_mode(OFF, EVENING)
    assert inverter.registers[166:178] == [20] * 6 + [0] * 6
    assert state_of(db).mode == OFF


def test_override_lasts_only_until_the_end_of_the_slot(setup, db):
    control, inverter, plans = setup
    plans.soc = 60
    enable(control)
    control.override("hold", EVENING)
    assert (inverter.registers[170], inverter.registers[176]) == (60, 0)
    assert inverter.registers[168] > 60
    plans.now = EVENING + timedelta(hours=8)
    control.tick(plans.now)
    assert state_of(db).override_action is None


def test_heavy_import_slows_down_charging(setup, db):
    control, inverter, _ = setup
    enable(control)
    amps = inverter.registers[128]
    db.add(TelemetryRaw(timestamp=EVENING, grid_power=13_500, battery_power=-3000, soc=50))
    db.commit()
    control.protect_connection(EVENING)
    assert inverter.registers[128] == MIN_GRID_A < amps
    control.tick(EVENING + timedelta(minutes=15))
    assert inverter.registers[128] == MIN_GRID_A


def test_schedule_disabled_in_the_inverter_is_reported(setup):
    control, inverter, _ = setup
    inverter.registers[146] = 0
    with pytest.raises(ControlError):
        control.probe(EVENING)


@pytest.mark.parametrize("change", [
    {"socs": (10, 20, 20, 20, 20, 20)}, {"socs": (20, 20, 101, 20, 20, 20)}, {"max_charge_a": 150},
    {"grid_limit_w": 1000}, {"grid_limit_w": 14_500}, {"max_charge_a": 0}, {"grid_charge_a": 96}, {"times": (0, 600, 600, 1500, 2200, 2300)},
    {"times": (0, 660, 1300, 1500, 2200, 2300)}, {"grid_charge": (0, 0, 0, 0, 0, 3)},
])
def test_unsafe_settings_never_reach_the_inverter(change):
    with pytest.raises(UnsafeSettings):
        replace(self_use_settings(datetime(2026, 12, 8)), **change).blocks()


@pytest.mark.parametrize("month", [1, 4, 7, 10, 12])
@pytest.mark.parametrize("hour", range(0, 24))
@pytest.mark.parametrize("soc", [8, 45, 100])
def test_every_plan_gives_safe_settings(month, hour, soc):
    plans = FakePlanService(soc=soc, pv={h: 7.0 for h in range(9, 17)} if month in (4, 7) else {})
    plans.now = datetime(2026, month, 9, hour, 20)
    plan = plans.current_plan()
    settings_for(plan["slots"], plan["hours"], to_local(plans.now), soc, plans.settings).blocks()


def test_sunny_day_charges_slowly_and_strongly_only_when_needed():
    def amps(sunny_hours, soc):
        plans = FakePlanService(soc=soc, load=0.4, pv={h: 9.0 for h in sunny_hours})
        plans.now = datetime(2026, 7, 7, 5)
        plan = plans.current_plan()
        return settings_for(plan["slots"], plan["hours"], to_local(plans.now), soc, plans.settings).max_charge_a

    assert amps(range(8, 18), 60) == 40
    assert 60 < amps(range(11, 15), 20) <= 95


def test_small_corrections_do_not_wear_the_inverter_memory():
    base = self_use_settings(datetime(2026, 12, 8))
    night = datetime(2026, 12, 8, 1)
    assert not needs_write(base, replace(base, socs=(24,) + base.socs[1:]), night)
    assert needs_write(base, replace(base, socs=(60,) + base.socs[1:]), night)
    assert needs_write(replace(base, grid_charge=(1,) + base.grid_charge[1:]), base, night)


def morning_plan(night_soc, amps, max_amps=None):
    return InverterSettings((0, 600, 1300, 1500, 2200, 2300), (night_soc, 20, 100, 20, night_soc, night_soc),
                            (1, 0, 1, 0, 1, 1), max_amps or amps, amps)


def writes_during(plans):
    current, count = None, 0
    for at, wanted in plans:
        hour, minute = map(int, at.split(":"))
        if current is None or needs_write(current, wanted, datetime(2026, 12, 29, hour, minute)):
            current, count = wanted, count + 1
    return count


def test_corrections_for_later_hours_wait():
    """Plans of 2026-12-29, when every one of them was written."""
    assert writes_during([("9:05", morning_plan(58, 85)), ("9:11", morning_plan(57, 70)),
                          ("9:56", morning_plan(63, 70)), ("10:11", morning_plan(63, 60))]) == 1


def test_postponed_correction_is_written_before_charging_starts():
    before, wanted = morning_plan(58, 60), morning_plan(58, 45)
    assert not needs_write(before, wanted, datetime(2026, 12, 29, 11, 55))
    assert needs_write(before, wanted, datetime(2026, 12, 29, 12, 5))
    assert needs_write(before, wanted, datetime(2026, 12, 29, 13, 30))
    before, wanted = morning_plan(58, 60), morning_plan(66, 60)
    assert not needs_write(before, wanted, datetime(2026, 12, 29, 20, 55))
    for hour, minute in ((21, 5), (22, 30), (23, 30), (3, 0)):
        assert needs_write(before, wanted, datetime(2026, 12, 29, hour, minute))


def test_big_change_for_later_and_more_sun_are_written_at_once():
    morning, before = datetime(2026, 12, 29, 9), morning_plan(40, 40)
    assert needs_write(before, morning_plan(60, 40), morning)
    assert needs_write(before, morning_plan(40, 75), morning)
    assert needs_write(before, morning_plan(40, 40, max_amps=50), morning)


def test_changed_grid_limit_is_put_back_and_counted(setup, db):
    control, inverter, _ = setup
    enable(control)
    inverter.registers[191] = 1000
    control.tick(EVENING + timedelta(minutes=15))
    assert inverter.registers[191] == 12_500
    assert state_of(db).external_changes == 1


def test_state_saved_before_the_grid_limit_was_added_still_loads(setup, db):
    control, inverter, _ = setup
    enable(control)
    state = state_of(db)
    state.written = state.written.replace(', "grid_limit_w": 12500', "")
    db.commit()
    control.protect_connection(EVENING)
    control.tick(EVENING + timedelta(minutes=15))
    assert state_of(db).mode == AUTO
    assert state_of(db).external_changes == 0


@pytest.mark.parametrize("load, soc", [(0.7, 20), (1.0, 20), (1.5, 20), (1.5, 60)])
def test_night_charging_ends_shortly_before_the_expensive_tariff(setup, load, soc):
    control, inverter, plans = setup
    plans.load, plans.soc = load, soc
    enable(control)
    target, reached_at = inverter.registers[170], None
    for minute in range(0, 8 * 60 - 5, 5):
        now = EVENING + timedelta(minutes=minute)
        plans.now = now
        control.tick(now)
        if inverter.registers[128] and plans.soc < target:
            plans.soc = min(target, plans.soc + inverter.registers[128] * 51.2 / 1000 / 12 / 16 * 100)
        if reached_at is None and plans.soc >= target - 1:
            reached_at = to_local(now)
    assert target > soc
    assert reached_at is not None and reached_at.hour < 6
    assert reached_at.hour >= 3


def test_sunny_forecast_leaves_room_in_the_battery(setup):
    control, inverter, plans = setup
    plans.soc = 20
    enable(control)
    cloudy_target = inverter.registers[170]
    plans.pv = {hour: 5.0 for hour in range(9, 15)}
    sunny = plans.current_plan()["slots"][0]
    assert sunny.target_soc < cloudy_target - 20


def set_inverter_clock(inverter, at):
    inverter.registers[62:65] = encode_time(at)


def charging_at(registers, local, minutes_ahead):
    """What the inverter does at a real time, judged by its own clock."""
    shown = local + timedelta(minutes=minutes_ahead)
    time = shown.hour * 100 + shown.minute
    slot = max((i for i in range(6) if registers[148 + i] <= time), default=5)
    return registers[166 + slot], registers[172 + slot]


def test_clock_registers_read_from_the_real_inverter():
    assert decode_time([6668, 5901, 10253]) == datetime(2026, 12, 23, 13, 40, 13)
    assert encode_time(datetime(2026, 12, 23, 13, 40, 13)) == (6668, 5901, 10253)
    with pytest.raises(ClockError):
        decode_time([0, 0, 0])


@pytest.mark.parametrize("error", [0, 47, -5, -60, 60, 300, -719, 719, 24 * 60 * 400 + 47])
def test_charging_follows_real_time_whatever_the_inverter_clock_shows(setup, error):
    control, inverter, _ = setup
    enable(control)
    right = list(inverter.registers)
    set_inverter_clock(inverter, LOCAL_EVENING + timedelta(minutes=error))
    control.tick(EVENING)
    assert list(inverter.registers[148:154]) == sorted(set(inverter.registers[148:154]))
    for minute in range(0, 24 * 60, 10):
        at = datetime(2026, 12, 9) + timedelta(minutes=minute)
        if at.minute in (0, 50):
            continue
        assert charging_at(inverter.registers, at, error) == charging_at(right, at, 0), at


def test_slots_move_by_the_clock_error(setup):
    control, inverter, _ = setup
    set_inverter_clock(inverter, LOCAL_EVENING + timedelta(minutes=46))
    enable(control)
    assert list(inverter.registers[148:154]) == [45, 645, 1345, 1545, 2245, 2345]


def test_small_drift_does_not_rewrite_the_schedule(setup, db):
    control, inverter, _ = setup
    enable(control)
    inverter.writes.clear()
    for minutes in (1, 3, 4, 2, -4):
        set_inverter_clock(inverter, LOCAL_EVENING + timedelta(minutes=minutes))
        control.tick(EVENING)
    assert inverter.writes == []
    set_inverter_clock(inverter, LOCAL_EVENING + timedelta(minutes=5))
    control.tick(EVENING)
    assert inverter.registers[148] == 5
    assert state_of(db).external_changes == 0


def test_clock_is_never_written(setup):
    control, inverter, _ = setup
    set_inverter_clock(inverter, LOCAL_EVENING + timedelta(minutes=46))
    enable(control)
    control.set_mode(OFF, EVENING)
    assert all(start >= 108 for start, _ in inverter.writes)


def test_schedule_is_not_written_when_the_clock_makes_no_sense(setup, db):
    control, inverter, _ = setup
    control.probe(EVENING)
    inverter.registers[62:65] = [0, 0, 0]
    inverter.writes.clear()
    control.set_mode(AUTO, EVENING)
    assert inverter.writes == []
    assert "godzinę" in state_of(db).error


@pytest.mark.parametrize("minutes, text", [(29, None), (47, "spieszy się o 47"), (-60, "spóźnia się o 60")])
def test_big_clock_error_is_reported_even_when_control_is_off(setup, db, minutes, text):
    control, inverter, _ = setup
    set_inverter_clock(inverter, LOCAL_EVENING + timedelta(minutes=minutes))
    control.tick(EVENING)
    assert inverter.writes == []
    assert control.status(db)["clock_minutes_ahead"] == minutes
    alerts = control.alerts(db, EVENING)
    assert alerts == [] if text is None else text in alerts[0]["message"]
