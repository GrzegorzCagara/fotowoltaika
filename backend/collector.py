import asyncio
import logging
from datetime import datetime, date
from sqlalchemy import create_engine, text
from sqlalchemy.orm import sessionmaker
from pysolarmanv5 import PySolarmanV5
from models import Base, TelemetryRaw, DailyEnergyStats
from g12w_calculator import G12WCalculator
from battery_health import BatteryHealthTracker, track_sample

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("DeyeCollector")

import os
BASE_DIR = os.path.dirname(os.path.abspath(__file__))
DATABASE_URL = f"sqlite:///{os.path.join(BASE_DIR, 'energy.db').replace(os.sep, '/')}"
engine = create_engine(DATABASE_URL, connect_args={"check_same_thread": False})
SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)

INVERTER_IP = "192.168.1.166"
INVERTER_PORT = 8899
INVERTER_SERIAL = 1110731616
SLAVE_ID = 1
POLL_INTERVAL = 10  # seconds

def to_signed_16(val: int) -> int:
    if val > 32767:
        return val - 65536
    return val

class DeyeCollector:
    def __init__(self, health_tracker=None):
        Base.metadata.create_all(bind=engine)
        self.health_tracker = health_tracker or BatteryHealthTracker(battery_capacity_kwh=16.0)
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
                if "l3_voltage" not in columns:
                    conn.execute(text("ALTER TABLE telemetry_raw ADD COLUMN l3_voltage FLOAT"))
                    conn.commit()
            daily_cols = [row[1] for row in conn.execute(text("PRAGMA table_info(daily_energy_stats)")).fetchall()]
            if daily_cols:
                if "pv1_kwh" not in daily_cols:
                    conn.execute(text("ALTER TABLE daily_energy_stats ADD COLUMN pv1_kwh FLOAT DEFAULT 0.0"))
                    conn.commit()
                if "pv2_kwh" not in daily_cols:
                    conn.execute(text("ALTER TABLE daily_energy_stats ADD COLUMN pv2_kwh FLOAT DEFAULT 0.0"))
                    conn.commit()
        self.calculator = G12WCalculator()
        self.last_time = datetime.utcnow()

    def update_daily_stats(self, session, dt: datetime, power_data, zone: str, elapsed_seconds: float):
        today = dt.date()
        stats = session.query(DailyEnergyStats).filter_by(date=today).first()
        if not stats:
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
                house_consumption_kwh=0.0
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

        stats.house_consumption_kwh += (power_data["house_power"] * elapsed_seconds) / 3600000.0
        session.commit()

    async def run(self):
        logger.info("Starting Deye Collector Daemon...")
        while True:
            try:
                loop = asyncio.get_running_loop()
                data = await loop.run_in_executor(None, self._fetch_data_sync)
                if data:
                    now = datetime.utcnow()
                    elapsed = (now - self.last_time).total_seconds()
                    if elapsed <= 0 or elapsed > 60:
                        elapsed = POLL_INTERVAL
                    self.last_time = now

                    zone = self.calculator.get_tariff_zone(now)

                    session = SessionLocal()
                    try:
                        telemetry = TelemetryRaw(
                            timestamp=now,
                            pv1_power=data["pv1_power"],
                            pv2_power=data["pv2_power"],
                            battery_power=data["battery_power"],
                            grid_power=data["grid_power"],
                            house_power=data["house_power"],
                            soc=data["soc"],
                            battery_temp=data["battery_temp"],
                            inverter_temp=data["inverter_temp"],
                            tariff_zone=zone,
                            l1_voltage=data.get("l1_voltage"),
                            l2_voltage=data.get("l2_voltage"),
                            l3_voltage=data.get("l3_voltage")
                        )
                        session.add(telemetry)
                        session.commit()

                        self.update_daily_stats(session, now, data, zone, elapsed)
                        track_sample(session, self.health_tracker, now,
                                     data["battery_power"], data["battery_temp"], elapsed)
                    finally:
                        session.close()

                await asyncio.sleep(POLL_INTERVAL)
            except Exception as e:
                logger.warning(f"Connection or polling error (retrying in {POLL_INTERVAL}s): {e}")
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
            reg_540 = client.read_holding_registers(register_addr=540, quantity=1)
            reg_586_590 = client.read_holding_registers(register_addr=586, quantity=5)
            reg_625 = client.read_holding_registers(register_addr=625, quantity=1)
            reg_653 = client.read_holding_registers(register_addr=653, quantity=1)
            reg_672_673 = client.read_holding_registers(register_addr=672, quantity=2)

            inv_temp_raw = to_signed_16(reg_540[0])
            inverter_temp = float(inv_temp_raw) / 10.0 if abs(inv_temp_raw) > 100 else float(inv_temp_raw)
            if inverter_temp < -20 or inverter_temp > 120:
                inverter_temp = 32.5

            bat_temp_raw = to_signed_16(reg_586_590[0])
            battery_temp = float(bat_temp_raw) / 10.0 if abs(bat_temp_raw) > 100 else float(bat_temp_raw)
            if battery_temp < -20 or battery_temp > 100:
                battery_temp = 24.0

            soc = reg_586_590[2]
            battery_power = to_signed_16(reg_586_590[4])
            house_power = float(reg_653[0])
            pv1_power = float(reg_672_673[0])
            pv2_power = float(reg_672_673[1])

            # Grid power is read directly from the inverter (register 625,
            # signed: >0 = import, <0 = export). The previous formula
            # house_power - pv - battery_power attributed inverter conversion
            # losses/standby consumption to grid as a false "export".
            grid_power = float(to_signed_16(reg_625[0]))

            l1 = l2 = l3 = None
            try:
                # Grid phase voltages L1/L2/L3 = registers 598/599/600 (0.1 V)
                reg_v = client.read_holding_registers(register_addr=598, quantity=3)
                if reg_v and len(reg_v) >= 3:
                    vals = [to_signed_16(v) / 10.0 for v in reg_v[:3]]
                    l1 = vals[0] if 150.0 <= vals[0] <= 300.0 else None
                    l2 = vals[1] if 150.0 <= vals[1] <= 300.0 else None
                    l3 = vals[2] if 150.0 <= vals[2] <= 300.0 else None
            except Exception:
                pass

            return {
                "soc": float(soc),
                "battery_power": float(battery_power),
                "grid_power": float(grid_power),
                "house_power": float(house_power),
                "pv1_power": float(pv1_power),
                "pv2_power": float(pv2_power),
                "inverter_temp": inverter_temp,
                "battery_temp": battery_temp,
                "l1_voltage": l1,
                "l2_voltage": l2,
                "l3_voltage": l3
            }
        except Exception as e:
            logger.warning(f"Inverter offline or unreachable: {e}")
            return None
        finally:
            if client:
                try:
                    client.disconnect()
                except Exception:
                    pass

if __name__ == "__main__":
    collector = DeyeCollector()
    asyncio.run(collector.run())
