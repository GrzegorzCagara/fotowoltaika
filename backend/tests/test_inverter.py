from datetime import date, datetime

import pytest

import main
from collector import DeyeCollector
from energy_flow import inverter_input_and_loss_w, inverter_period_metrics
from models import DailyEnergyStats

NOON = datetime(2026, 12, 7, 12)


def sample(pv=0, battery=0, grid=0, inverter=0):
    return dict(pv1_power=pv, pv2_power=0, battery_power=battery, grid_power=grid,
                house_power=0, inverter_power=inverter, soc=50)


def record_hour(db, **power):
    DeyeCollector().update_daily_stats(db, NOON, sample(**power), "T1", 3600)
    return db.get(DailyEnergyStats, NOON.date())


def test_discharging_loss():
    assert inverter_input_and_loss_w(0, 741, 607) == (741, 134)


def test_charging_from_grid_loss():
    assert inverter_input_and_loss_w(0, -4000, -4170) == (4170, 170)


def test_pv_charging_and_export_loss():
    assert inverter_input_and_loss_w(6000, -2000, 3800) == (6000, 200)


def test_idle_inverter_loses_everything_it_draws():
    assert inverter_input_and_loss_w(0, 0, -80) == (80, 80)


def test_measured_day_balances_with_house_consumption(db):
    record_hour(db, battery=741, grid=10, inverter=607)
    stats = main.get_daily_stats("2026-12-07", db)
    assert stats["inverter_losses_kwh"] == pytest.approx(0.134, abs=0.01)
    assert stats["inverter_efficiency_pct"] == 81.9
    assert stats["inverter_measured_days"] == 1
    assert stats["house_consumption_kwh"] == pytest.approx(0.617)


@pytest.mark.parametrize("inverter", [0, 2000, 9000])
def test_implausible_register_falls_back_to_estimate(db, inverter):
    record_hour(db, battery=2000, inverter=inverter)
    stats = main.get_daily_stats("2026-12-07", db)
    assert stats["inverter_measured_days"] == 0
    assert stats["inverter_losses_kwh"] == pytest.approx(0.16)
    assert stats["house_consumption_kwh"] == pytest.approx(1.84)


def test_day_started_before_the_update_stays_estimated(db):
    db.add(DailyEnergyStats(date=date(2026, 12, 7)))
    db.commit()
    assert record_hour(db, battery=741, inverter=607).inverter_loss_kwh is None


def test_no_data_is_not_available():
    assert inverter_period_metrics([])["inverter_metrics_available"] is False


def test_mixed_period_and_report(db):
    db.add(DailyEnergyStats(date=date(2026, 12, 6), pv_kwh=10))
    record_hour(db, battery=741, grid=10, inverter=607)
    summary = main.get_summary_stats("2026-12-06", "2026-12-07", db)
    assert (summary["inverter_measured_days"], summary["inverter_days"]) == (1, 2)
    assert summary["inverter_losses_kwh"] == pytest.approx(0.43, abs=0.01)
    assert main.download_report_pdf("2026-12-06", "2026-12-07", db).body.startswith(b"%PDF")


def test_report_fits_one_page(db):
    db.add(DailyEnergyStats(date=date(2026, 12, 6), pv_kwh=60, battery_charge_kwh=20, battery_discharge_kwh=18))
    db.commit()
    pdf = main.download_report_pdf("2026-12-06", "2026-12-06", db).body
    assert pdf.count(b"/Type /Page\n") == 1
