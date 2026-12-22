import os
import subprocess
import sys
from datetime import datetime, timedelta
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

import forecast
import main
from models import TelemetryRaw


def add_samples(db, age=timedelta(0), **values):
    end = datetime.utcnow() - age
    for i in range(10):
        db.add(TelemetryRaw(timestamp=end - timedelta(seconds=10 * i), tariff_zone="T2", **values))
    db.commit()


def alert_titles(db):
    return [a["title"] for a in main.get_system_alerts(db)["alerts"]]


def test_no_outage_alert_when_battery_covers_the_house(db):
    add_samples(db, grid_power=7, battery_power=741, house_power=617,
                l1_voltage=236, l2_voltage=237, l3_voltage=235)
    assert alert_titles(db) == []


def test_outage_alert_when_all_phases_are_gone(db):
    add_samples(db, grid_power=0, battery_power=741, house_power=617)
    assert alert_titles(db) == ["Zanik sieci (Off-grid)"]


def test_stale_data_is_flagged_and_hides_old_alerts(db):
    add_samples(db, age=timedelta(hours=9), pv1_power=5000, soc=99)
    live = main.get_live_data(db)
    assert live["stale"] is True
    assert live["timestamp"].endswith("Z")
    assert alert_titles(db) == ["Brak świeżych danych"]


def test_fresh_data_is_not_stale(db):
    add_samples(db)
    assert main.get_live_data(db)["stale"] is False


class FakeResponse:
    def __init__(self, values):
        self.values = values

    def raise_for_status(self):
        pass

    def json(self):
        times = [f"2026-06-21T{h:02d}:00" for h in range(len(self.values))]
        return {"hourly": {"time": times, "global_tilted_irradiance": self.values}}


def test_forecast_uses_each_roof_side_and_the_producing_hour(monkeypatch):
    def fake_get(url, timeout):
        return FakeResponse([0, 100, 200, None] if "azimuth=90" in url else [0, 1000, 0, 0])

    monkeypatch.setattr(forecast.requests, "get", fake_get)
    hours = forecast.PVForecaster().get_forecast()["hourly_forecast"]
    assert [h["forecast_pv1_south_w"] for h in hours] == [7225.0, 0.0, 0.0, 0.0]
    assert [h["forecast_pv2_west_w"] for h in hours] == [280.0, 560.0, 0.0, 0.0]


@pytest.mark.parametrize("path, status", [("/docs", 404), ("/openapi.json", 404), ("/api/v1/live", 401)])
def test_nothing_is_public(path, status):
    assert TestClient(main.app).get(path).status_code == status


def test_backend_refuses_to_start_without_token(tmp_path):
    source = Path(main.__file__).with_name("auth.py").read_text(encoding="utf-8")
    (tmp_path / "auth.py").write_text(source, encoding="utf-8")
    env = {k: v for k, v in os.environ.items() if k != "API_TOKEN"}
    result = subprocess.run([sys.executable, "-c", "import auth"], cwd=tmp_path, env=env,
                            capture_output=True, text=True)
    assert "API_TOKEN is not set" in result.stderr


def test_unknown_temperature_is_stored_as_unknown(db):
    add_samples(db, battery_temp=None, inverter_temp=None)
    live = main.get_live_data(db)
    assert live["battery_temp"] is None
    assert live["inverter_temp"] is None
    assert main.get_system_diagnostics(db)["battery_temp"] is None
