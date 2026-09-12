from datetime import datetime
import holidays

class G12WCalculator:
    def __init__(self):
        self.pl_holidays = holidays.Poland()

    def get_tariff_zone(self, dt: datetime = None) -> str:
        if dt is None:
            dt = datetime.now()

        date_obj = dt.date()
        hour = dt.hour
        minute = dt.minute
        time_val = hour + minute / 60.0

        # Check if weekend (Saturday = 5, Sunday = 6) or Polish holiday
        is_weekend = dt.weekday() >= 5
        is_holiday = date_obj in self.pl_holidays

        if is_weekend or is_holiday:
            return "T2"

        # Workday rules for T2:
        # 22:00 to 06:00 (22.0 <= hour or hour < 6.0)
        # 13:00 to 15:00 (13.0 <= time_val < 15.0)
        if time_val >= 22.0 or time_val < 6.0:
            return "T2"
        if 13.0 <= time_val < 15.0:
            return "T2"

        # Otherwise T1
        return "T1"
