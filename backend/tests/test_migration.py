from sqlalchemy import create_engine, text

import collector


def test_existing_database_gets_inverter_columns(monkeypatch):
    engine = create_engine("sqlite://")
    with engine.begin() as conn:
        conn.execute(text("CREATE TABLE telemetry_raw (id INTEGER PRIMARY KEY, timestamp DATETIME)"))
        conn.execute(text("CREATE TABLE daily_energy_stats (date DATE PRIMARY KEY, pv_kwh FLOAT)"))
        conn.execute(text("INSERT INTO daily_energy_stats VALUES ('2026-12-01', 5)"))
    monkeypatch.setattr(collector, "engine", engine)
    collector.DeyeCollector()
    with engine.connect() as conn:
        assert conn.execute(text("SELECT inverter_power FROM telemetry_raw")).all() == []
        row = conn.execute(text("SELECT inverter_input_kwh, inverter_loss_kwh FROM daily_energy_stats")).one()
    assert tuple(row) == (None, None)
