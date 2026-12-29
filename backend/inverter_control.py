"""Writes the charging plan to the inverter. Off until it is switched on explicitly."""
import json
import logging
import threading
from dataclasses import asdict, replace
from datetime import datetime, timedelta, timezone

from charge_plan import CHARGE, HOLD
from charge_shadow import to_local
from inverter_clock import InverterClock
from inverter_settings import (
    EVERY_DAY, FIRST_REGISTER, GRID_CHARGE_A, GRID_CHARGE_ENABLED, GRID_LIMIT_W, LAST_REGISTER, SCHEDULE_DAYS,
    InverterSettings, in_inverter_time, needs_write, parse_settings, self_use_settings, settings_for, with_override,
)
from models import ControlState, ControlWrite, TelemetryRaw

logger = logging.getLogger("InverterControl")

OFF, AUTO, CONFLICT = "off", "auto", "conflict"
MAX_EXTERNAL_CHANGES = 3
EXTERNAL_CHANGE_MEMORY = timedelta(days=1)
MIN_GRID_A = 10
ERROR_ALERT_AFTER = timedelta(minutes=30)
CLOCK_ALERT_MIN = 30


class ControlError(RuntimeError):
    pass


def utc_now():
    return datetime.now(timezone.utc).replace(tzinfo=None)


def _dump(settings):
    return json.dumps(asdict(settings))


def _load(text):
    if not text:
        return None
    raw = json.loads(text)
    return InverterSettings(**{k: tuple(v) if isinstance(v, list) else v for k, v in raw.items()})


class InverterControl:
    def __init__(self, session_factory, plan_service, link, clock=None):
        self.session_factory = session_factory
        self.plan_service = plan_service
        self.link = link
        self.clock = clock or InverterClock(link)
        self.clock_minutes_ahead = None
        self._lock = threading.Lock()

    def probe(self, now=None):
        """Lower one harmless value by 5 A, confirm it and put it back."""
        with self._session() as (db, state):
            before = self._read_checked()
            lowered = before.grid_charge_a - 5
            if lowered < MIN_GRID_A:
                raise ControlError("Prąd ładowania z sieci jest za niski na próbę")
            try:
                self.link.write(GRID_CHARGE_A, (lowered,))
                changed = self._read_checked().grid_charge_a
            finally:
                self.link.write(GRID_CHARGE_A, (before.grid_charge_a,))
            restored = self._read_checked().grid_charge_a
            if changed != lowered or restored != before.grid_charge_a:
                raise ControlError(f"Próba nieudana: {before.grid_charge_a} → {changed} → {restored} A")
            state.probed_at = now or utc_now()
            state.original = state.original or _dump(before)

    def set_mode(self, mode, now=None):
        now = now or utc_now()
        with self._session() as (db, state):
            if mode == AUTO:
                if state.probed_at is None:
                    raise ControlError("Najpierw wykonaj próbę zapisu")
                state.original = state.original or _dump(self._read_checked())
                state.mode, state.external_changes, state.written = AUTO, 0, None
                self._try_to_follow_plan(db, state, now)
            elif mode == OFF:
                if state.mode != OFF:
                    self._write(db, state, self_use_settings(to_local(now)), now)
                state.mode, state.override_action = OFF, None
                state.error, state.error_since = None, None
            else:
                raise ControlError(f"Nieznany tryb: {mode}")

    def override(self, action, now=None):
        """Charge or hold until the current tariff slot ends; None returns to the plan."""
        now = now or utc_now()
        if action not in (CHARGE, HOLD, None):
            raise ControlError(f"Nieznane polecenie: {action}")
        with self._session() as (db, state):
            if state.mode != AUTO:
                raise ControlError("Sterowanie jest wyłączone")
            plan = self._plan()
            state.override_action = action
            state.override_until = plan["slots"][0].end.astimezone(timezone.utc).replace(tzinfo=None) if action else None
            self._try_to_follow_plan(db, state, now, force=True)

    def tick(self, now=None):
        now = now or utc_now()
        with self._session() as (db, state):
            if state.mode == AUTO:
                self._try_to_follow_plan(db, state, now)
            else:
                self._watch_clock()

    def _watch_clock(self):
        try:
            self.clock_minutes_ahead = self.clock.minutes_ahead()
        except Exception:
            logger.warning("Inverter clock unavailable", exc_info=True)

    def protect_connection(self, now=None):
        """Slow down grid charging at once when the house and battery together draw too much."""
        now = now or utc_now()
        with self._session() as (db, state):
            settings = _load(state.written)
            if state.mode != AUTO or settings is None:
                return
            sample = db.query(TelemetryRaw).order_by(TelemetryRaw.timestamp.desc()).first()
            fresh = sample is not None and now - sample.timestamp < timedelta(minutes=1)
            if not fresh or sample.grid_power <= GRID_LIMIT_W or sample.battery_power > -300:
                return
            excess_a = (sample.grid_power - GRID_LIMIT_W) / 51.2
            reduced = max(MIN_GRID_A, int(settings.grid_charge_a - excess_a - 5))
            if reduced < settings.grid_charge_a:
                self._write(db, state, replace(settings, grid_charge_a=reduced), now)
                state.grid_limit_until = now + timedelta(hours=1)

    def needs_retry(self):
        with self._session() as (_, state):
            return state.mode == AUTO and state.error is not None

    def status(self, db):
        state = db.get(ControlState, 1) or ControlState(mode=OFF, external_changes=0)
        return {
            "mode": state.mode,
            "probed": state.probed_at is not None,
            "override": state.override_action,
            "last_write_at": to_local(state.written_at).isoformat(timespec="minutes") if state.written_at else None,
            "error": state.error,
            "clock_minutes_ahead": self.clock_minutes_ahead,
        }

    def alerts(self, db, now=None):
        return self._clock_alerts() + self._control_alerts(db, now or utc_now())

    def _clock_alerts(self):
        minutes = self.clock_minutes_ahead
        if minutes is None or abs(minutes) <= CLOCK_ALERT_MIN:
            return []
        direction = "spieszy się" if minutes > 0 else "spóźnia się"
        return [_alert("Zegar falownika", f"Zegar {direction} o {abs(minutes)} min. Ustaw godzinę na ekranie falownika.")]

    def _control_alerts(self, db, now):
        state = db.get(ControlState, 1)
        if state is None:
            return []
        if state.mode == CONFLICT:
            return [_alert("Sterowanie zatrzymane", "Coś innego zmienia ustawienia falownika, np. Deye Cloud.")]
        if state.mode == AUTO and state.error_since and now - state.error_since >= ERROR_ALERT_AFTER:
            return [_alert("Sterowanie nie działa", f"Falownik pracuje według ostatniego planu. {state.error}")]
        return []

    def _session(self):
        return _StateSession(self.session_factory, self._lock)

    def _plan(self):
        plan = self.plan_service.current_plan()
        if plan is None:
            raise ControlError("Brak aktualnego planu")
        return plan

    def _read_checked(self):
        registers = self.link.read(FIRST_REGISTER, LAST_REGISTER - FIRST_REGISTER + 1)
        if len(registers) != LAST_REGISTER - FIRST_REGISTER + 1:
            raise ControlError("Niepełny odczyt ustawień")
        if registers[SCHEDULE_DAYS - FIRST_REGISTER] != EVERY_DAY or registers[GRID_CHARGE_ENABLED - FIRST_REGISTER] != 1:
            raise ControlError("Harmonogram lub ładowanie z sieci jest wyłączone w falowniku")
        return parse_settings(registers)

    def _try_to_follow_plan(self, db, state, now, force=False):
        try:
            self._follow_plan(db, state, now, force)
            state.error, state.error_since = None, None
        except Exception as error:
            logger.warning("Inverter control failed", exc_info=True)
            state.error = str(error) or type(error).__name__
            state.error_since = state.error_since or now

    def _follow_plan(self, db, state, now, force=False):
        current, written = self._read_checked(), _load(state.written)
        if written is not None and current != written:
            if state.external_change_at is None or now - state.external_change_at > EXTERNAL_CHANGE_MEMORY:
                state.external_changes = 0
            state.external_changes += 1
            state.external_change_at = now
            logger.warning("Inverter settings changed outside: %s", current)
            if state.external_changes >= MAX_EXTERNAL_CHANGES:
                state.mode = CONFLICT
                return
        if state.override_until and now >= state.override_until:
            state.override_action, state.override_until = None, None
        self.clock_minutes_ahead = self.clock.minutes_ahead()
        plan = self._plan()
        slots = with_override(plan["slots"], state.override_action, plan["soc"])
        wanted = settings_for(slots, plan["hours"], to_local(now), plan["soc"], self.plan_service.settings)
        wanted = in_inverter_time(wanted, self.clock_minutes_ahead, current)
        if state.grid_limit_until and now < state.grid_limit_until and written is not None:
            wanted = replace(wanted, grid_charge_a=min(wanted.grid_charge_a, written.grid_charge_a))
        inverter_clock = to_local(now) + timedelta(minutes=self.clock_minutes_ahead)
        if force or needs_write(current, wanted, inverter_clock):
            self._write(db, state, wanted, now)
        else:
            state.written = _dump(current)

    def _write(self, db, state, settings, now):
        blocks = settings.blocks()
        state.written = None  # a partial write must not look like someone else's change
        for start, values in blocks:
            self.link.write(start, values)
        confirmed = self._read_checked()
        ok = confirmed == settings
        db.add(ControlWrite(timestamp=now, settings=_dump(settings), confirmed=ok))
        if not ok:
            raise ControlError("Falownik nie przyjął wszystkich ustawień")
        state.written, state.written_at = _dump(settings), now


def _alert(title, message):
    return {"title": title, "message": message, "type": "error"}


class _StateSession:
    def __init__(self, session_factory, lock):
        self._session_factory, self._lock = session_factory, lock

    def __enter__(self):
        self._lock.acquire()
        self._db = self._session_factory()
        state = self._db.get(ControlState, 1)
        if state is None:
            state = ControlState(id=1, mode=OFF, external_changes=0)
            self._db.add(state)
        return self._db, state

    def __exit__(self, kind, error, trace):
        try:
            if kind is None:
                self._db.commit()
            else:
                self._db.rollback()
        finally:
            self._db.close()
            self._lock.release()
