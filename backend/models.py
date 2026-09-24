from datetime import datetime
from sqlalchemy import Column, DateTime, Float, Integer, String, Date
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
    battery_temp = Column(Float, default=25.0)  # °C
    inverter_temp = Column(Float, default=30.0) # °C
    tariff_zone = Column(String(10), default="T2") # T1 or T2
    l1_voltage = Column(Float, nullable=True)   # V (grid phase L1)
    l2_voltage = Column(Float, nullable=True)   # V (grid phase L2)
    l3_voltage = Column(Float, nullable=True)   # V (grid phase L3)

class DailyEnergyStats(Base):
    __tablename__ = "daily_energy_stats"

    date = Column(Date, primary_key=True)
    pv_kwh = Column(Float, default=0.0)
    battery_charge_kwh = Column(Float, default=0.0)
    battery_discharge_kwh = Column(Float, default=0.0)
    grid_export_kwh = Column(Float, default=0.0)
    grid_import_t1_kwh = Column(Float, default=0.0)
    grid_import_t2_kwh = Column(Float, default=0.0)
    house_consumption_kwh = Column(Float, default=0.0)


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
