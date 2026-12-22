from datetime import date, datetime, timedelta
from types import SimpleNamespace

import pytest

import battery_health
import main
from battery_range import BatteryRangeCalculator
from collector import DeyeCollector, counted_seconds, power_over_gap
from energy_flow import battery_period_metrics
from models import DailyBatteryHealth, TelemetryRaw

NOON = datetime(2026, 12, 3, 12)


def day(charge, discharge):
    return SimpleNamespace(battery_charge_kwh=charge, battery_discharge_kwh=discharge)


def test_lossless_battery_has_full_dc_efficiency():
    metrics = battery_period_metrics([day(100, 100)], 50, 50)
    assert metrics["battery_dc_efficiency_pct"] == 100.0
    assert metrics["battery_efficiency_pct"] == 88.3


def test_dc_efficiency_includes_energy_left_in_battery():
    metrics = battery_period_metrics([day(20, 10)], 20, 70)
    assert metrics["battery_dc_efficiency_pct"] == 90.0
    assert metrics["battery_losses_kwh"] == 2.0


def test_no_efficiency_for_small_throughput():
    metrics = battery_period_metrics([day(1.5, 1.4)], 40, 41)
    assert metrics["battery_dc_efficiency_pct"] is None
    assert metrics["battery_efficiency_pct"] is None


def test_short_range_uses_rolling_window_early_in_month():
    d = date(2026, 12, 3)
    assert main._efficiency_range(d, d) == (date(2026, 11, 4), d)


@pytest.mark.parametrize("elapsed, counted", [(12, 12), (600, 600), (601, 10), (0, 10), (-5, 10)])
def test_counted_seconds(elapsed, counted):
    assert counted_seconds(elapsed) == counted


def test_long_gap_uses_mean_power():
    before = dict(pv1_power=0, pv2_power=0, battery_power=1000, grid_power=0, house_power=900, inverter_power=930, soc=60)
    after = {**before, "battery_power": 3000, "soc": 58}
    assert power_over_gap(before, after, 300)["battery_power"] == 2000
    assert power_over_gap(before, after, 300)["soc"] == 58
    assert power_over_gap(before, after, 10) is after
    assert power_over_gap(None, after, 300) is after


def test_collector_starts_without_tracker():
    assert DeyeCollector().health_tracker.capacity_kwh == 16.0


def tracked(db, power_w, temp_c):
    battery_health.track_sample(db, main.health_tracker, NOON, power_w, temp_c, 3600)
    return db.query(DailyBatteryHealth).one()


def test_cold_charging_adds_wear_but_no_cycle(db):
    row = tracked(db, -6000, 2.0)
    assert row.discharge_kwh == 0.0
    assert row.weighted_discharge_kwh == pytest.approx(6.0)
    assert row.minutes_charge_cold == 60.0


def test_warm_charging_adds_no_wear(db):
    assert tracked(db, -6000, 25.0).weighted_discharge_kwh == 0.0


def test_missing_temperature_is_not_counted(db):
    row = tracked(db, 3000, None)
    assert row.weighted_discharge_kwh == pytest.approx(3.0)
    assert row.temp_samples == 0


def test_range_ignores_earlier_charging(db):
    now = datetime.utcnow()
    for i in range(360):
        db.add(TelemetryRaw(timestamp=now - timedelta(seconds=10 * i), soc=60,
                            battery_power=3000 if i < 180 else -2500, house_power=2800))
    db.commit()
    result = BatteryRangeCalculator(reserve_soc=15.0).calculate_range(db)
    assert result["estimated_hours_left"] == 2.4
    assert result["estimated_range_formatted"] == "2.4 godz. do rezerwy (15%)"


def test_diagnostics_and_health_report_the_same_soh(db):
    db.add(TelemetryRaw(timestamp=datetime.utcnow()))
    db.add(DailyBatteryHealth(date=date(2026, 12, 1), discharge_kwh=16000, weighted_discharge_kwh=19200))
    db.commit()
    diagnostics = main.get_system_diagnostics(db)
    health = main.get_battery_health(db)
    assert diagnostics["estimated_soh"] == health["estimated_soh_percent"] == 96.0
    assert diagnostics["estimated_cycles"] == 1000.0
