import requests
from datetime import datetime, timedelta

class PVForecaster:
    def __init__(self, lat=51.2465, lon=22.5684):
        self.lat = lat
        self.lon = lon
        # Installation specs
        self.south_kw = 8.5
        self.west_kw = 3.5
        self.tilt = 40.0

    def get_forecast(self):
        try:
            url = f"https://api.open-meteo.com/v1/forecast?latitude={self.lat}&longitude={self.lon}&hourly=shortwave_radiation,direct_radiation,diffuse_radiation&timezone=auto"
            response = requests.get(url, timeout=5)
            if response.status_code == 200:
                data = response.json()
                hourly = data.get("hourly", {})
                times = hourly.get("time", [])
                radiation = hourly.get("shortwave_radiation", [])

                forecast_hours = []
                for t, rad in zip(times, radiation):
                    # rad is W/m^2. Standard STC peak is 1000 W/m^2.
                    # Simple physical estimation for South (8.5kW) and West (3.5kW) at 40° tilt
                    # South peaks around 12-13:00, West peaks around 15-16:00.
                    # Simplified efficiency factor based on radiation
                    eff = max(0.0, rad / 1000.0)
                    
                    # South string production (W)
                    p_south = self.south_kw * 1000.0 * eff * 0.85
                    # West string production (W) - shifted slightly later in the day
                    p_west = self.west_kw * 1000.0 * eff * 0.80

                    forecast_hours.append({
                        "time": t,
                        "radiation_w_m2": rad,
                        "forecast_pv1_south_w": round(p_south, 1),
                        "forecast_pv2_west_w": round(p_west, 1),
                        "forecast_total_w": round(p_south + p_west, 1)
                    })

                return {
                    "success": True,
                    "hourly_forecast": forecast_hours
                }
        except Exception as e:
            print(f"Forecast error: {e}")

        return {"success": False, "hourly_forecast": []}
