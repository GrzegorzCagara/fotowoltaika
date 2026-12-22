"""Local Modbus access to the inverter through the Solarman logger."""
import logging
import threading
import time

from pysolarmanv5 import PySolarmanV5

INVERTER_IP = "192.168.1.166"
INVERTER_PORT = 8899
INVERTER_SERIAL = 1110731616
SLAVE_ID = 1

ATTEMPTS = 4
RETRY_DELAY_S = 2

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
