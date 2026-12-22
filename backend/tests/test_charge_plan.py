from datetime import datetime, timedelta

import pytest

from charge_plan import CHARGE, HOLD, USE, HourForecast, PlannerSettings, build_plan, simulate_hour
from g12w_calculator import G12WCalculator

CALCULATOR = G12WCalculator()
SETTINGS = PlannerSettings()


def hours(start, load=1.0, pv=None, count=96):
    result = []
    for i in range(count):
        at = start + timedelta(hours=i)
        result.append(HourForecast(at, CALCULATOR.get_tariff_zone(at), load, (pv or {}).get(at.hour, 0.0)))
    return result


def plan(start, soc, **kwargs):
    return build_plan(hours(start, **kwargs), soc, SETTINGS, 5)


WORKDAY_NIGHT = datetime(2026, 12, 8, 22)
SUMMER_NIGHT = datetime(2026, 7, 7, 22)
SUNNY = {h: 5.0 for h in range(9, 17)}


def test_workday_has_four_slots_matching_the_tariff():
    slots = plan(WORKDAY_NIGHT, 20)
    assert [(s.start.hour, s.end.hour, s.zone) for s in slots[:4]] == [
        (22, 6, "T2"), (6, 13, "T1"), (13, 15, "T2"), (15, 22, "T1")]
    assert [s.mode for s in slots[:4]] == [CHARGE, USE, CHARGE, USE]


def test_charges_only_what_the_expensive_hours_need():
    night, morning, *_ = plan(WORKDAY_NIGHT, 20, load=0.5)
    assert night.target_soc == round(20 + 7 * 0.5 / 0.92 / 16 * 100)
    assert morning.expected_end_soc == 20


def test_night_covers_what_the_afternoon_window_cannot_recharge():
    small, big = (plan(WORKDAY_NIGHT, 20, load=load)[0].target_soc for load in (0.8, 1.2))
    assert big > small
    assert plan(WORKDAY_NIGHT, 20, load=3.0)[0].target_soc == 100


def test_sunny_day_needs_no_night_charging():
    night = plan(SUMMER_NIGHT, 60, load=0.4, pv=SUNNY)[0]
    assert night.mode != CHARGE


def test_makes_room_for_sun_that_would_not_fit():
    night = plan(SUMMER_NIGHT, 100, load=0.4, pv=SUNNY)[0]
    assert night.mode == USE
    assert night.target_soc < 100


def test_cheap_weekend_holds_the_battery_and_charges_only_before_monday():
    saturday = build_plan(hours(datetime(2026, 12, 12, 6)), 50, SETTINGS, 8)
    assert {s.zone for s in saturday} == {"T2"}
    assert [s.mode for s in saturday[:7]] == [HOLD] * 7
    assert saturday[7].mode == CHARGE


def test_public_holiday_is_treated_as_cheap():
    assert plan(datetime(2026, 12, 25, 6), 50)[0].mode == HOLD


@pytest.mark.parametrize("load", [0.0, 0.3, 2.0, 9.0])
@pytest.mark.parametrize("pv", [{}, SUNNY])
@pytest.mark.parametrize("soc", [5, 20, 60, 100])
@pytest.mark.parametrize("start_hour", range(0, 24, 5))
def test_targets_always_stay_within_limits(load, pv, soc, start_hour):
    for slot in plan(datetime(2026, 12, 10, start_hour), soc, load=load, pv=pv):
        assert SETTINGS.reserve_soc <= slot.target_soc <= SETTINGS.max_soc or slot.target_soc == soc
        assert 0 <= slot.expected_end_soc <= 100


def test_simulation_balances_energy():
    hour = HourForecast(WORKDAY_NIGHT, "T2", 1.0, 0.0)
    charged = simulate_hour(hour, 3.2, CHARGE, 100, SETTINGS)
    assert charged.battery_kwh == pytest.approx(3.2 + 4.864)
    assert charged.import_kwh == pytest.approx(1.0 + 4.864 / 0.96)
    used = simulate_hour(hour, 8.0, USE, 20, SETTINGS)
    assert used.import_kwh == 0
    assert used.battery_kwh == pytest.approx(8.0 - 1.0 / 0.92)


def test_summer_night_runs_on_the_battery_without_buying():
    night = plan(SUMMER_NIGHT, 80, load=0.4, pv=SUNNY)[0]
    assert (night.mode, night.end.hour) == (USE, 6)
    assert night.target_soc < night.expected_end_soc < 80


def test_sunny_weekend_runs_on_the_battery():
    saturday = plan(datetime(2026, 7, 11, 0), 70, load=0.4, pv=SUNNY)
    assert {s.zone for s in saturday} == {"T2"}
    assert CHARGE not in {s.mode for s in saturday}
    assert saturday[0].mode == USE


def test_winter_night_does_not_drain_the_battery_into_the_car():
    assert plan(WORKDAY_NIGHT, 100, load=3.0)[0].mode == HOLD


def test_strong_sun_charges_gently_and_exports_the_rest():
    noon = HourForecast(datetime(2026, 7, 7, 12), "T1", 0.5, 12.0)
    result = simulate_hour(noon, 4.0, USE, 20, SETTINGS)
    charged_kwh = result.battery_kwh - 4.0
    assert charged_kwh * 1000 / 51.2 == pytest.approx(95)
    assert result.export_kwh == pytest.approx(12.0 * 0.97 - 0.5 - charged_kwh / 0.96)
