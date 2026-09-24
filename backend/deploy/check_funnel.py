#!/usr/bin/env python3
import json
import subprocess
import sys
import time
import urllib.request
from datetime import datetime

HOST = "debian-server.tail8124e8.ts.net"
PROXY_TARGET = "http://127.0.0.1:8000"
STATE_FILE = "/var/lib/check-funnel/fail_count"
FAIL_THRESHOLD = 2


def dns_ok():
    try:
        with urllib.request.urlopen(
            f"https://dns.google/resolve?name={HOST}&type=A", timeout=8
        ) as r:
            d = json.load(r)
        return d.get("Status") == 0 and any(
            a.get("type") == 1 for a in d.get("Answer", [])
        )
    except Exception:
        return False


def http_ok():
    try:
        with urllib.request.urlopen(f"https://{HOST}/api/v1/live", timeout=12) as r:
            return r.status == 200
    except urllib.error.HTTPError as e:
        return e.code == 401
    except Exception:
        return False


def log(msg):
    subprocess.run(["logger", "-t", "check-funnel", msg], check=False)
    print(f"{datetime.utcnow().isoformat()} {msg}")


def run(cmd):
    return subprocess.run(cmd, capture_output=True, text=True, timeout=30)


def count_failures():
    try:
        with open(STATE_FILE) as f:
            return int(f.read().strip())
    except Exception:
        return 0


def set_failures(n):
    subprocess.run(["mkdir", "-p", "/var/lib/check-funnel"], check=False)
    with open(STATE_FILE, "w") as f:
        f.write(str(n))


def reapply_funnel():
    log("reapply funnel config")
    run(["tailscale", "funnel", "--https=443", "off"])
    time.sleep(3)
    run(["tailscale", "funnel", "--bg", "8000"])


def restart_tailscaled():
    log("restart tailscaled")
    run(["systemctl", "restart", "tailscaled"])


def main():
    ok = dns_ok() and http_ok()
    if ok:
        set_failures(0)
        log("OK")
        return 0

    fails = count_failures() + 1
    set_failures(fails)
    log(f"check failed (dns={dns_ok()} http={http_ok()} consecutive_failures={fails})")

    if fails < FAIL_THRESHOLD:
        log("below threshold, waiting for next run")
        return 0

    reapply_funnel()
    time.sleep(20)
    if dns_ok() and http_ok():
        set_failures(0)
        log("recovered after funnel reapply")
        return 0

    restart_tailscaled()
    time.sleep(30)
    if dns_ok() and http_ok():
        set_failures(0)
        log("recovered after tailscaled restart")
        return 0

    log("still failing after remediation")
    return 1


if __name__ == "__main__":
    sys.exit(main())