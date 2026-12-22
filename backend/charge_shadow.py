"""Dry run of the charging plan. Reads telemetry only and never writes to the inverter."""
import logging
import threading
from collections import defaultdict
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo

from sqlalchemy import func

from charge_plan import HourForecast, PlannerSettings, build_plan, simulate_hour
from energy_flow import ETA_CH, ETA_DIS
from models import HourlyPrice, ShadowHour, TelemetryRaw

logger = logging.getLogger("ChargePlan")

WARSAW = ZoneInfo("Europe/Warsaw")
HOUR = timedelta(hours=1)
PROFILE_DAYS = 14
# Backtest 10-12.2026: +40% over the average load cut T1 purchases most, while
# unused energy simply stays in the battery for the next expensive block.
LOAD_MARGIN = 1.4
HORIZON_HOURS = 96
SHOWN_SLOTS = 5
MIN_SAMPLES_PER_HOUR = 60
MAX_CATCH_UP_HOURS = 48
STALE_AFTER = timedelta(minutes=15)
REFRESH_INTERVAL_S = 15 * 60
STORAGE_EFFICIENCY = 0.97
FALLBACK_EXPORT_PRICE = 0.35


@dataclass(frozen=True)
class Rates:
    t1: float
    t2: float

    def of(self, zone):
        return self.t1 if zone == "T1" else self.t2


@dataclass(frozen=True)
class MeasuredHour:
    load_kwh: float
    pv_kwh: float
    charge_kwh: float
    discharge_kwh: float
    grid_net_kwh: float
    soc_start: float
    soc_end: float


def utc_hour(moment):
    return moment.replace(minute=0, second=0, microsecond=0)


def to_local(utc_naive):
    return utc_naive.replace(tzinfo=timezone.utc).astimezone(WARSAW)


def _soc_near(db, start, end, newest):
    order = TelemetryRaw.timestamp.desc() if newest else TelemetryRaw.timestamp.asc()
    return (db.query(TelemetryRaw.soc)
            .filter(TelemetryRaw.timestamp >= start, TelemetryRaw.timestamp < end)
            .order_by(order).limit(1).scalar())


def measured_hour(db, start):
    end = start + HOUR
    rows = (db.query(TelemetryRaw.house_power, TelemetryRaw.pv1_power, TelemetryRaw.pv2_power,
                     TelemetryRaw.battery_power, TelemetryRaw.grid_power)
            .filter(TelemetryRaw.timestamp >= start, TelemetryRaw.timestamp < end).all())
    if len(rows) < MIN_SAMPLES_PER_HOUR:
        return None

    def mean_kw(power):
        return sum(power(r) for r in rows) / len(rows) / 1000.0

    return MeasuredHour(
        load_kwh=mean_kw(lambda r: r.house_power or 0.0),
        pv_kwh=mean_kw(lambda r: (r.pv1_power or 0.0) + (r.pv2_power or 0.0)),
        charge_kwh=mean_kw(lambda r: max(-(r.battery_power or 0.0), 0.0)),
        discharge_kwh=mean_kw(lambda r: max(r.battery_power or 0.0, 0.0)),
        grid_net_kwh=mean_kw(lambda r: r.grid_power or 0.0),
        soc_start=_soc_near(db, start, end, newest=False),
        soc_end=_soc_near(db, start, end, newest=True),
    )


def is_day_off(day, calculator):
    return calculator.get_tariff_zone(datetime(day.year, day.month, day.day, 10)) == "T2"


def load_profile(db, now, calculator):
    """Average house load (kWh) keyed by (day off, local hour), last 14 days."""
    hour_key = func.strftime("%Y-%m-%d %H", TelemetryRaw.timestamp)
    rows = (db.query(hour_key, func.avg(TelemetryRaw.house_power))
            .filter(TelemetryRaw.timestamp >= now - timedelta(days=PROFILE_DAYS),
                    TelemetryRaw.timestamp < utc_hour(now))
            .group_by(hour_key).all())
    by_type, by_hour = defaultdict(list), defaultdict(list)
    for key, watts in rows:
        if watts is None:
            continue
        local = to_local(datetime.strptime(key, "%Y-%m-%d %H"))
        by_type[is_day_off(local.date(), calculator), local.hour].append(watts / 1000.0)
        by_hour[local.hour].append(watts / 1000.0)
    if len(by_hour) < 24:
        return None
    return {
        (day_off, hour): _mean(by_type.get((day_off, hour)) or by_hour[hour])
        for day_off in (False, True) for hour in range(24)
    }


def _mean(values):
    return sum(values) / len(values)


def pv_by_local_hour(forecast):
    return {h["time"][:13]: h["forecast_total_w"] / 1000.0 for h in forecast["hourly_forecast"]}


def forecast_hours(start, profile, pv, calculator):
    hours = []
    for offset in range(HORIZON_HOURS):
        local = to_local(start + offset * HOUR)
        load = profile[is_day_off(local.date(), calculator), local.hour] * LOAD_MARGIN
        hours.append(HourForecast(local, calculator.get_tariff_zone(local), load,
                                  pv.get(local.strftime("%Y-%m-%dT%H"), 0.0)))
    return hours


def _battery_ac_kwh(change):
    return change / (ETA_CH * STORAGE_EFFICIENCY) if change > 0 else change * ETA_DIS


def _grid_cost(net_kwh, rate, export_price):
    return max(net_kwh, 0.0) * rate - max(-net_kwh, 0.0) * export_price


class ChargePlanService:
    def __init__(self, session_factory, forecaster, calculator, rates, settings=PlannerSettings()):
        self.session_factory = session_factory
        self.forecaster = forecaster
        self.calculator = calculator
        self.rates = rates
        self.settings = settings
        self._pv = None
        self._plan = None
        self._lock = threading.Lock()

    def refresh(self, now=None):
        now = now or datetime.now(timezone.utc).replace(tzinfo=None)
        with self._lock:
            db = self.session_factory()
            try:
                self._refresh(db, now)
            finally:
                db.close()

    def _refresh(self, db, now):
        self._plan = None
        forecast = self.forecaster.get_forecast()
        if forecast.get("success"):
            self._pv = pv_by_local_hour(forecast)
        profile = load_profile(db, now, self.calculator)
        if self._pv is None or profile is None:
            return
        self._record_finished_hours(db, now, profile)
        latest = db.query(TelemetryRaw).order_by(TelemetryRaw.timestamp.desc()).first()
        if latest is None or now - latest.timestamp > STALE_AFTER:
            return
        hours = self._hours_from(utc_hour(now), profile)
        self._plan = {
            "created_at": to_local(now).isoformat(timespec="minutes"),
            "soc": latest.soc,
            "hours": hours,
            "slots": build_plan(hours, latest.soc, self.settings, SHOWN_SLOTS),
        }

    def current_plan(self):
        return self._plan

    def _hours_from(self, start, profile):
        return forecast_hours(start, profile, self._pv, self.calculator)

    def _record_finished_hours(self, db, now, profile):
        current = utc_hour(now)
        last = db.query(func.max(ShadowHour.start)).scalar()
        start = current - HOUR if last is None else max(last + HOUR, current - MAX_CATCH_UP_HOURS * HOUR)
        while start < current:
            measured = measured_hour(db, start)
            if measured is not None:
                db.add(self._shadow_hour(db, start, measured, profile))
                db.commit()
            start += HOUR

    def _shadow_hour(self, db, start, measured, profile):
        previous = db.get(ShadowHour, start - HOUR)
        soc = previous.planned_soc if previous else measured.soc_start
        hours = self._hours_from(start, profile)
        slot = build_plan(hours, soc, self.settings, 1)[0]
        actual = HourForecast(hours[0].start, hours[0].zone, measured.load_kwh, measured.pv_kwh)
        before = self.settings.kwh(soc)
        after = simulate_hour(actual, before, slot.mode, slot.target_soc, self.settings).battery_kwh

        real_battery_ac = measured.charge_kwh / ETA_CH - measured.discharge_kwh * ETA_DIS
        planned_net = measured.grid_net_kwh - real_battery_ac + _battery_ac_kwh(after - before)
        rate, export_price = self.rates.of(actual.zone), self._export_price(db, actual.start)
        extra_stored = (after - before) - self.settings.kwh(measured.soc_end - measured.soc_start)
        saved = (_grid_cost(measured.grid_net_kwh, rate, export_price)
                 - _grid_cost(planned_net, rate, export_price)
                 + extra_stored * self.rates.t2 / (ETA_CH * STORAGE_EFFICIENCY))
        return ShadowHour(
            start=start,
            zone=actual.zone,
            mode=slot.mode,
            target_soc=slot.target_soc,
            planned_soc=self.settings.soc(after),
            real_soc=measured.soc_end,
            real_net_kwh=measured.grid_net_kwh,
            planned_net_kwh=planned_net,
            saved_pln=saved,
        )

    def _export_price(self, db, local):
        price = (db.query(HourlyPrice.price_pln_per_kwh)
                 .filter(HourlyPrice.trade_date == local.date(), HourlyPrice.hour == local.hour,
                         HourlyPrice.source == "TGE RDN").limit(1).scalar())
        return FALLBACK_EXPORT_PRICE if price is None else max(0.0, price)

    def snapshot(self, db):
        plan = self._plan
        return {
            "available": plan is not None,
            "dry_run": True,
            "created_at": plan["created_at"] if plan else None,
            "soc": plan["soc"] if plan else None,
            "slots": [_slot_payload(s) for s in plan["slots"]] if plan else [],
            "comparison": self._comparison(db),
        }

    def _comparison(self, db):
        rows = db.query(ShadowHour).order_by(ShadowHour.start).all()
        expensive = [r for r in rows if r.zone == "T1"]
        return {
            "hours": len(rows),
            "since": to_local(rows[0].start).date().isoformat() if rows else None,
            "saved_pln": round(sum(r.saved_pln for r in rows), 2),
            "real_t1_kwh": round(sum(max(r.real_net_kwh, 0.0) for r in expensive), 1),
            "planned_t1_kwh": round(sum(max(r.planned_net_kwh, 0.0) for r in expensive), 1),
        }


def _slot_payload(slot):
    return {
        "start": slot.start.strftime("%Y-%m-%dT%H:%M"),
        "end": slot.end.strftime("%Y-%m-%dT%H:%M"),
        "zone": slot.zone,
        "mode": slot.mode,
        "target_soc": slot.target_soc,
        "expected_end_soc": slot.expected_end_soc,
        "load_kwh": slot.load_kwh,
        "pv_kwh": slot.pv_kwh,
    }
