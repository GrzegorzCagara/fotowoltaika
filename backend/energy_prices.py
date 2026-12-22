import logging
import re
import threading
import time
from datetime import date, datetime, timedelta, timezone
from zoneinfo import ZoneInfo

import requests
from sqlalchemy import func
from sqlalchemy.orm import Session

from g12w_calculator import G12WCalculator
from models import HourlyExport, HourlyPrice, TelemetryRaw

logger = logging.getLogger("DeyeMonitor")

PRICE_SOURCE = "TGE RDN"
TGE_URL = "https://tge.pl/energia-elektryczna-rdn"
WARSAW = ZoneInfo("Europe/Warsaw")
FALLBACK_PRICE = 0.45     # PLN/kWh - used only before any price is known
LOW_PRICE = 0.25          # PLN/kWh - below this = "bardzo niskie"
RETRY_DAYS = 3
FETCH_ATTEMPTS = 2
FETCH_TIMEOUT = 8

_refresh_lock = threading.Lock()
SNAPSHOT_TTL_S = 60
_snapshot_lock = threading.Lock()
_snapshot_cache = None
_snapshot_ts = None

BROWSER_HEADERS = {
    "User-Agent": (
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
        "(KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36"
    ),
    "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,*/*;q=0.8",
    "Accept-Language": "pl-PL,pl;q=0.9,en;q=0.8",
    "Connection": "keep-alive",
}

_session = None


def _get_session() -> requests.Session:
    global _session
    if _session is None:
        _session = requests.Session()
        _session.headers.update(BROWSER_HEADERS)
    return _session


def _to_float(text: str):
    try:
        return float(text.replace(" ", "").replace(",", "."))
    except (ValueError, AttributeError):
        return None


def fetch_tge_day(delivery: date):
    """Fetch hourly DAM prices (PLN/kWh) for delivery date from TGE RDN.

    The page ?dateShow=D-1 shows the session held on D-1, with hourly
    contracts labelled "_H01.._H24" for delivery day D. Fixing II uniform
    price column is the settled RDN price (basis for RCE).
    Returns {hour_index(0-23): pln_per_kwh} or None on failure/partial.
    """
    session = _get_session()
    query = {"dateShow": (delivery - timedelta(days=1)).strftime("%d-%m-%Y")}
    last_err = None
    for _ in range(FETCH_ATTEMPTS):
        try:
            r = session.get(TGE_URL, params=query, timeout=FETCH_TIMEOUT)
            if r.status_code != 200:
                raise RuntimeError("HTTP %s" % r.status_code)
            return _parse_tge_hourly(r.text)
        except Exception as exc:
            last_err = exc
            time.sleep(1.0)
    logger.warning("energy_prices: TGE fetch failed for %s: %s", delivery, last_err)
    return None


def _parse_tge_hourly(html: str):
    html = re.sub(r"<!--.*?-->", "", html, flags=re.S)
    out = {}
    for row in re.findall(r"<tr[^>]*>(.*?)</tr>", html, flags=re.S):
        m = re.search(r"_H(\d{2})", row)
        if not m:
            continue
        tds = [re.sub(r"<[^>]+>", " ", t).strip() for t in re.findall(r"<td[^>]*>(.*?)</td>", row, flags=re.S)]
        if len(tds) < 8:
            continue
        hour = int(m.group(1)) - 1
        if not 0 <= hour <= 24:
            continue
        price_mwh = _to_float(tds[7])  # Fixing II "Kurs jednolity [PLN/MWh]"
        if price_mwh is None:
            continue
        # Zero and negative prices are valid day-ahead outcomes.
        out[hour] = round(price_mwh / 1000.0, 4)
    if not out:
        return None
    if len(out) < 24:
        logger.warning(
            "energy_prices: TGE parser got only %d/24 hours (keeping partial data)",
            len(out),
        )
    return out


def _store_prices(db: Session, delivery: date, prices: dict, source: str):
    db.query(HourlyPrice).filter(HourlyPrice.trade_date == delivery).delete()
    for hour, pln in prices.items():
        db.add(HourlyPrice(trade_date=delivery, hour=hour,
                           price_pln_per_kwh=pln, source=source))
    db.commit()


def _has_prices(db: Session, delivery: date) -> bool:
    count = db.query(func.count(HourlyPrice.id)).filter(
        HourlyPrice.trade_date == delivery, HourlyPrice.source == PRICE_SOURCE
    ).scalar()
    return count >= 23  # 23 hours on the spring DST day


def _local_today():
    """Current calendar date in Warsaw, independent of server timezone."""
    return datetime.now(WARSAW).date()


def ensure_prices(db: Session):
    db.query(HourlyPrice).filter(HourlyPrice.source != PRICE_SOURCE).delete()
    db.commit()
    today = _local_today()
    first_day = today - timedelta(days=RETRY_DAYS)
    delivery = first_day
    last_day = today + timedelta(days=1)
    while delivery <= last_day:
        if not _has_prices(db, delivery):
            real = fetch_tge_day(delivery)
            if real:
                _store_prices(db, delivery, real, PRICE_SOURCE)
        delivery += timedelta(days=1)


def _localize(naive_utc: datetime) -> datetime:
    return naive_utc.replace(tzinfo=timezone.utc).astimezone(WARSAW)


def refresh_hourly_exports(db: Session):
    """Integrate grid export (W) from telemetry into per-hour kWh.

    Days from the newest stored day up to today are recomputed from raw
    telemetry (rows deleted first to avoid double counting), so exports
    recorded later the same day are always picked up.
    """
    today = _local_today()
    last = db.query(func.max(HourlyExport.trade_date)).scalar()
    if last is not None:
        # Recompute the newest stored day too: it may still be in progress.
        cursor = min(last, today)
    else:
        first_ts = db.query(func.min(TelemetryRaw.timestamp)).scalar()
        if first_ts is None:
            return
        cursor = _localize(first_ts).date()
    start_local = datetime.combine(cursor, datetime.min.time()).replace(tzinfo=WARSAW)
    start_dt = start_local.astimezone(timezone.utc).replace(tzinfo=None)
    db.query(HourlyExport).filter(HourlyExport.trade_date >= cursor).delete()
    rows = (db.query(TelemetryRaw.timestamp, TelemetryRaw.grid_power)
            .filter(TelemetryRaw.timestamp >= start_dt)
            .order_by(TelemetryRaw.timestamp.asc())
            .yield_per(1000))
    buckets = {}
    prev_ts = prev_power = None
    for ts, power in rows:
        if prev_ts is not None and ts > prev_ts:
            gap = (ts - prev_ts).total_seconds()
            a, b = prev_power, power
            if 0 < gap <= 600 and a is not None and b is not None:
                export_a = -min(a, 0.0)
                export_b = -min(b, 0.0)
                export_w = (export_a + export_b) / 2.0
                kwh = export_w * gap / 3600000.0
                if kwh > 0:
                    local = _localize(ts)
                    key = (local.date(), local.hour)
                    buckets[key] = buckets.get(key, 0.0) + kwh
        prev_ts, prev_power = ts, power
    for (d, h), kwh in buckets.items():
        existing = (db.query(HourlyExport)
                    .filter(HourlyExport.trade_date == d, HourlyExport.hour == h)
                    .first())
        if existing:
            existing.export_kwh = round(existing.export_kwh + kwh, 6)
        else:
            db.add(HourlyExport(trade_date=d, hour=h, export_kwh=round(kwh, 6)))
    db.commit()


def refresh_sales_data(db: Session):
    """Background-safe refresh of cached prices and hourly exports."""
    with _refresh_lock:
        ensure_prices(db)
        refresh_hourly_exports(db)


def build_sales_snapshot(db: Session):
    """In-memory cached snapshot — reads rebuild at most once per TTL."""
    with _snapshot_lock:
        global _snapshot_cache, _snapshot_ts
        now = time.time()
        if (_snapshot_cache is not None and _snapshot_ts is not None
                and now - _snapshot_ts < SNAPSHOT_TTL_S):
            return _snapshot_cache
        data = _build_snapshot_data(db)
        _snapshot_cache = data
        _snapshot_ts = now
        return data


def _prices_by_day(db: Session):
    prices = {}
    for p in db.query(HourlyPrice).filter(HourlyPrice.source == PRICE_SOURCE):
        prices.setdefault(p.trade_date, {})[p.hour] = p.price_pln_per_kwh
    return prices


def _export_value_by_day(db: Session, prices_by_day):
    """Export kWh and its value per day; negative prices are worth 0 (net-billing)."""
    known = [price for day in prices_by_day.values() for price in day.values()]
    avg = sum(known) / len(known) if known else FALLBACK_PRICE
    totals = {}
    for r in db.query(HourlyExport):
        day = totals.setdefault(r.trade_date, {"kwh": 0.0, "pln": 0.0})
        price = prices_by_day.get(r.trade_date, {}).get(r.hour, avg)
        day["kwh"] += r.export_kwh
        day["pln"] += r.export_kwh * max(0.0, price)
    return totals


def export_value_pln(db: Session, d_from: date, d_to: date) -> float:
    totals = _export_value_by_day(db, _prices_by_day(db))
    return round(sum(v["pln"] for d, v in totals.items() if d_from <= d <= d_to), 2)


def _tariff_zones(day: date):
    calculator = G12WCalculator()
    return [calculator.get_tariff_zone(datetime(day.year, day.month, day.day, h)) for h in range(24)]


def _build_snapshot_data(db: Session):
    """Read-only view from cache — fast, no network. Safe for the hot path."""

    today = _local_today()

    prices_by_day = _prices_by_day(db)
    source = PRICE_SOURCE if prices_by_day else "brak"
    day_tot = _export_value_by_day(db, prices_by_day)

    def period_from(start):
        kwh = pln = 0.0
        for day, v in day_tot.items():
            if day >= start:
                kwh += v["kwh"]
                pln += v["pln"]
        return {"kwh": round(kwh, 2), "pln": round(pln, 2)}

    daily = [
        {"date": d.isoformat(), "export_kwh": round(v["kwh"], 2), "revenue_pln": round(v["pln"], 2)}
        for d, v in sorted(day_tot.items())[-90:]
    ]

    prices_out = [
        {"time": (datetime.combine(d, datetime.min.time(), WARSAW)
                  + timedelta(hours=h)).isoformat(),
         "price_pln_per_kwh": prices_by_day[d][h]}
        for d in sorted(day for day in prices_by_day
                        if day in (today, today + timedelta(days=1)))
        for h in sorted(prices_by_day[d])
    ]

    alerts = []
    for day in (today, today + timedelta(days=1)):
        ph = prices_by_day.get(day)
        if not ph:
            continue
        label = "Dziś" if day == today else "Jutro"
        windows = []
        current = []
        for h in range(24):
            price = ph.get(h)
            if price is not None and price < LOW_PRICE:
                current.append(h)
            else:
                if current:
                    windows.append(current)
                    current = []
        if current:
            windows.append(current)
        if not windows:
            continue
        windows = windows[:3]
        ranges = [
            "%02d:00-%02d:00" % (w[0], w[-1] + 1)
            for w in windows
        ]
        vals = [ph[h] for w in windows for h in w]
        negative = any(v < 0 for v in vals)
        min_price = min(vals)
        word = "ujemne" if negative else "bardzo niskie"
        message = (
            f"{label} w godzinach {', '.join(ranges)} ceny energii na giełdzie "
            f"są {word} (min {min_price:.3f} zł/kWh). Rozważ naładowanie baterii "
            f"i ograniczenie oddawania energii do sieci."
        )
        alerts.append({
            "day": day.isoformat(),
            "label": label,
            "ranges": ranges,
            "negative": negative,
            "min_price": round(min_price, 4),
            "message": message,
        })

    return {
        "source": source,
        "generated_at": datetime.now(WARSAW).isoformat(timespec="seconds"),
        "prices": prices_out,
        "tariff_zones": {
            day.isoformat(): _tariff_zones(day) for day in (today, today + timedelta(days=1))
        },
        "daily": daily,
        "today": period_from(today),
        "month": period_from(today.replace(day=1)),
        "year": period_from(today.replace(month=1, day=1)),
        "total": period_from(date.min),
        "alerts": alerts,
    }


def compute_sales(db):
    """Convenience wrapper: refresh then snapshot (for tests)."""
    refresh_sales_data(db)
    return build_sales_snapshot(db)