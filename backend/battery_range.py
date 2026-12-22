from datetime import datetime, timedelta
from sqlalchemy.orm import Session
from models import TelemetryRaw
from energy_flow import ETA_CH

# Inverter/BMS charge limit. Telemetry shows a sustained plateau around
# 6.1-6.2 kW (not just PV availability), so cap the PV charging estimate at
# the nominal ~6 kW charge limit instead of assuming unlimited power.
MAX_CHARGE_POWER_W = 6000.0

RATE_WINDOW_MIN = 10


def recent_battery_rate_w(records, latest):
    """Mean |battery power| of the newest samples flowing in the current direction."""
    window_start = latest.timestamp - timedelta(minutes=RATE_WINDOW_MIN)
    powers = []
    for r in sorted(records, key=lambda x: x.timestamp, reverse=True):
        if r.timestamp < window_start or r.battery_power * latest.battery_power <= 0:
            break
        powers.append(abs(r.battery_power))
    return sum(powers) / len(powers) if powers else abs(latest.battery_power)


class BatteryRangeCalculator:
    def __init__(self, battery_capacity_kwh: float = 16.0, reserve_soc: float = 20.0,
                 max_charge_power_w: float = MAX_CHARGE_POWER_W,
                 charge_efficiency: float = ETA_CH):
        self.battery_capacity_kwh = battery_capacity_kwh
        self.reserve_soc = reserve_soc
        self.max_charge_power_w = max_charge_power_w
        self.charge_efficiency = charge_efficiency

    def calculate_range(self, db: Session) -> dict:
        latest = db.query(TelemetryRaw).order_by(TelemetryRaw.timestamp.desc()).first()
        if not latest:
            return {
                "soc": 50.0,
                "battery_capacity_kwh": self.battery_capacity_kwh,
                "usable_capacity_kwh": self.battery_capacity_kwh * (1.0 - self.reserve_soc / 100.0),
                "current_soc_kwh": self.battery_capacity_kwh * 0.5,
                "usable_soc_kwh": self.battery_capacity_kwh * 0.30,
                "house_power_w": 500.0,
                "battery_power_w": 500.0,
                "net_power_w": 500.0,
                "status": "Discharging",
                "estimated_hours_left": 6.0,
                "estimated_range_formatted": f"6.0 godz. do rezerwy ({self.reserve_soc:g}%)",
                "average_load_1h_w": 500.0,
                "reserve_soc": self.reserve_soc,
                "solar_hours_to_full": 0.0,
                "solar_charging_rate_w": 0.0
            }

        soc = latest.soc
        house_power = latest.house_power
        battery_power = latest.battery_power  # + discharging, - charging
        total_pv = latest.pv1_power + latest.pv2_power

        # Calculate average house load and PV over last 1 hour
        one_hour_ago = datetime.utcnow() - timedelta(hours=1)
        recent_records = db.query(TelemetryRaw).filter(TelemetryRaw.timestamp >= one_hour_ago).all()
        if recent_records:
            avg_load = sum(r.house_power for r in recent_records) / len(recent_records)
            avg_pv = sum((r.pv1_power + r.pv2_power) for r in recent_records) / len(recent_records)
            avg_batt = sum(r.battery_power for r in recent_records) / len(recent_records)
        else:
            avg_load = house_power
            avg_pv = total_pv
            avg_batt = battery_power

        current_soc_kwh = (soc / 100.0) * self.battery_capacity_kwh
        reserve_kwh = (self.reserve_soc / 100.0) * self.battery_capacity_kwh
        usable_soc_kwh = max(0.0, current_soc_kwh - reserve_kwh)
        usable_total_kwh = self.battery_capacity_kwh * (1.0 - self.reserve_soc / 100.0)

        # Solar charging estimation: surplus PV is stored with the charger
        # efficiency and cannot exceed the inverter/BMS charge power limit.
        net_solar_power = max(0.0, avg_pv - avg_load)
        solar_charge_power_w = min(
            net_solar_power * self.charge_efficiency,
            self.max_charge_power_w,
        )
        missing_kwh = max(0.0, self.battery_capacity_kwh - current_soc_kwh)
        if solar_charge_power_w > 100.0 and missing_kwh > 0.0:
            solar_hours_to_full = round(missing_kwh / (solar_charge_power_w / 1000.0), 1)
        else:
            solar_hours_to_full = 0.0

        reserve_label = f"{self.reserve_soc:g}%"
        # Determine status and estimate time to the reserve (discharging) or 100% (charging)
        if battery_power > 50.0:  # Discharging
            status = "Discharging"
            load_rate = max(100.0, recent_battery_rate_w(recent_records, latest))
            hours_left = usable_soc_kwh / (load_rate / 1000.0)
            if hours_left > 48.0:
                range_str = f"> 48 godz. do rezerwy ({reserve_label})"
            elif hours_left < 1.0:
                mins = int(hours_left * 60)
                range_str = f"{max(1, mins)} min. do rezerwy ({reserve_label})"
            else:
                range_str = f"{round(hours_left, 1)} godz. do rezerwy ({reserve_label})"
        elif battery_power < -50.0:  # Charging
            status = "Charging"
            charge_rate = max(100.0, recent_battery_rate_w(recent_records, latest))
            hours_to_full = missing_kwh / (charge_rate / 1000.0)
            if hours_to_full > 48.0:
                range_str = "> 48 godz. do 100%"
            elif hours_to_full < 1.0:
                mins = int(hours_to_full * 60)
                range_str = f"{max(1, mins)} min. do pełna"
            else:
                range_str = f"{round(hours_to_full, 1)} godz. do pełna"
            hours_left = hours_to_full
        else:
            status = "Standby"
            hours_left = 0.0
            if solar_charge_power_w > 100.0 and missing_kwh > 0.0:
                range_str = f"Słońce naładuje w ~{solar_hours_to_full} godz."
            else:
                range_str = "Czuwanie (Brak przepływu)"

        return {
            "soc": soc,
            "battery_capacity_kwh": self.battery_capacity_kwh,
            "usable_capacity_kwh": round(usable_total_kwh, 2),
            "current_soc_kwh": round(current_soc_kwh, 2),
            "usable_soc_kwh": round(usable_soc_kwh, 2),
            "house_power_w": house_power,
            "battery_power_w": battery_power,
            "net_power_w": round(avg_batt, 1),
            "status": status,
            "estimated_hours_left": round(hours_left, 1),
            "estimated_range_formatted": range_str,
            "average_load_1h_w": round(avg_load, 1),
            "reserve_soc": self.reserve_soc,
            "solar_hours_to_full": solar_hours_to_full,
            "solar_charging_rate_w": round(solar_charge_power_w, 1)
        }
