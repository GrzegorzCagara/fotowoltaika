import threading
import time
import requests
from datetime import datetime, timedelta

WEST_SHIFT_HOURS = 3


class PVForecaster:
    def __init__(self, lat=51.2465, lon=22.5684, cache_ttl_s=900):
        self.lat = lat
        self.lon = lon
        # Installation specs
        self.south_kw = 8.5
        self.west_kw = 3.5
        self.tilt = 40.0
        self.cache_ttl_s = cache_ttl_s
        self._cache = None
        self._cache_ts = 0.0
        self._cache_lock = threading.Lock()

    def clear_cache(self):
        with self._cache_lock:
            self._cache = None
            self._cache_ts = 0.0

    def get_forecast(self):
        with self._cache_lock:
            now = time.monotonic()
            if (self._cache is not None
                    and now - self._cache_ts < self.cache_ttl_s):
                return self._cache
            result = self._fetch_forecast()
            if result.get("success"):
                self._cache = result
                self._cache_ts = time.monotonic()
            return result

    def _fetch_forecast(self):
        try:
            url = (
                f"https://api.open-meteo.com/v1/forecast?latitude={self.lat}"
                f"&longitude={self.lon}&hourly=shortwave_radiation,direct_radiation,"
                f"diffuse_radiation&timezone=auto"
            )
            response = requests.get(url, timeout=5)
            if response.status_code != 200:
                return {"success": False, "hourly_forecast": []}
            data = response.json()
            hourly = data.get("hourly") or {}
            times = hourly.get("time") or []
            radiation = hourly.get("shortwave_radiation") or []

            def rad_at(idx):
                if idx < 0 or idx >= len(radiation):
                    return 0.0
                val = radiation[idx]
                if val is None:
                    return 0.0
                return max(0.0, float(val))

            forecast_hours = []
            for idx, t in enumerate(times):
                # rad is W/m^2. Standard STC peak is 1000 W/m^2.
                # South peak ~12-13:00 uses current hour; west facing string
                # peaks ~15-16:00, so its irradiance is delayed by 3 hours.
                rad = rad_at(idx)
                eff = max(0.0, rad / 1000.0)

                # South string production (W)
                p_south = self.south_kw * 1000.0 * eff * 0.85
                # West string production (W) - shifted later in the day
                eff_west = max(0.0, rad_at(idx - WEST_SHIFT_HOURS) / 1000.0)
                p_west = self.west_kw * 1000.0 * eff_west * 0.80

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
