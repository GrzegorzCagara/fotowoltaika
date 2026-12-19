from datetime import datetime, timedelta
from zoneinfo import ZoneInfo
from forecast import PVForecaster

WARSAW = ZoneInfo("Europe/Warsaw")


class NightChargingAdvisor:
    def __init__(self, lat=51.2465, lon=22.5684, forecaster=None):  # Default Lublin coordinates
        self.lat = lat
        self.lon = lon
        self.forecaster = forecaster or PVForecaster(lat, lon)

    def get_tomorrow_pv_kwh(self):
        """Estimated PV yield (kWh) for tomorrow, or None when unavailable."""
        try:
            tomorrow = (datetime.now(WARSAW) + timedelta(days=1)).strftime("%Y-%m-%d")
            fc = self.forecaster.get_forecast()
            if not fc.get("success"):
                return None
            hours = [h for h in fc["hourly_forecast"] if h["time"].startswith(tomorrow)]
            if not hours:
                return None
            return round(sum(h["forecast_total_w"] for h in hours) / 1000.0, 1)
        except Exception as e:
            print(f"PV forecast error: {e}")
            return None

    def get_advice(self, current_soc: float) -> dict:
        pv_tomorrow = self.get_tomorrow_pv_kwh()

        if pv_tomorrow is None:
            # Fallback: UV index as a crude sunny/cloudy proxy.
            tomorrow = (datetime.now(WARSAW) + timedelta(days=1)).strftime("%Y-%m-%d")
            url = (f"https://api.open-meteo.com/v1/forecast?latitude={self.lat}"
                   f"&longitude={self.lon}&daily=uv_index_max&forecast_days=2&timezone=auto")
            try:
                import requests
                resp = requests.get(url, timeout=5).json()
                daily = resp.get("daily") or {}
                days = daily.get("time") or []
                uv_values = daily.get("uv_index_max") or []
                uv = None
                if tomorrow in days:
                    idx = days.index(tomorrow)
                    if idx < len(uv_values):
                        uv = uv_values[idx]
                uv = 5.0 if uv is None else float(uv)
            except Exception:
                uv = 5.0
            next_production = None
            high_production = uv > 3.5
            low_production = uv <= 2.5
        else:
            next_production = pv_tomorrow
            high_production = pv_tomorrow >= 18.0   # kWh: clearly sunny day
            low_production = pv_tomorrow < 10.0     # kWh: very cloudy day

        def sunny_note(prefix):
            pv_str = f"~{next_production} kWh" if next_production is not None else "dużo"
            return prefix.format(pv=pv_str)

        if high_production:
            if current_soc >= 90.0:
                recommendation = "Bateria niemal pełna — słońce dokończy uzupełnianie za darmo."
                should_charge = False
            elif current_soc >= 40.0:
                recommendation = sunny_note(
                    "Jutro słońce ({pv}) — nie ładuj z sieci w nocy, PV naładuje magazyn za darmo.")
                should_charge = False
            else:
                recommendation = sunny_note(
                    "Bateria niska, ale jutro słonecznie ({pv}) — poczekaj na PV zamiast kupować prąd w nocy.")
                should_charge = False
        elif low_production:
            if current_soc >= 90.0:
                recommendation = "Bateria niemal pełna — dalsze ładowanie nie jest potrzebne."
                should_charge = False
            else:
                recommendation = sunny_note(
                    "Jutro słońca mało ({pv}) — doładuj baterię z sieci w nocnej strefie T2 (od 22:00).")
                should_charge = True
        else:
            if current_soc >= 90.0:
                recommendation = "Bateria niemal pełna — dalsze ładowanie nie jest potrzebne."
                should_charge = False
            elif current_soc < 35.0:
                recommendation = sunny_note(
                    "Jutro produkcja umiarkowana ({pv}) — przy niskim SOC doładuj w nocnej T2 do ~50%.")
                should_charge = True
            else:
                recommendation = sunny_note(
                    "Jutro produkcja umiarkowana ({pv}) — zostaw miejsce w baterii na PV, nie ładuj z sieci.")
                should_charge = False

        return {
            "should_charge": should_charge,
            "recommendation": recommendation,
            "tomorrow_pv_kwh": next_production,
            "current_soc": current_soc
        }