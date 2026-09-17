import requests
from datetime import datetime, timedelta

class NightChargingAdvisor:
    def __init__(self, lat=51.2465, lon=22.5684): # Default Lublin coordinates
        self.lat = lat
        self.lon = lon

    def get_tomorrow_forecast(self):
        try:
            tomorrow = (datetime.now() + timedelta(days=1)).strftime("%Y-%m-%d")
            url = f"https://api.open-meteo.com/v1/forecast?latitude={self.lat}&longitude={self.lon}&daily=uv_index_max,precipitation_sum&timezone=auto"
            response = requests.get(url, timeout=5)
            if response.status_code == 200:
                data = response.json()
                daily = data.get("daily", {})
                times = daily.get("time", [])
                uv_indexes = daily.get("uv_index_max", [])
                
                if tomorrow in times:
                    idx = times.index(tomorrow)
                    uv_max = uv_indexes[idx] if idx < len(uv_indexes) else 5.0
                    return {"uv_max": uv_max, "success": True}
        except Exception as e:
            print(f"Weather fetch error: {e}")
        
        return {"uv_max": 5.0, "success": False} # Default optimistic if offline

    def get_advice(self, current_soc: float) -> dict:
        forecast = self.get_tomorrow_forecast()
        uv_max = forecast["uv_max"]

        # Decision logic: if UV index max is high (> 3.5), tomorrow is sunny.
        is_sunny = uv_max > 3.5

        if is_sunny:
            if current_soc >= 90.0:
                recommendation = "Bateria jest niemal pełna — słońce dokończy uzupełnianie za darmo."
                should_charge = False
            elif current_soc >= 35.0:
                recommendation = "Nie ładuj baterii z sieci w T2, słońce uzupełni ją rano za darmo."
                should_charge = False
            else:
                recommendation = "Bateria jest niska, ale jutro ma być słonecznie — jeśli możesz, poczekaj na słońce."
                should_charge = False
        else:
            if current_soc >= 90.0:
                recommendation = "Bateria jest już niemal pełna — dalsze ładowanie nie jest potrzebne."
                should_charge = False
            else:
                recommendation = "Doładuj akumulator z sieci w strefie T2 (prognoza zachmurzenia/niskiego nasłonecznienia)."
                should_charge = True

        return {
            "should_charge": should_charge,
            "recommendation": recommendation,
            "tomorrow_uv_max": uv_max,
            "current_soc": current_soc
        }
