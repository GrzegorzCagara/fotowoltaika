import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

import auth
import main

AUTH = {"Authorization": "Bearer test-token"}
PATHS = ["/api/v1/control/probe", "/api/v1/control/clock", "/api/v1/control/mode/auto", "/api/v1/control/override/charge"]


@pytest.fixture
def client(monkeypatch):
    calls = []
    for name in ("probe", "correct_clock", "set_mode", "override"):
        monkeypatch.setattr(main.inverter_control, name, lambda *a, **k: calls.append(a))
    monkeypatch.setattr(main.inverter_control, "status", lambda db: {"mode": "off"})
    app = FastAPI()
    app.include_router(main.api)
    app.dependency_overrides[main.get_db] = lambda: type("Db", (), {"expire_all": lambda self: None})()
    return TestClient(app), calls


@pytest.mark.parametrize("path", PATHS)
def test_control_needs_its_own_token(client, monkeypatch, path):
    http, calls = client
    assert http.post(path, headers={**AUTH, "X-Control-Token": ""}).status_code == 403
    monkeypatch.setattr(auth, "CONTROL_TOKEN", "secret")
    assert http.post(path, headers=AUTH).status_code == 403
    assert http.post(path, headers={**AUTH, "X-Control-Token": "zły".encode()}).status_code == 403
    assert http.post(path, headers={"X-Control-Token": "secret"}).status_code == 401
    assert calls == []
    assert http.post(path, headers={**AUTH, "X-Control-Token": "secret"}).status_code == 200
    assert len(calls) == 1
