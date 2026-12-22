from datetime import datetime
from sqlalchemy import Boolean, Column, DateTime, Float, Integer, String, Date, Text
from sqlalchemy.orm import declarative_base

Base = declarative_base()

class TelemetryRaw(Base):
    __tablename__ = "telemetry_raw"

    id = Column(Integer, primary_key=True, autoincrement=True)
    timestamp = Column(DateTime, default=datetime.utcnow, index=True)
    pv1_power = Column(Float, default=0.0)      # W
    pv2_power = Column(Float, default=0.0)      # W
    battery_power = Column(Float, default=0.0)  # W (+ discharging, - charging)
    grid_power = Column(Float, default=0.0)     # W (+ importing, - exporting)
    house_power = Column(Float, default=0.0)    # W
    soc = Column(Float, default=0.0)            # %
    battery_temp = Column(Float, nullable=True)  # °C
    inverter_temp = Column(Float, nullable=True) # °C
    tariff_zone = Column(String(10), default="T2") # T1 or T2
    inverter_power = Column(Float, nullable=True)  # W (+ to AC side, - from AC side)
    l1_voltage = Column(Float, nullable=True)   # V (grid phase L1)
    l2_voltage = Column(Float, nullable=True)   # V (grid phase L2)
    l3_voltage = Column(Float, nullable=True)   # V (grid phase L3)

class DailyEnergyStats(Base):
    __tablename__ = "daily_energy_stats"

    date = Column(Date, primary_key=True)
    pv_kwh = Column(Float, default=0.0)
    pv1_kwh = Column(Float, default=0.0)   # PV string 1 (South) energy
    pv2_kwh = Column(Float, default=0.0)   # PV string 2 (West) energy
    battery_charge_kwh = Column(Float, default=0.0)
    battery_discharge_kwh = Column(Float, default=0.0)
    grid_export_kwh = Column(Float, default=0.0)
    grid_import_t1_kwh = Column(Float, default=0.0)
    grid_import_t2_kwh = Column(Float, default=0.0)
    grid_battery_charge_t1_kwh = Column(Float, default=0.0)
    grid_battery_charge_t2_kwh = Column(Float, default=0.0)
    battery_from_grid_kwh = Column(Float, default=0.0)
    grid_charge_pool_kwh = Column(Float, default=0.0)
    house_consumption_kwh = Column(Float, default=0.0)
    inverter_input_kwh = Column(Float, nullable=True)  # NULL = day not measured
    inverter_loss_kwh = Column(Float, nullable=True)   # NULL = day not measured


class HourlyPrice(Base):
    __tablename__ = "hourly_prices"

    id = Column(Integer, primary_key=True, autoincrement=True)
    trade_date = Column(Date, index=True)
    hour = Column(Integer)            # 0-23 local delivery hour
    price_pln_per_kwh = Column(Float)
    source = Column(String(20), default="TGE RDN")  # "TGE RDN" or "demo"


class HourlyExport(Base):
    __tablename__ = "hourly_exports"

    id = Column(Integer, primary_key=True, autoincrement=True)
    trade_date = Column(Date, index=True)
    hour = Column(Integer)
    export_kwh = Column(Float, default=0.0)


class ControlState(Base):
    """Single row (id 1) with the state of inverter control."""
    __tablename__ = "control_state"

    id = Column(Integer, primary_key=True)
    mode = Column(String(10), default="off")
    probed_at = Column(DateTime, nullable=True)
    original = Column(Text, nullable=True)      # settings found before the first write (JSON)
    written = Column(Text, nullable=True)       # settings we expect in the inverter (JSON)
    written_at = Column(DateTime, nullable=True)
    override_action = Column(String(10), nullable=True)
    override_until = Column(DateTime, nullable=True)
    grid_limit_until = Column(DateTime, nullable=True)
    external_changes = Column(Integer, default=0)
    external_change_at = Column(DateTime, nullable=True)
    error = Column(Text, nullable=True)
    error_since = Column(DateTime, nullable=True)


class ControlWrite(Base):
    __tablename__ = "control_writes"

    id = Column(Integer, primary_key=True, autoincrement=True)
    timestamp = Column(DateTime, index=True)
    settings = Column(Text)
    confirmed = Column(Boolean)


class ShadowHour(Base):
    """One finished hour of the charging plan dry run, next to what really happened."""
    __tablename__ = "shadow_hours"

    start = Column(DateTime, primary_key=True)  # naive UTC
    zone = Column(String(10))
    mode = Column(String(10))
    target_soc = Column(Float)
    planned_soc = Column(Float)       # % at the end of the hour
    real_soc = Column(Float)          # % at the end of the hour
    real_net_kwh = Column(Float)      # + import, - export
    planned_net_kwh = Column(Float)   # + import, - export
    saved_pln = Column(Float)


class DailyBatteryHealth(Base):
    __tablename__ = "daily_battery_health"

    date = Column(Date, primary_key=True)
    discharge_kwh = Column(Float, default=0.0)          # raw DC discharge energy
    weighted_discharge_kwh = Column(Float, default=0.0) # stress-corrected (k_temp * k_crate)
    minutes_temp_low = Column(Float, default=0.0)       # cell temp < 12 °C
    minutes_temp_high = Column(Float, default=0.0)      # cell temp > 40 °C
    minutes_charge_cold = Column(Float, default=0.0)    # charging while cell temp < 10 °C
    minutes_high_crate = Column(Float, default=0.0)     # |power| > 0.8C
    temp_min = Column(Float, default=25.0)              # °C
    temp_max = Column(Float, default=25.0)              # °C
    temp_samples = Column(Integer, default=0)
    temp_sum = Column(Float, default=0.0)               # for average temp


class BackfillState(Base):
    """Persistent one-time backfill markers (avoids full scans every startup)."""
    __tablename__ = "backfill_state"

    name = Column(String(64), primary_key=True)
    completed_at = Column(DateTime, default=datetime.utcnow)
