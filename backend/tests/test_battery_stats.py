from datetime import date, datetime, timedelta

import pytest

import main
from battery_stats import battery_stats
from models import DailyEnergyStats, TelemetryRaw

DAY = date(2026, 12, 7)


def add_samples(db, start_hour_utc, watts, soc, temp=18, count=60):
    start = datetime(2026, 12, 7, start_hour_utc)
    db.add_all(TelemetryRaw(timestamp=start + timedelta(minutes=i), battery_power=watts, soc=soc, battery_temp=temp)
               for i in range(count))


def add_day(db, day=DAY):
    db.add(DailyEnergyStats(date=day, pv_kwh=10, battery_charge_kwh=9, battery_discharge_kwh=8,
                            grid_battery_charge_t2_kwh=2, grid_import_t1_kwh=1.5))


def stats(db):
    db.commit()
    return battery_stats(db, DAY, DAY, main._local_day_bounds_utc, 16.0)


def test_shares_powers_and_cycles(db):
    add_day(db)
    add_samples(db, 1, -2000, 40)
    add_samples(db, 10, -6000, 97, temp=8)
    add_samples(db, 11, -8500, 97)
    add_samples(db, 18, 1500, 60)
    b = stats(db)
    assert b["cycles"] == 0.5
    assert b["charge_from_grid_kwh"] == pytest.approx(2 * 0.96)
    assert (b["max_charge_kw"], b["max_discharge_kw"]) == (8.5, 1.5)
    assert b["avg_charge_kw"] == pytest.approx(5.5)
    assert b["above_recommended_pct"] == pytest.approx(200 / 3)
    assert b["above_limit_pct"] == b["cold_charging_pct"] == pytest.approx(100 / 3)
    assert [round(p) for _, p in b["charge_bands"]] == [33, 0, 33, 33]
    assert [p for _, p in b["soc_bands"]] == [0, 25, 25, 0, 50]
    assert b["daily"][0]["full_pct"] == 50


def test_uses_the_local_day(db):
    add_day(db)
    add_samples(db, 22, -1000, 50)
    add_samples(db, 23, -9000, 99)
    assert stats(db)["max_charge_kw"] == 1.0


def test_days_without_samples_are_skipped(db):
    add_day(db)
    assert stats(db) is None
    assert main.download_report_pdf("2026-12-07", "2026-12-07", db).body.startswith(b"%PDF")


def test_missing_temperatures_do_not_break_the_report(db):
    add_day(db)
    add_samples(db, 1, 0, 40, temp=None)
    b = stats(db)
    assert b["temp_avg"] is None and b["avg_charge_kw"] == 0
    pdf = main.download_report_pdf("2026-12-07", "2026-12-07", db).body
    assert pdf.count(b"/Type /Page\n") == 2
