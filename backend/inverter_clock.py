"""The inverter runs its schedule by its own clock and does not let us set it."""
from datetime import datetime
from zoneinfo import ZoneInfo

CLOCK = 62  # year and month, day and hour, minute and second: one byte each
DAY_MIN = 24 * 60


class ClockError(RuntimeError):
    pass


def warsaw_now():
    return datetime.now(ZoneInfo("Europe/Warsaw")).replace(tzinfo=None)


def decode_time(registers):
    year, month, day, hour, minute, second = (part for r in registers for part in divmod(r, 256))
    try:
        return datetime(2000 + year, month, day, hour, minute, second)
    except ValueError:
        raise ClockError("Falownik podaje błędną godzinę") from None


class InverterClock:
    def __init__(self, link, local_now=warsaw_now):
        self.link, self.local_now = link, local_now

    def minutes_ahead(self):
        """The date does not matter, because the schedule is the same every day."""
        shown = decode_time(self.link.read(CLOCK, 3))
        minutes = round((shown - self.local_now()).total_seconds() / 60)
        return (minutes + DAY_MIN // 2) % DAY_MIN - DAY_MIN // 2
