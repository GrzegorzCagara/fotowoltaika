"""Portable PDF raport for a selected period.

Plain reportlab (no HTML/CSS). Registers a TTF font with Polish glyphs when
available and falls back to the built-in Helvetica otherwise.
"""

import io
import logging
import os
from datetime import date, datetime
from zoneinfo import ZoneInfo

WARSAW = ZoneInfo("Europe/Warsaw")
logger = logging.getLogger("DeyeMonitor")

from reportlab.lib import colors
from reportlab.lib.enums import TA_CENTER
from reportlab.lib.fonts import addMapping
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import ParagraphStyle
from reportlab.lib.units import mm
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.platypus import Paragraph, SimpleDocTemplate, Spacer, Table, TableStyle

NAVY = colors.HexColor("#0F172A")
GREEN = colors.HexColor("#00C894")
CYAN = colors.HexColor("#00B8D4")
CARD = colors.HexColor("#F1F5F9")
INK = colors.HexColor("#0B1220")
MUTED = colors.HexColor("#64748B")
WHITE = colors.white

def _font_candidates():
    windir = os.environ.get("WINDIR", r"C:\Windows")
    win_fonts = os.path.join(windir, "Fonts")
    return [
        ("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
         "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"),
        ("/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf",
         "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf"),
        ("/usr/share/fonts/truetype/ubuntu/Ubuntu-R.ttf",
         "/usr/share/fonts/truetype/ubuntu/Ubuntu-B.ttf"),
        (os.path.join(win_fonts, "DejaVuSans.ttf"),
         os.path.join(win_fonts, "DejaVuSans-Bold.ttf")),
        (os.path.join(win_fonts, "segoeui.ttf"),
         os.path.join(win_fonts, "segoeuib.ttf")),
        (os.path.join(win_fonts, "arial.ttf"),
         os.path.join(win_fonts, "arialbd.ttf")),
        (os.path.join(win_fonts, "calibri.ttf"),
         os.path.join(win_fonts, "calibrib.ttf")),
    ]


_REGULAR = "Helvetica"
_BOLD = "Helvetica-Bold"


def _register_fonts():
    global _REGULAR, _BOLD
    for regular, bold in _font_candidates():
        if os.path.exists(regular) and os.path.exists(bold):
            pdfmetrics.registerFont(TTFont("Rpt", regular))
            pdfmetrics.registerFont(TTFont("Rpt-Bold", bold))
            addMapping("Rpt", 0, 0, "Rpt")
            addMapping("Rpt", 1, 0, "Rpt-Bold")
            _REGULAR, _BOLD = "Rpt", "Rpt-Bold"
            return
    logger.warning(
        "Report PDF: no Unicode TTF font found; falling back to Helvetica "
        "(Polish diacritics will be missing)"
    )


def _mk_style(name, font, size, leading, color, align=None):
    return ParagraphStyle(
        name, fontName=font, fontSize=size, leading=leading,
        textColor=color, alignment=align or 0,
    )


def _styles():
    return {
        "h1": _mk_style("h1", _BOLD, 19, 23, WHITE),
        "sub": _mk_style("sub", _REGULAR, 9, 12, colors.HexColor("#CBD5E1")),
        "sec": _mk_style("sec", _BOLD, 12.5, 15, INK),
        "secg": _mk_style("secg", _BOLD, 12.5, 15, GREEN),
        "kpi_l": _mk_style("kpi_l", _REGULAR, 8.5, 10.5, MUTED, TA_CENTER),
        "kpi_v": _mk_style("kpi_v", _BOLD, 15, 18, INK, TA_CENTER),
        "lab": _mk_style("lab", _REGULAR, 9.5, 12.5, MUTED),
        "val": _mk_style("val", _BOLD, 9.5, 12.5, INK),
        "foot": _mk_style("foot", _REGULAR, 8, 10, MUTED),
    }


def _header_table(period_label, sub_lines):
    inner = [
        [Paragraph("Deye Smart Energy", _styles()["h1"])],
        [Paragraph(period_label, _styles()["sub"])],
    ]
    if sub_lines:
        inner.append([Paragraph(sub_lines, _styles()["sub"])])
    t = Table(inner, colWidths=[178 * mm])
    t.setStyle(TableStyle([
        ("BACKGROUND", (0, 0), (-1, -1), NAVY),
        ("LEFTPADDING", (0, 0), (-1, -1), 12),
        ("RIGHTPADDING", (0, 0), (-1, -1), 12),
        ("TOPPADDING", (0, 0), (0, 0), 14),
        ("BOTTOMPADDING", (0, -1), (0, -1), 12),
        ("TOPPADDING", (0, 1), (0, -1), 1),
        ("BOTTOMPADDING", (0, 1), (0, -1), 1),
    ]))
    return t


def _kpi_table(cells):
    """cells: list of (label, value) tuples."""
    t = Table([[Paragraph(l, _styles()["kpi_l"]), Paragraph(v, _styles()["kpi_v"])] for l, v in cells], colWidths=[44.5 * mm] * 4)
    t.setStyle(TableStyle([
        ("BACKGROUND", (0, 0), (-1, -1), CARD),
        ("ALIGN", (0, 0), (-1, -1), "CENTER"),
        ("VALIGN", (0, 0), (-1, -1), "MIDDLE"),
        ("LEFTPADDING", (0, 0), (-1, -1), 4),
        ("RIGHTPADDING", (0, 0), (-1, -1), 4),
        ("TOPPADDING", (0, 0), (-1, -1), 8),
        ("BOTTOMPADDING", (0, 0), (-1, -1), 8),
    ]))
    return t


def _kv_table(pairs):
    rows = [[Paragraph(l, _styles()["lab"]), Paragraph(v, _styles()["val"])] for l, v in pairs]
    t = Table(rows, colWidths=[95 * mm, 83 * mm])
    style = [
        ("LEFTPADDING", (0, 0), (-1, -1), 8),
        ("RIGHTPADDING", (0, 0), (-1, -1), 8),
        ("TOPPADDING", (0, 0), (-1, -1), 5),
        ("BOTTOMPADDING", (0, 0), (-1, -1), 5),
        ("VALIGN", (0, 0), (-1, -1), "MIDDLE"),
    ]
    for i in range(len(rows)):
        if i % 2 == 1:
            style.append(("BACKGROUND", (0, i), (-1, i), CARD))
    style.append(("LINEBELOW", (0, len(rows) - 1), (-1, len(rows) - 1), 0.3, colors.HexColor("#E2E8F0")))
    t.setStyle(TableStyle(style))
    return t


def _pick_sales_bucket(sales, d_from, d_to=None):
    """Match an energy-sales snapshot bucket to the report range, or None.

    Accepts date objects (or ISO strings) and compares like for like. When
    d_to is supplied, only ranges ending at the local today can match a
    snapshot bucket (snapshots always end at today); arbitrary historical
    ranges must not show today's/month's figures.
    """
    if not sales:
        return None
    if isinstance(d_from, str):
        d_from = date.fromisoformat(d_from)
    if isinstance(d_to, str):
        d_to = date.fromisoformat(d_to)
    today = datetime.now(WARSAW).date()
    if d_to is not None and d_to != today:
        return None
    if d_from == today:
        return sales.get("today")
    if d_from == today.replace(day=1):
        return sales.get("month")
    if d_from == today.replace(month=1, day=1):
        return sales.get("year")
    if d_from == date.min:
        return sales.get("total")
    return None


def build_report_pdf(summary: dict, sales: dict | None = None, period_label: str | None = None) -> bytes:
    _register_fonts()
    st = _styles()

    period_label = period_label or f"{summary['from']}  do  {summary['to']}"
    generated = datetime.now(WARSAW).strftime("%d.%m.%Y %H:%M")

    buf = io.BytesIO()
    doc = SimpleDocTemplate(
        buf, pagesize=A4,
        leftMargin=16 * mm, rightMargin=16 * mm,
        topMargin=14 * mm, bottomMargin=14 * mm,
        title=f"Raport {summary['from']} – {summary['to']}",
        author="Deye Monitor",
    )

    story = []
    story.append(_header_table(period_label, f"wygenerowano: {generated}"))

    story.append(Spacer(1, 6 * mm))
    pv, house, grid_exp = summary["pv_kwh"], summary["house_consumption_kwh"], summary["grid_export_kwh"]
    grid_imp = summary["grid_import_t1_kwh"] + summary["grid_import_t2_kwh"]
    story.append(_kpi_table([
        ("Produkcja PV", f"{pv:.1f} kWh"),
        ("Zużycie domu", f"{house:.1f} kWh"),
        ("Eksport", f"{grid_exp:.1f} kWh"),
        ("Import (dom + magazyn)", f"{grid_imp:.1f} kWh"),
    ]))

    story.append(Spacer(1, 7 * mm))
    story.append(Paragraph("Magazyn energii", st["secg"]))
    story.append(Spacer(1, 2.5 * mm))
    eff_from = summary.get("battery_efficiency_from")
    eff_to = summary.get("battery_efficiency_to")
    eff_value = f"{summary['battery_efficiency_pct']:.1f} %"
    if eff_from and eff_to and (eff_from, eff_to) != (summary["from"], summary["to"]):
        eff_value += f" (okres min. 7 dni: {eff_from} – {eff_to})"
    story.append(_kv_table([
        ("Ładowanie (DC)", f"{summary['battery_charge_kwh']:.1f} kWh"),
        ("Rozładowanie (DC)", f"{summary['battery_discharge_kwh']:.1f} kWh"),
        ("Sprawność AC–AC", eff_value),
        ("Straty magazynu", f"{summary['battery_losses_kwh']:.1f} kWh"),
        ("Z sieci do magazynu", f"{summary.get('grid_battery_charge_kwh', 0.0):.1f} kWh"),
        ("Z magazynu do domu", f"{summary.get('battery_from_grid_kwh', 0.0):.1f} kWh"),
        ("Straty sieć→magazyn→dom", f"{summary.get('grid_battery_losses_kwh', 0.0):.1f} kWh"),
    ]))

    story.append(Spacer(1, 6 * mm))
    story.append(Paragraph("Sieć i koszty", st["sec"]))
    story.append(Spacer(1, 2.5 * mm))
    story.append(_kv_table([
        ("Import T1 (szczyt)", f"{summary['grid_import_t1_kwh']:.1f} kWh"),
        ("Import T2 (poza szczytem)", f"{summary['grid_import_t2_kwh']:.1f} kWh"),
        ("Koszt wg G12W", f"{summary['cost_g12w_pln']:.2f} zł"),
        ("Gdyby G11", f"{summary['cost_g11_pln']:.2f} zł"),
        ("Oszczędności w okresie", f"{summary['period_savings_pln']:.2f} zł"),
    ]))

    bucket = _pick_sales_bucket(
        sales,
        date.fromisoformat(summary["from"]),
        date.fromisoformat(summary["to"]),
    )
    if bucket is not None:
        story.append(Spacer(1, 6 * mm))
        story.append(Paragraph("Depozyt prosumencki (RCE)", st["sec"]))
        story.append(Spacer(1, 2.5 * mm))
        story.append(_kv_table([
            ("Eksport w okresie", f"{bucket['kwh']:.1f} kWh"),
            ("Wartość wg RCE", f"{bucket['pln']:.2f} zł"),
        ]))

    story.append(Spacer(1, 6 * mm))
    story.append(Paragraph(
        "Straty magazynu to bilans DC z uwzględnieniem zmiany SOC (naładowanie − "
        "rozładowanie − ΔSOC × 16 kWh); sprawność AC–AC odtwarza obie strony AC "
        "przez sprawność ładowarki 96% i falownika 92%. "
        "Zużycie domu liczone jest po stronie AC z liczników energii "
        "(PV × 97%, bateria przez sprawność ładowania/rozładowania, import − eksport), "
        "bo rejestr 653 jest wielkością pochodną i nie pozwala rozdzielić strat falownika. "
        "Import z sieci do magazynu jest rozdzielany na podstawie chwilowego "
        "poboru domu i mocy ładowania; strata sieć→magazyn→dom liczy konwersję "
        "AC/DC i DC/AC.",
        _styles()["foot"],
    ))
    story.append(Spacer(1, 1.5 * mm))
    story.append(Paragraph(
        "Deye Monitor · raport wygenerowany automatycznie",
        _styles()["foot"],
    ))

    doc.build(story)
    return buf.getvalue()