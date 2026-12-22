"""Battery long-term health tracking (EFCC + stress-weighted SOH).

Industry EFCC approach: equivalent full cycles are counted from DC-side
discharge energy. Each discharge sample is weighted by k_stress = k_temp * k_crate
that penalizes work in harsh conditions (cold/hot cells, high C-rates). SOH is
derived from the stress-corrected cycle count on a linear LiFePO4 degradation
curve (nominal_cycles cycles down to eol_soh_pct capacity).

A hard-condition register is kept per day as well (minutes at cell temps
<12 °C / >40 °C, charging while <10 °C, |power| > 0.8C).
"""

from datetime import datetime, timezone
from zoneinfo import ZoneInfo

from models import DailyBatteryHealth, TelemetryRaw

WARSAW = ZoneInfo("Europe/Warsaw")


def _local_day(dt):
    """Calendar day in Warsaw; naive values are treated as UTC (DB timestamps)."""
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(WARSAW).date()


class BatteryHealthTracker:
    def __init__(self, capacity_kwh=16.0, nominal_cycles=6000, eol_soh_pct=80.0):
        self.capacity_kwh = capacity_kwh
        self.nominal_cycles = nominal_cycles
        self.eol_soh_pct = eol_soh_pct
        self.high_crate_kw = 0.8 * capacity_kwh
        self.charge_cold_c = 10.0
        self.low_temp_c = 12.0
        self.hot_temp_c = 40.0

    def stress_factor(self, temp_c, power_kw, is_charging):
        """k_stress for a single sample; penalizes cold/hot cells and high C-rate."""
        k_temp = 1.0
        if temp_c is None:
            pass
        elif is_charging and temp_c < self.charge_cold_c:
            k_temp = 2.0
        elif temp_c < 15.0:
            k_temp = 1.2
        elif temp_c > 45.0:
            k_temp = 1.5
        c_rate = abs(power_kw) / self.capacity_kwh if self.capacity_kwh else 0.0
        k_crate = 1.3 if c_rate > 0.8 else 1.0
        return k_temp * k_crate

    def degradation_per_cycle(self):
        return (100.0 - self.eol_soh_pct) / self.nominal_cycles

    def soh_for(self, weighted_discharge_kwh):
        weighted_cycles = weighted_discharge_kwh / self.capacity_kwh if self.capacity_kwh else 0.0
        return max(0.0, 100.0 - weighted_cycles * self.degradation_per_cycle())


def _stress_weighted_kwh(tracker, power_w, temp_c, seconds):
    """Wear-equivalent energy of a sample.

    Cycles are counted on discharge; charging adds only the stress excess, so
    cold charging costs wear without counting a cycle twice.
    """
    energy_kwh = abs(power_w) * seconds / 3600000.0
    k_stress = tracker.stress_factor(temp_c, power_w / 1000.0, is_charging=power_w < 0.0)
    return energy_kwh * k_stress if power_w > 0.0 else energy_kwh * (k_stress - 1.0)


def _get_or_create_day(session, day):
    h = session.query(DailyBatteryHealth).filter_by(date=day).first()
    if h is None:
        h = DailyBatteryHealth(
            date=day,
            discharge_kwh=0.0,
            weighted_discharge_kwh=0.0,
            minutes_temp_low=0.0,
            minutes_temp_high=0.0,
            minutes_charge_cold=0.0,
            minutes_high_crate=0.0,
            temp_min=25.0,
            temp_max=25.0,
            temp_samples=0,
            temp_sum=0.0,
        )
        session.add(h)
        return h
    if h.discharge_kwh is None: h.discharge_kwh = 0.0
    if h.weighted_discharge_kwh is None: h.weighted_discharge_kwh = 0.0
    if h.minutes_temp_low is None: h.minutes_temp_low = 0.0
    if h.minutes_temp_high is None: h.minutes_temp_high = 0.0
    if h.minutes_charge_cold is None: h.minutes_charge_cold = 0.0
    if h.minutes_high_crate is None: h.minutes_high_crate = 0.0
    if h.temp_min is None: h.temp_min = 25.0
    if h.temp_max is None: h.temp_max = 25.0
    if h.temp_samples is None: h.temp_samples = 0
    if h.temp_sum is None: h.temp_sum = 0.0
    return h


def track_sample(session, tracker, dt, power_w, temp_c, elapsed_seconds, commit=True):
    """Accumulate one collector sample into the daily health register."""
    h = _get_or_create_day(session, _local_day(dt))
    seconds = max(0.0, elapsed_seconds)
    minutes = seconds / 60.0
    kw = power_w / 1000.0

    h.weighted_discharge_kwh += _stress_weighted_kwh(tracker, power_w, temp_c, seconds)
    if power_w > 0.0:  # discharging (positive = discharge on DC terminals)
        h.discharge_kwh += (power_w * seconds) / 3600000.0
    elif power_w < 0.0 and temp_c is not None and temp_c < tracker.charge_cold_c:
        h.minutes_charge_cold += minutes

    if temp_c is not None:
        if temp_c < tracker.low_temp_c:
            h.minutes_temp_low += minutes
        if temp_c > tracker.hot_temp_c:
            h.minutes_temp_high += minutes
        if h.temp_samples == 0:
            h.temp_min = temp_c
            h.temp_max = temp_c
        else:
            h.temp_min = min(h.temp_min, temp_c)
            h.temp_max = max(h.temp_max, temp_c)
        h.temp_sum += temp_c
        h.temp_samples += 1

    if abs(kw) > tracker.high_crate_kw:
        h.minutes_high_crate += minutes

    if commit:
        session.commit()


class _DayAccum:
    __slots__ = ("discharge_kwh", "weighted_kwh", "min_low", "min_high",
                 "min_cold", "min_crate", "samples", "t_sum", "t_min", "t_max")

    def __init__(self, source=None):
        self.discharge_kwh = 0.0
        self.weighted_kwh = 0.0
        self.min_low = 0.0
        self.min_high = 0.0
        self.min_cold = 0.0
        self.min_crate = 0.0
        self.samples = 0
        self.t_sum = 0.0
        self.t_min = None
        self.t_max = None
        if source is not None:
            self.discharge_kwh = source.discharge_kwh
            self.weighted_kwh = source.weighted_discharge_kwh
            self.min_low = source.minutes_temp_low
            self.min_high = source.minutes_temp_high
            self.min_cold = source.minutes_charge_cold
            self.min_crate = source.minutes_high_crate
            self.samples = source.temp_samples
            self.t_sum = source.temp_sum
            self.t_min = source.temp_min
            self.t_max = source.temp_max


def backfill_battery_health(session, tracker, log=print):
    """One-time reconstruction of DailyBatteryHealth from telemetry_raw.

    Runs only when the table is empty (incremental samples continue filling it).
    Time intervals are taken from consecutive telemetry timestamps (utc-based,
    same bucketing as the live collector). Returns number of days written.
    """
    existing = session.query(DailyBatteryHealth).count()
    if existing:
        log("battery health: table already populated, skipping backfill")
        return 0

    rows = (
        session.query(TelemetryRaw.timestamp, TelemetryRaw.battery_power, TelemetryRaw.battery_temp)
        .order_by(TelemetryRaw.timestamp.asc())
        .all()
    )
    if not rows:
        return 0

    acc = {}
    start = rows[0].timestamp
    prev_ts = None
    prev_power = None
    prev_temp = None
    prev_day = None
    bucket = None

    count = 0
    for row in rows:
        ts, power, temp = row.timestamp, row.battery_power, row.battery_temp
        day = _local_day(ts)
        if bucket is None or day != prev_day:
            prev_day = day
            bucket = acc.setdefault(day, _DayAccum())
        if prev_ts is not None and power is not None and temp is not None:
            delta = (ts - prev_ts).total_seconds()
            if 0.0 < delta <= 600.0:
                seconds = delta
                minutes = seconds / 60.0
                kw = power / 1000.0
                b = bucket

                b.weighted_kwh += _stress_weighted_kwh(tracker, power, temp, seconds)
                if power > 0.0:
                    b.discharge_kwh += (power * seconds) / 3600000.0
                elif power < 0.0 and temp < tracker.charge_cold_c:
                    b.min_cold += minutes

                if temp < tracker.low_temp_c:
                    b.min_low += minutes
                if temp > tracker.hot_temp_c:
                    b.min_high += minutes
                if b.samples == 0:
                    b.t_min = temp
                    b.t_max = temp
                else:
                    b.t_min = min(b.t_min, temp)
                    b.t_max = max(b.t_max, temp)
                b.t_sum += temp
                b.samples += 1

                if abs(kw) > tracker.high_crate_kw:
                    b.min_crate += minutes
                count += 1
        prev_ts = ts

    for day, b in acc.items():
        h = _get_or_create_day(session, day)
        h.discharge_kwh = b.discharge_kwh
        h.weighted_discharge_kwh = b.weighted_kwh
        h.minutes_temp_low = b.min_low
        h.minutes_temp_high = b.min_high
        h.minutes_charge_cold = b.min_cold
        h.minutes_high_crate = b.min_crate
        h.temp_min = b.t_min if b.samples else h.temp_min
        h.temp_max = b.t_max if b.samples else h.temp_max
        h.temp_samples = b.samples
        h.temp_sum = b.t_sum
        session.add(h)

    session.commit()
    log(f"battery health: backfilled {len(acc)} days from {len(rows)} telemetry rows")
    return len(acc)