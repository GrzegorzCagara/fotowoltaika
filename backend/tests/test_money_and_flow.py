from datetime import date, datetime, timedelta

import pytest

import energy_prices
import main
from g12w_calculator import G12WCalculator
from models import DailyEnergyStats, HourlyExport, HourlyPrice

DAY = date(2026, 6, 3)


def add_day(db, **values):
    db.add(DailyEnergyStats(date=DAY, **values))
    db.commit()


def test_g12w_more_expensive_than_g11_is_negative(db):
    add_day(db, grid_import_t1_kwh=20)
    assert main.get_daily_stats("2026-06-03", db)["today_savings_pln"] == -4.0


def test_savings_exclude_energy_still_in_battery(db):
    add_day(db, pv_kwh=30, battery_charge_kwh=10, grid_export_kwh=10)
    assert main.get_daily_stats("2026-06-03", db)["today_savings_pln"] == pytest.approx(9.46, abs=0.01)


def test_stored_grid_energy_is_not_a_loss(db):
    add_day(db, grid_battery_charge_t2_kwh=8.33, grid_import_t2_kwh=9)
    assert main.get_daily_stats("2026-06-03", db)["grid_battery_losses_kwh"] == pytest.approx(0.33, abs=0.01)


def test_summary_and_pdf_without_battery_data(db):
    add_day(db, pv_kwh=10)
    assert main._compute_summary(db, DAY, DAY)["battery_dc_efficiency_pct"] is None
    assert main.download_report_pdf("2026-06-03", "2026-06-03", db).body.startswith(b"%PDF")


def test_summary_and_pdf_with_battery_data(db):
    add_day(db, pv_kwh=60, battery_charge_kwh=20, battery_discharge_kwh=18)
    assert main._compute_summary(db, DAY, DAY)["battery_dc_efficiency_pct"] == 90.0
    assert main.download_report_pdf("2026-06-03", "2026-06-03", db).body.startswith(b"%PDF")


def test_export_value_uses_requested_range_and_ignores_negative_prices(db):
    for hour, price in ((11, 0.5), (12, -0.2)):
        db.add(HourlyPrice(trade_date=DAY, hour=hour, price_pln_per_kwh=price, source="TGE RDN"))
        db.add(HourlyExport(trade_date=DAY, hour=hour, export_kwh=5))
    db.commit()
    assert energy_prices.export_value_pln(db, DAY, DAY) == 2.5
    assert energy_prices.export_value_pln(db, DAY + timedelta(days=1), DAY + timedelta(days=9)) == 0.0


def test_demo_prices_are_removed_and_never_stored(db, monkeypatch):
    today = energy_prices._local_today()
    db.add(HourlyPrice(trade_date=today, hour=1, price_pln_per_kwh=0.1, source="demo"))
    db.commit()
    assert energy_prices._build_snapshot_data(db)["prices"] == []
    monkeypatch.setattr(energy_prices, "fetch_tge_day", lambda delivery: None)
    energy_prices.ensure_prices(db)
    assert db.query(HourlyPrice).count() == 0
    assert energy_prices._build_snapshot_data(db)["source"] == "brak"


def test_christmas_eve_is_cheap_zone():
    assert G12WCalculator().get_tariff_zone(datetime(2026, 12, 24, 10)) == "T2"
    assert G12WCalculator().get_tariff_zone(datetime(2026, 12, 23, 10)) == "T1"


def test_snapshot_tariff_zones_follow_holidays():
    assert set(energy_prices._tariff_zones(date(2026, 12, 24))) == {"T2"}
    assert energy_prices._tariff_zones(date(2026, 12, 23))[6] == "T1"
