"""Local Modbus access to the inverter through the Solarman logger."""
import logging
import threading
import time
from concurrent.futures import ThreadPoolExecutor

from pysolarmanv5 import PySolarmanV5

INVERTER_IP = "192.168.1.166"
INVERTER_PORT = 8899
INVERTER_SERIAL = 1110731616
SLAVE_ID = 1

ATTEMPTS = 4
RETRY_DELAY_S = 2

TOTAL_DISCHARGE = 518
REPORT_WAIT_S = 5

logger = logging.getLogger("InverterLink")

# The logger mixes up frames when two clients talk to it at once.
LINK_LOCK = threading.Lock()


def open_client(socket_timeout=3):
    return PySolarmanV5(
        address=INVERTER_IP,
        serial=INVERTER_SERIAL,
        port=INVERTER_PORT,
        mb_slave_id=SLAVE_ID,
        verbose=False,
        socket_timeout=socket_timeout,
    )


class InverterLink:
    def lifetime_discharge_kwh(self):
        low, high = self.read(TOTAL_DISCHARGE, 2)
        return (low + (high << 16)) / 10.0

    def read(self, start, quantity):
        return self._call(lambda client: client.read_holding_registers(register_addr=start, quantity=quantity))

    def write(self, start, values):
        self._call(lambda client: client.write_multiple_holding_registers(register_addr=start, values=list(values)))

    def _call(self, action):
        for _ in range(ATTEMPTS - 1):
            try:
                return self._call_once(action)
            except Exception:
                logger.info("Modbus request failed, retrying", exc_info=True)
                time.sleep(RETRY_DELAY_S)
        return self._call_once(action)

    def _call_once(self, action):
        with LINK_LOCK:
            client = open_client(socket_timeout=6)
            try:
                return action(client)
            finally:
                client.disconnect()


class LifetimeDischarge:
    """Keeps a report from waiting long for an inverter that does not answer."""

    def __init__(self, link, wait_s=REPORT_WAIT_S):
        self.link, self.wait_s = link, wait_s
        self._reader = ThreadPoolExecutor(max_workers=1)
        self._reading = None
        self._last_kwh = None

    def latest(self):
        if self._reading is None or self._reading.done():
            self._reading = self._reader.submit(self._read)
        try:
            self._reading.result(timeout=self.wait_s)
        except Exception:
            logger.warning("Lifetime battery counter unavailable", exc_info=True)
        return self._last_kwh

    def _read(self):
        self._last_kwh = self.link.lifetime_discharge_kwh()
