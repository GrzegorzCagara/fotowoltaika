from battery_health import BatteryHealthTracker


class SystemDiagnostics:
    def __init__(self, battery_capacity_kwh=16.0, health_tracker=None):
        self.health_tracker = health_tracker or BatteryHealthTracker(
            capacity_kwh=battery_capacity_kwh
        )
        self.battery_capacity_kwh = self.health_tracker.capacity_kwh

    def analyze_telemetry(self, telemetry_data, cumulative_discharge_kwh=0.0, weighted_discharge_kwh=None):
        warnings = []
        
        pv1 = telemetry_data.get("pv1_power", 0.0)
        pv2 = telemetry_data.get("pv2_power", 0.0)
        inv_temp = telemetry_data.get("inverter_temp", 25.0)
        bat_temp = telemetry_data.get("battery_temp", 25.0)

        # 1. PV String Asymmetry Check (Sunny day condition: PV1 > 1000W)
        if pv1 > 1000.0 and pv2 < (pv1 * 0.2):
            warnings.append("⚠️ Wykryto asymetrię stringów: PV2 (Zachód) ma o ponad 80% niższą moc niż PV1 (Południe). Sprawdź zacienienie, zabrudzenie lub uszkodzenie modułów PV2.")
        elif pv2 > 1000.0 and pv1 < (pv2 * 0.2):
            warnings.append("⚠️ Wykryto asymetrię stringów: PV1 (Południe) ma o ponad 80% niższą moc niż PV2 (Zachód). Sprawdź zacienienie, zabrudzenie lub uszkodzenie modułów PV1.")

        # 2. Temperature Monitoring
        if inv_temp is not None and inv_temp > 65.0:
            warnings.append(f"🔥 Wysoka temperatura falownika: {inv_temp}°C! Sprawdź wentylację.")
        if bat_temp is not None and bat_temp > 45.0:
            warnings.append(f"🌡️ Wysoka temperatura akumulatora: {bat_temp}°C! Wymagane chłodzenie.")

        # 3. Battery Cycles & SOH estimation - same model as /battery/health
        # (SOH follows stress-weighted energy, cycles follow raw energy).
        cycles = cumulative_discharge_kwh / self.battery_capacity_kwh if self.battery_capacity_kwh > 0 else 0.0
        if weighted_discharge_kwh is None:
            weighted_discharge_kwh = cumulative_discharge_kwh
        soh = self.health_tracker.soh_for(weighted_discharge_kwh)

        return {
            "warnings": warnings,
            "estimated_cycles": round(cycles, 1),
            "estimated_soh": round(soh, 2),
            "inverter_temp": inv_temp,
            "battery_temp": bat_temp
        }
