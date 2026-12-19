from datetime import datetime
from zoneinfo import ZoneInfo
import holidays

WARSAW = ZoneInfo("Europe/Warsaw")


class G12WCalculator:
    def __init__(self):
        self.pl_holidays = holidays.Poland()

    def get_tariff_zone(self, dt: datetime = None) -> str:
        if dt is None:
            dt = datetime.now(WARSAW)
        elif dt.tzinfo is not None:
            dt = dt.astimezone(WARSAW)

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
        # night 22:00-06:00 (year-round), plus an afternoon window that is
        # seasonal: summer (Apr-Sep) 15:00-17:00, winter (Oct-Mar) 13:00-15:00.
        if time_val >= 22.0 or time_val < 6.0:
            return "T2"
        is_summer = 4 <= dt.month <= 9
        afternoon_start, afternoon_end = (15.0, 17.0) if is_summer else (13.0, 15.0)
        if afternoon_start <= time_val < afternoon_end:
            return "T2"

        # Otherwise T1
        return "T1"
