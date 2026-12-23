"""The inverter runs its schedule by its own clock, so that clock has to be right."""
import logging
from datetime import datetime, timedelta
from zoneinfo import ZoneInfo

CLOCK = 62  # year and month, day and hour, minute and second: one byte each
MAX_CLOCK_ERROR = timedelta(minutes=2)

logger = logging.getLogger("InverterClock")


class ClockError(RuntimeError):
    pass


def warsaw_now():
    return datetime.now(ZoneInfo("Europe/Warsaw")).replace(tzinfo=None)


def encode_time(at):
    return ((at.year - 2000) << 8 | at.month, at.day << 8 | at.hour, at.minute << 8 | at.second)


def decode_time(registers):
    year, month, day, hour, minute, second = (part for r in registers for part in divmod(r, 256))
    try:
        return datetime(2000 + year, month, day, hour, minute, second)
    except ValueError:
        return None


class InverterClock:
    def __init__(self, link, local_now=warsaw_now):
        self.link, self.local_now = link, local_now

    def is_right(self):
        shown = decode_time(self.link.read(CLOCK, 3))
        return shown is not None and abs(shown - self.local_now()) <= MAX_CLOCK_ERROR

    def correct(self):
        """Returns True when the clock had to be set."""
        if self.is_right():
            return False
        logger.warning("Inverter clock is wrong, setting it")
        self.link.write(CLOCK, encode_time(self.local_now()))
        if not self.is_right():
            raise ClockError("Nie udało się ustawić zegara falownika")
        return True
