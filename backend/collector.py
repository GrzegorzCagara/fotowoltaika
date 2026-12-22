import asyncio
import logging
from datetime import datetime, date, timezone
from zoneinfo import ZoneInfo
from queue import Empty
from sqlalchemy import create_engine, event, text
from sqlalchemy.orm import sessionmaker
from pysolarmanv5 import (
    PySolarmanV5,
    V5FrameError,
    NoSocketAvailableError,
)
from umodbus.client.serial.redundancy_check import CRCError
from umodbus.exceptions import ModbusError
from models import Base, TelemetryRaw, DailyEnergyStats, BackfillState
from g12w_calculator import G12WCalculator
from battery_health import BatteryHealthTracker, track_sample
from energy_flow import ETA_CH, ETA_DIS, ETA_PV, calculate_energy_flow, inverter_input_and_loss_w

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("DeyeCollector")

import os
BASE_DIR = os.path.dirname(os.path.abspath(__file__))
DATABASE_URL = os.environ.get(
    "ENERGY_DB_URL",
    f"sqlite:///{os.path.join(BASE_DIR, 'energy.db').replace(os.sep, '/')}",
)
engine = create_engine(
    DATABASE_URL,
    connect_args={"check_same_thread": False, "timeout": 30},
)


@event.listens_for(engine, "connect")
def _configure_sqlite(dbapi_connection, connection_record):
    """Enable WAL and a busy timeout for concurrent writer threads."""
    cursor = dbapi_connection.cursor()
    try:
        cursor.execute("PRAGMA busy_timeout=30000")
        cursor.execute("PRAGMA journal_mode=WAL")
        cursor.execute("PRAGMA synchronous=NORMAL")
    finally:
        cursor.close()


SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)

INVERTER_IP = "192.168.1.166"
INVERTER_PORT = 8899
INVERTER_SERIAL = 1110731616
SLAVE_ID = 1
POLL_INTERVAL = 10  # seconds
# Gaps up to this length are integrated; longer outages count as one sample.
MAX_GAP_S = 600
AVERAGE_GAP_S = 60
POWER_KEYS = ("pv1_power", "pv2_power", "battery_power", "grid_power", "house_power", "inverter_power")

# Timestamps are stored as naive UTC, but tariff zones and daily buckets
# must follow Polish local time (including DST).
WARSAW = ZoneInfo("Europe/Warsaw")

def to_signed_16(val: int) -> int:
    if val > 32767:
        return val - 65536
    return val

def counted_seconds(elapsed: float) -> float:
    return elapsed if 0 < elapsed <= MAX_GAP_S else POLL_INTERVAL


def power_over_gap(previous, current, seconds):
    """Mean of both ends for a gap; the current sample for regular polling."""
    if previous is None or seconds <= AVERAGE_GAP_S:
        return current
    return {**current, **{k: (previous[k] + current[k]) / 2.0 for k in POWER_KEYS}}


class DeyeCollector:
    def __init__(self, health_tracker=None):
        Base.metadata.create_all(bind=engine)
        self.health_tracker = health_tracker or BatteryHealthTracker(capacity_kwh=16.0)
        with engine.connect() as conn:
            result = conn.execute(text("PRAGMA table_info(telemetry_raw)"))
            columns = [row[1] for row in result.fetchall()]
            if columns:
                if "battery_temp" not in columns:
                    conn.execute(text("ALTER TABLE telemetry_raw ADD COLUMN battery_temp FLOAT DEFAULT 25.0"))
                    conn.commit()
                if "inverter_temp" not in columns:
                    conn.execute(text("ALTER TABLE telemetry_raw ADD COLUMN inverter_temp FLOAT DEFAULT 30.0"))
                    conn.commit()
                if "tariff_zone" not in columns:
                    conn.execute(text("ALTER TABLE telemetry_raw ADD COLUMN tariff_zone VARCHAR(10) DEFAULT 'T2'"))
                    conn.commit()
                if "l1_voltage" not in columns:
                    conn.execute(text("ALTER TABLE telemetry_raw ADD COLUMN l1_voltage FLOAT"))
                    conn.commit()
                if "l2_voltage" not in columns:
                    conn.execute(text("ALTER TABLE telemetry_raw ADD COLUMN l2_voltage FLOAT"))
                    conn.commit()
                if "inverter_power" not in columns:
                    conn.execute(text("ALTER TABLE telemetry_raw ADD COLUMN inverter_power FLOAT"))
                    conn.commit()
                if "l3_voltage" not in columns:
                    conn.execute(text("ALTER TABLE telemetry_raw ADD COLUMN l3_voltage FLOAT"))
                    conn.commit()
            daily_cols = [row[1] for row in conn.execute(text("PRAGMA table_info(daily_energy_stats)")).fetchall()]
            if daily_cols:
                for col in (
                    "pv1_kwh",
                    "pv2_kwh",
                    "grid_battery_charge_t1_kwh",
                    "grid_battery_charge_t2_kwh",
                    "battery_from_grid_kwh",
                    "grid_charge_pool_kwh",
                ):
                    if col not in daily_cols:
                        conn.execute(text(f"ALTER TABLE daily_energy_stats ADD COLUMN {col} FLOAT DEFAULT 0.0"))
                        conn.commit()
                for col in ("inverter_input_kwh", "inverter_loss_kwh"):
                    if col not in daily_cols:
                        conn.execute(text(f"ALTER TABLE daily_energy_stats ADD COLUMN {col} FLOAT"))
                        conn.commit()
        self.calculator = G12WCalculator()
        self.last_time = datetime.utcnow()
        self.last_data = None

    def update_daily_stats(self, session, dt: datetime, power_data, zone: str, elapsed_seconds: float, commit: bool = True):
        today = dt.date()
        stats = session.query(DailyEnergyStats).filter_by(date=today).first()
        if not stats:
            previous = (
                session.query(DailyEnergyStats.grid_charge_pool_kwh)
                .filter(DailyEnergyStats.date < today)
                .order_by(DailyEnergyStats.date.desc())
                .first()
            )
            previous_pool = float(previous[0] or 0.0) if previous else 0.0
            stats = DailyEnergyStats(
                date=today,
                pv_kwh=0.0,
                pv1_kwh=0.0,
                pv2_kwh=0.0,
                battery_charge_kwh=0.0,
                battery_discharge_kwh=0.0,
                grid_export_kwh=0.0,
                grid_import_t1_kwh=0.0,
                grid_import_t2_kwh=0.0,
                grid_battery_charge_t1_kwh=0.0,
                grid_battery_charge_t2_kwh=0.0,
                battery_from_grid_kwh=0.0,
                grid_charge_pool_kwh=previous_pool,
                house_consumption_kwh=0.0,
                inverter_input_kwh=0.0,
                inverter_loss_kwh=0.0
            )
            session.add(stats)
        else:
            if stats.pv_kwh is None: stats.pv_kwh = 0.0
            if stats.pv1_kwh is None: stats.pv1_kwh = 0.0
            if stats.pv2_kwh is None: stats.pv2_kwh = 0.0
            if stats.battery_charge_kwh is None: stats.battery_charge_kwh = 0.0
            if stats.battery_discharge_kwh is None: stats.battery_discharge_kwh = 0.0
            if stats.grid_export_kwh is None: stats.grid_export_kwh = 0.0
            if stats.grid_import_t1_kwh is None: stats.grid_import_t1_kwh = 0.0
            if stats.grid_import_t2_kwh is None: stats.grid_import_t2_kwh = 0.0
            if stats.grid_battery_charge_t1_kwh is None: stats.grid_battery_charge_t1_kwh = 0.0
            if stats.grid_battery_charge_t2_kwh is None: stats.grid_battery_charge_t2_kwh = 0.0
            if stats.battery_from_grid_kwh is None: stats.battery_from_grid_kwh = 0.0
            if stats.grid_charge_pool_kwh is None: stats.grid_charge_pool_kwh = 0.0
            if stats.house_consumption_kwh is None: stats.house_consumption_kwh = 0.0

        total_pv_w = power_data["pv1_power"] + power_data["pv2_power"]
        stats.pv_kwh += (total_pv_w * elapsed_seconds) / 3600000.0
        stats.pv1_kwh += (power_data["pv1_power"] * elapsed_seconds) / 3600000.0
        stats.pv2_kwh += (power_data["pv2_power"] * elapsed_seconds) / 3600000.0

        bat_w = power_data["battery_power"]
        if bat_w < 0:
            stats.battery_charge_kwh += (abs(bat_w) * elapsed_seconds) / 3600000.0
        else:
            stats.battery_discharge_kwh += (bat_w * elapsed_seconds) / 3600000.0

        grid_w = power_data["grid_power"]
        if grid_w < 0:
            stats.grid_export_kwh += (abs(grid_w) * elapsed_seconds) / 3600000.0
        else:
            if zone == "T1":
                stats.grid_import_t1_kwh += (grid_w * elapsed_seconds) / 3600000.0
            else:
                stats.grid_import_t2_kwh += (grid_w * elapsed_seconds) / 3600000.0

        flow = calculate_energy_flow(
            power_data,
            power_data.get("soc"),
            elapsed_seconds,
            stats.grid_charge_pool_kwh,
        )
        if zone == "T1":
            stats.grid_battery_charge_t1_kwh += flow["grid_battery_charge_ac_kwh"]
        else:
            stats.grid_battery_charge_t2_kwh += flow["grid_battery_charge_ac_kwh"]
        stats.battery_from_grid_kwh += flow["battery_from_grid_ac_kwh"]
        stats.grid_charge_pool_kwh = flow["grid_charge_pool_kwh"]

        if stats.inverter_loss_kwh is not None:
            input_w, loss_w = inverter_input_and_loss_w(total_pv_w, bat_w, power_data["inverter_power"])
            stats.inverter_input_kwh += (input_w * elapsed_seconds) / 3600000.0
            stats.inverter_loss_kwh += (loss_w * elapsed_seconds) / 3600000.0

        # Register 653 is derived by the inverter as pv + battery + grid and
        # mixes DC/AC flows without conversion losses. Store the AC-side house
        # balance with the same conversion efficiencies as energy_flow.
        house_ac_w = max(0.0, (
            total_pv_w * ETA_PV
            + max(bat_w, 0.0) * ETA_DIS
            - max(-bat_w, 0.0) / ETA_CH
            + grid_w
        ))
        stats.house_consumption_kwh += (house_ac_w * elapsed_seconds) / 3600000.0
        if commit:
            session.commit()

    async def run(self):
        logger.info("Starting Deye Collector Daemon...")
        while True:
            try:
                loop = asyncio.get_running_loop()
                data = await loop.run_in_executor(None, self._fetch_data_sync)
            except Exception:
                logger.exception("Unexpected collector error while reading/decoding Modbus data")
                await asyncio.sleep(POLL_INTERVAL)
                continue

            if data:
                now = datetime.utcnow()
                local_now = now.replace(tzinfo=timezone.utc).astimezone(WARSAW)
                raw_elapsed = (now - self.last_time).total_seconds()
                elapsed = counted_seconds(raw_elapsed)
                energy_data = power_over_gap(self.last_data, data, elapsed)

                zone = self.calculator.get_tariff_zone(local_now)

                session = SessionLocal()
                try:
                    telemetry = TelemetryRaw(
                        timestamp=now,
                        pv1_power=data["pv1_power"],
                        pv2_power=data["pv2_power"],
                        battery_power=data["battery_power"],
                        grid_power=data["grid_power"],
                        house_power=data["house_power"],
                        inverter_power=data["inverter_power"],
                        soc=data["soc"],
                        battery_temp=data["battery_temp"],
                        inverter_temp=data["inverter_temp"],
                        tariff_zone=zone,
                        l1_voltage=data.get("l1_voltage"),
                        l2_voltage=data.get("l2_voltage"),
                        l3_voltage=data.get("l3_voltage")
                    )
                    session.add(telemetry)
                    self.update_daily_stats(session, local_now, energy_data, zone, elapsed, commit=False)
                    track_sample(session, self.health_tracker, local_now,
                                 energy_data["battery_power"], data["battery_temp"], elapsed,
                                 commit=False)
                    # One transaction/commit for telemetry + daily stats + health.
                    session.commit()
                    self.last_time = now
                    self.last_data = data
                except Exception:
                    session.rollback()
                    logger.exception("Database write failed; telemetry sample not stored")
                finally:
                    session.close()

            await asyncio.sleep(POLL_INTERVAL)

    def _fetch_data_sync(self):
        client = None
        try:
            client = PySolarmanV5(
                address=INVERTER_IP,
                serial=INVERTER_SERIAL,
                port=INVERTER_PORT,
                mb_slave_id=SLAVE_ID,
                verbose=False,
                socket_timeout=3
            )
            # Read all live telemetry in contiguous blocks (<=125 registers per
            # request) so the values come from one coherent snapshot and cannot
            # drift apart when the load changes between separate reads.
            # Block A: 540-659 covers inverter temp (540), battery block
            # (586-590), grid voltages (598-600), grid power (625) and house
            # load (653). Block B: 672-673 carries PV1/PV2 power.
            reg_a = client.read_holding_registers(register_addr=540, quantity=120)
            reg_b = client.read_holding_registers(register_addr=672, quantity=2)
        except (OSError, TimeoutError, Empty, NoSocketAvailableError,
                V5FrameError, CRCError, ModbusError) as e:
            logger.warning("Modbus/inverter communication error: %s", e, exc_info=True)
            return None
        finally:
            if client:
                try:
                    client.disconnect()
                except Exception:
                    logger.warning("Modbus disconnect failed", exc_info=True)

        if not reg_a or len(reg_a) < 120 or not reg_b or len(reg_b) < 2:
            logger.warning(
                "Incomplete Modbus block read (A=%s, B=%s)",
                len(reg_a) if reg_a else 0,
                len(reg_b) if reg_b else 0,
            )
            return None

        # Decode outside the transport error handler: bugs here propagate to
        # run() and are logged with a full traceback, never masked as offline.
        # Deye temperature registers use (raw - 1000) * 0.1 °C
        # (e.g. raw 1325 -> 32.5 °C); see PLAN-obliczenia.md §1.3.
        inv_temp_raw = to_signed_16(reg_a[540 - 540])
        inverter_temp = (inv_temp_raw - 1000) / 10.0
        if inverter_temp < -20 or inverter_temp > 120:
            logger.warning("Inverter temperature out of range: raw=%s -> %.1f", inv_temp_raw, inverter_temp)
            inverter_temp = None

        bat_temp_raw = to_signed_16(reg_a[586 - 540])
        battery_temp = (bat_temp_raw - 1000) / 10.0
        if battery_temp < -20 or battery_temp > 100:
            logger.warning("Battery temperature out of range: raw=%s -> %.1f", bat_temp_raw, battery_temp)
            battery_temp = None

        soc = reg_a[588 - 540]
        battery_power = to_signed_16(reg_a[590 - 540])
        house_power = float(reg_a[653 - 540])
        inverter_power = float(to_signed_16(reg_a[636 - 540]))
        pv1_power = float(reg_b[672 - 672])
        pv2_power = float(reg_b[673 - 672])

        # Grid power is read directly from the inverter (register 625,
        # signed: >0 = import, <0 = export). The previous formula
        # house_power - pv - battery_power attributed inverter conversion
        # losses/standby consumption to grid as a false "export".
        grid_power = float(to_signed_16(reg_a[625 - 540]))

        l1 = l2 = l3 = None
        reg_v = reg_a[598 - 540:601 - 540]
        vals = [to_signed_16(v) / 10.0 for v in reg_v]
        l1 = vals[0] if 150.0 <= vals[0] <= 300.0 else None
        l2 = vals[1] if 150.0 <= vals[1] <= 300.0 else None
        l3 = vals[2] if 150.0 <= vals[2] <= 300.0 else None

        return {
            "soc": float(soc),
            "battery_power": float(battery_power),
            "grid_power": float(grid_power),
            "house_power": float(house_power),
            "inverter_power": inverter_power,
            "pv1_power": float(pv1_power),
            "pv2_power": float(pv2_power),
            "inverter_temp": inverter_temp,
            "battery_temp": battery_temp,
            "l1_voltage": l1,
            "l2_voltage": l2,
            "l3_voltage": l3
        }

def backfill_grid_charge_stats(db):
    if db.query(BackfillState).filter_by(name="grid_charge_stats").first():
        return 0

    # Stream telemetry instead of loading the whole history into memory.
    rows = iter(
        db.query(
            TelemetryRaw.timestamp,
            TelemetryRaw.pv1_power,
            TelemetryRaw.pv2_power,
            TelemetryRaw.battery_power,
            TelemetryRaw.grid_power,
            TelemetryRaw.house_power,
            TelemetryRaw.soc,
            TelemetryRaw.tariff_zone,
        )
        .order_by(TelemetryRaw.timestamp.asc())
        .yield_per(1000)
    )
    first = next(rows, None)
    if first is None:
        db.add(BackfillState(name="grid_charge_stats"))
        db.commit()
        return 0

    calculator = G12WCalculator()
    first_ts = first[0]
    first_day = first_ts.replace(tzinfo=timezone.utc).astimezone(WARSAW).date()
    previous = (
        db.query(DailyEnergyStats.grid_charge_pool_kwh)
        .filter(DailyEnergyStats.date < first_day)
        .order_by(DailyEnergyStats.date.desc())
        .first()
    )
    pool = float(previous[0] or 0.0) if previous else 0.0
    days = {}
    prev = first
    count = 1

    for row in rows:
        count += 1
        elapsed = (row[0] - prev[0]).total_seconds()
        if elapsed <= 0 or elapsed > 60:
            elapsed = POLL_INTERVAL
        local = row[0].replace(tzinfo=timezone.utc).astimezone(WARSAW)
        day = local.date()
        zone = row[7] or calculator.get_tariff_zone(local)
        power_data = {
            "pv1_power": row[1] or 0.0,
            "pv2_power": row[2] or 0.0,
            "battery_power": row[3] or 0.0,
            "grid_power": row[4] or 0.0,
            "house_power": row[5] or 0.0,
        }
        flow = calculate_energy_flow(power_data, row[6], elapsed, pool)
        pool = flow["grid_charge_pool_kwh"]

        day_stats = days.setdefault(day, {
            "grid_battery_charge_t1_kwh": 0.0,
            "grid_battery_charge_t2_kwh": 0.0,
            "battery_from_grid_kwh": 0.0,
            "grid_charge_pool_kwh": 0.0,
        })
        if zone == "T1":
            day_stats["grid_battery_charge_t1_kwh"] += flow["grid_battery_charge_ac_kwh"]
        else:
            day_stats["grid_battery_charge_t2_kwh"] += flow["grid_battery_charge_ac_kwh"]
        day_stats["battery_from_grid_kwh"] += flow["battery_from_grid_ac_kwh"]
        day_stats["grid_charge_pool_kwh"] = pool
        prev = row

    if count < 2:
        db.add(BackfillState(name="grid_charge_stats"))
        db.commit()
        return 0

    targets = db.query(DailyEnergyStats).filter(DailyEnergyStats.date.in_(list(days))).all()
    for record in targets:
        values = days[record.date]
        record.grid_battery_charge_t1_kwh = values["grid_battery_charge_t1_kwh"]
        record.grid_battery_charge_t2_kwh = values["grid_battery_charge_t2_kwh"]
        record.battery_from_grid_kwh = values["battery_from_grid_kwh"]
        record.grid_charge_pool_kwh = values["grid_charge_pool_kwh"]
    db.add(BackfillState(name="grid_charge_stats"))
    db.commit()
    return len(targets)


if __name__ == "__main__":
    collector = DeyeCollector()
    asyncio.run(collector.run())
