import threading
import time
import requests

SOUTH_AZIMUTH = 0
WEST_AZIMUTH = 90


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

    def _fetch_tilted_irradiance(self, azimuth):
        """Hourly W/m^2 in the panel plane, keyed by the hour it is produced in.

        Open-Meteo reports the mean of the preceding hour, so the value stamped
        13:00 describes 12:00-13:00.
        """
        url = (
            f"https://api.open-meteo.com/v1/forecast?latitude={self.lat}"
            f"&longitude={self.lon}&hourly=global_tilted_irradiance"
            f"&tilt={self.tilt:g}&azimuth={azimuth}&timezone=auto"
        )
        response = requests.get(url, timeout=5)
        response.raise_for_status()
        hourly = response.json().get("hourly") or {}
        times = hourly.get("time") or []
        values = hourly.get("global_tilted_irradiance") or []
        following = values[1:len(times)] + [0.0]
        return {t: max(0.0, float(v or 0.0)) for t, v in zip(times, following)}

    def _fetch_forecast(self):
        try:
            south = self._fetch_tilted_irradiance(SOUTH_AZIMUTH)
            west = self._fetch_tilted_irradiance(WEST_AZIMUTH)

            forecast_hours = []
            for t, south_rad in south.items():
                p_south = self.south_kw * south_rad * 0.85
                p_west = self.west_kw * west.get(t, 0.0) * 0.80
                forecast_hours.append({
                    "time": t,
                    "radiation_w_m2": south_rad,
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
