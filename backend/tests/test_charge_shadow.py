from datetime import datetime, timedelta

import pytest
from sqlalchemy.orm import sessionmaker

from charge_shadow import ChargePlanService, Rates
from g12w_calculator import G12WCalculator
from models import ShadowHour, TelemetryRaw

NOW = datetime(2026, 12, 10, 17, 5)  # 18:05 in Warsaw, T1


class FakeForecaster:
    def __init__(self, success=True):
        self.success = success

    def get_forecast(self):
        return {"success": self.success, "hourly_forecast": []}


def service(db, success=True):
    return ChargePlanService(sessionmaker(bind=db.get_bind()), FakeForecaster(success),
                             G12WCalculator(), Rates(1.29, 0.68))


def add_history(db, days=3, until=NOW, battery=0.0, soc=60.0):
    step = timedelta(seconds=50)
    at = until - timedelta(days=days)
    rows = []
    while at <= until:
        rows.append(dict(timestamp=at, house_power=1000, pv1_power=0, pv2_power=0,
                         battery_power=battery, grid_power=1000 - battery, soc=soc))
        at += step
    db.bulk_insert_mappings(TelemetryRaw, rows)
    db.commit()


def test_plan_is_a_dry_run_and_uses_the_real_soc(db):
    add_history(db)
    s = service(db)
    s.refresh(NOW)
    data = s.snapshot(db)
    assert data["available"] and data["dry_run"]
    assert data["soc"] == 60
    assert data["slots"][0]["start"] == "2026-12-10T18:00"
    assert data["slots"][1]["mode"] == "charge"


def test_finished_hour_shows_money_saved_when_battery_was_left_idle(db):
    add_history(db)
    s = service(db)
    s.refresh(NOW)
    hour = db.query(ShadowHour).one()
    assert hour.start == datetime(2026, 12, 10, 16)
    assert hour.real_net_kwh == pytest.approx(1.0)
    assert hour.planned_net_kwh == pytest.approx(0.0, abs=1e-6)
    used_from_battery = 1 / 0.92
    assert hour.saved_pln == pytest.approx(1.29 - used_from_battery * 0.68 / (0.96 * 0.97))


def test_hours_are_recorded_once_and_continue_from_the_planned_soc(db):
    add_history(db, until=NOW + timedelta(hours=2))
    s = service(db)
    for minutes in (0, 15, 60, 120):
        s.refresh(NOW + timedelta(minutes=minutes))
    rows = db.query(ShadowHour).order_by(ShadowHour.start).all()
    assert len(rows) == 3
    assert rows[0].planned_soc > rows[1].planned_soc > rows[2].planned_soc
    assert s.snapshot(db)["comparison"]["real_t1_kwh"] == pytest.approx(3.0)


def test_same_behaviour_as_the_plan_saves_nothing(db):
    add_history(db, battery=1000 / 0.92, soc=60)
    db.query(TelemetryRaw).update({TelemetryRaw.grid_power: 0})
    last_hour = datetime(2026, 12, 10, 16)
    for row in db.query(TelemetryRaw).filter(TelemetryRaw.timestamp >= last_hour):
        row.soc = 60 - (row.timestamp - last_hour).total_seconds() / 3600 / 0.92 / 16 * 100
    db.commit()
    s = service(db)
    s.refresh(NOW)
    assert db.query(ShadowHour).one().saved_pln == pytest.approx(0.0, abs=0.02)


def test_no_plan_without_forecast_history_or_fresh_data(db):
    s = service(db)
    s.refresh(NOW)
    assert not s.snapshot(db)["available"]
    add_history(db)
    s = service(db, success=False)
    s.refresh(NOW)
    assert not s.snapshot(db)["available"]
    s = service(db)
    s.refresh(NOW + timedelta(hours=1))
    assert not s.snapshot(db)["available"]


def test_gap_in_telemetry_restarts_from_the_real_soc(db):
    add_history(db, days=3, until=NOW)
    s = service(db)
    s.refresh(NOW)
    later = NOW + timedelta(hours=6)
    add_history(db, days=0.09, until=later, soc=33)
    s.refresh(later)
    newest = db.query(ShadowHour).order_by(ShadowHour.start.desc()).first()
    assert newest.start == datetime(2026, 12, 10, 22)
    assert 30 <= db.query(ShadowHour).order_by(ShadowHour.start).all()[1].planned_soc <= 33 + 100 * 5 / 16
