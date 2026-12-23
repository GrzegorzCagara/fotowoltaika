"""Portable PDF raport for a selected period.

Plain reportlab (no HTML/CSS). Registers a TTF font with Polish glyphs when
available and falls back to the built-in Helvetica otherwise.
"""

import io
import logging
import os
from datetime import datetime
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
from reportlab.platypus import PageBreak, Paragraph, SimpleDocTemplate, Spacer, Table, TableStyle

NAVY = colors.HexColor("#0F172A")
GREEN = colors.HexColor("#00C894")
CYAN = colors.HexColor("#00B8D4")
CARD = colors.HexColor("#F1F5F9")
INK = colors.HexColor("#0B1220")
MUTED = colors.HexColor("#64748B")
WHITE = colors.white

THROUGHPUT_LIMIT_KWH = 25000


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
        "cell": _mk_style("cell", _REGULAR, 7.5, 9, INK, TA_CENTER),
        "cell_h": _mk_style("cell_h", _BOLD, 7, 8.5, MUTED, TA_CENTER),
        "cell_l": _mk_style("cell_l", _BOLD, 8, 10, MUTED),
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
    st = _styles()
    t = Table(
        [[Paragraph(v, st["kpi_v"]) for _, v in cells], [Paragraph(l, st["kpi_l"]) for l, _ in cells]],
        colWidths=[44.5 * mm] * len(cells),
    )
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
        ("TOPPADDING", (0, 0), (-1, -1), 2.5),
        ("BOTTOMPADDING", (0, 0), (-1, -1), 2.5),
        ("VALIGN", (0, 0), (-1, -1), "MIDDLE"),
    ]
    for i in range(len(rows)):
        if i % 2 == 1:
            style.append(("BACKGROUND", (0, i), (-1, i), CARD))
    style.append(("LINEBELOW", (0, len(rows) - 1), (-1, len(rows) - 1), 0.3, colors.HexColor("#E2E8F0")))
    t.setStyle(TableStyle(style))
    return t


def _percent(value):
    return "za mało danych" if value is None else f"{value:.1f} %"


def _inverter_rows(summary):
    if not summary["inverter_metrics_available"]:
        return [("Straty falownika", "brak danych")]
    measured, days = summary["inverter_measured_days"], summary["inverter_days"]
    return [
        ("Energia na wejściu", f"{summary['inverter_input_kwh']:.1f} kWh"),
        ("Energia na wyjściu", f"{summary['inverter_output_kwh']:.1f} kWh"),
        ("Straty falownika", f"{summary['inverter_losses_kwh']:.1f} kWh"),
        ("Sprawność falownika", f"{summary['inverter_efficiency_pct']:.1f} %"),
        ("Dni zmierzone (pozostałe to szacunek)", f"{measured} z {days}"),
    ]


def _band_label(band, unit):
    low, high = band
    return f"od {low:g} {unit}" if high is None else f"{low:g}–{high:g} {unit}"


def _number(value, digits=0):
    return "—" if value is None else f"{value:.{digits}f}"


def _bands_table(title, bands, unit):
    st = _styles()
    head = [Paragraph(title, st["cell_l"])] + [Paragraph(_band_label(b, unit), st["cell_h"]) for b, _ in bands]
    row = [Paragraph("% czasu", st["cell_l"])] + [Paragraph(f"{pct:.1f} %", st["cell"]) for _, pct in bands]
    t = Table([head, row], colWidths=[43 * mm] + [135 * mm / len(bands)] * len(bands))
    t.setStyle(TableStyle([("BACKGROUND", (0, 0), (-1, 0), CARD), ("VALIGN", (0, 0), (-1, -1), "MIDDLE")]))
    return t


DAY_COLUMNS = (
    ("Dzień", 21, lambda d: d["date"].strftime("%d.%m.%Y")),
    ("PV kWh", 14, lambda d: _number(d["pv_kwh"], 1)),
    ("Ład. kWh", 15, lambda d: _number(d["charge_kwh"], 1)),
    ("w tym z sieci", 15, lambda d: _number(d["from_grid_kwh"], 1)),
    ("Rozł. kWh", 15, lambda d: _number(d["discharge_kwh"], 1)),
    ("Maks. moc ład. kW", 18, lambda d: _number(d["max_charge_kw"], 1)),
    ("SOC min–maks. %", 21, lambda d: f"{_number(d['soc_min'])}–{_number(d['soc_max'])}"),
    ("Czas przy SOC ≥95%", 20, lambda d: f"{d['full_pct']:.0f} %"),
    ("Temp. °C", 18, lambda d: f"{_number(d['temp_min'])}–{_number(d['temp_max'])}"),
    ("Import T1 kWh", 17, lambda d: _number(d["import_t1_kwh"], 1)),
)


def _daily_table(daily):
    st = _styles()
    rows = [[Paragraph(name, st["cell_h"]) for name, _, _ in DAY_COLUMNS]]
    rows += [[Paragraph(value(d), st["cell"]) for _, _, value in DAY_COLUMNS] for d in daily]
    t = Table(rows, colWidths=[width * mm for _, width, _ in DAY_COLUMNS], repeatRows=1)
    style = [("BACKGROUND", (0, 0), (-1, 0), CARD), ("VALIGN", (0, 0), (-1, -1), "MIDDLE"),
             ("TOPPADDING", (0, 0), (-1, -1), 1.5), ("BOTTOMPADDING", (0, 0), (-1, -1), 1.5),
             ("LEFTPADDING", (0, 0), (-1, -1), 2), ("RIGHTPADDING", (0, 0), (-1, -1), 2)]
    style += [("BACKGROUND", (0, i), (-1, i), CARD) for i in range(2, len(rows), 2)]
    t.setStyle(TableStyle(style))
    return t


def _throughput(discharged_kwh):
    if discharged_kwh is None:
        return "brak danych"
    used_pct = 100.0 * discharged_kwh / THROUGHPUT_LIMIT_KWH
    return f"{discharged_kwh / 1000.0:.2f} z {THROUGHPUT_LIMIT_KWH / 1000:.0f} MWh ({used_pct:.1f} %)"


def _battery_pages(b, soh_pct, lifetime_discharge_kwh=None):
    st = _styles()
    small, medium = Spacer(1, 1.5 * mm), Spacer(1, 4 * mm)
    return [
        PageBreak(),
        Paragraph("Bateria: użytkowanie i żywotność", st["secg"]), small,
        _kv_table([
            ("Bateria", "LiFePO4, 16 kWh, 314 Ah, 51,2 V; Deye SE-F16"),
            ("Zalecenia przyjęte w ocenie", "ładowanie do 95 A (4,9 kW), maks. 160 A (8,2 kW)"),
            ("Dni z danymi", f"{b['days']}"),
            ("Pełne cykle w okresie (rozładowanie / 16 kWh)", f"{b['cycles']:.1f}"),
            ("Cykle w przeliczeniu na rok", f"{b['cycles_per_year']:.0f}"),
            ("SOH (szacunek z cykli, nie pomiar)", "brak danych" if soh_pct is None else f"{soh_pct:.2f} %"),
            ("Energia oddana od nowości / limit z instrukcji", _throughput(lifetime_discharge_kwh)),
            ("Ładowanie: z sieci / łącznie", f"{b['charge_from_grid_kwh']:.1f} / {b['charge_kwh']:.1f} kWh"),
            ("Moc ładowania: średnia / najwyższa", f"{b['avg_charge_kw']:.1f} / {b['max_charge_kw']:.1f} kW"),
            ("Moc rozładowania: średnia / najwyższa", f"{b['avg_discharge_kw']:.1f} / {b['max_discharge_kw']:.1f} kW"),
            ("Ładowanie powyżej zaleceń (4,9 kW)", f"{b['above_recommended_pct']:.1f} % czasu ładowania"),
            ("Ładowanie powyżej maksimum (8,2 kW)", f"{b['above_limit_pct']:.2f} % czasu ładowania"),
            ("Ładowanie poniżej 10 °C", f"{b['cold_charging_pct']:.1f} % czasu ładowania"),
            ("SOC: średni / najniższy / najwyższy", f"{b['soc_avg']:.0f} / {b['soc_min']:.0f} / {b['soc_max']:.0f} %"),
            ("Temperatura: średnia / najniższa / najwyższa",
             f"{_number(b['temp_avg'], 1)} / {_number(b['temp_min'], 1)} / {_number(b['temp_max'], 1)} °C"),
        ]), medium,
        _bands_table("Moc ładowania", b["charge_bands"], "kW"), medium,
        _bands_table("Poziom naładowania", b["soc_bands"], "%"), medium,
        Paragraph("Dzień po dniu", st["sec"]), small,
        _daily_table(b["daily"]), small,
        Paragraph(
            "Dane z odczytów falownika co ok. 10 s. Udziały mocy liczone są względem czasu ładowania, "
            "a udziały SOC względem całego czasu z danymi. Najwyższe moce to pojedyncze odczyty. "
            "Prąd przeliczono z mocy przy 51,2 V. Falownik nie podaje napięć ogniw ani SOH z BMS.",
            st["foot"]),
    ]


def build_report_pdf(summary: dict, period_label: str | None = None, battery=None, soh_pct=None,
                     lifetime_discharge_kwh=None) -> bytes:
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

    story.append(Spacer(1, 4 * mm))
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
    story.append(Spacer(1, 1.5 * mm))
    eff_from = summary.get("battery_efficiency_from")
    eff_to = summary.get("battery_efficiency_to")
    dc_value = _percent(summary["battery_dc_efficiency_pct"])
    eff_value = _percent(summary["battery_efficiency_pct"])
    if eff_from and eff_to and (eff_from, eff_to) != (summary["from"], summary["to"]):
        dc_value += f" ({eff_from} – {eff_to})"
    story.append(_kv_table([
        ("Ładowanie (DC)", f"{summary['battery_charge_kwh']:.1f} kWh"),
        ("Rozładowanie (DC)", f"{summary['battery_discharge_kwh']:.1f} kWh"),
        ("Sprawność DC (pomiar)", dc_value),
        ("Sprawność AC–AC (szacunek)", eff_value),
        ("Straty magazynu", f"{summary['battery_losses_kwh']:.1f} kWh"),
        ("Z sieci do magazynu", f"{summary.get('grid_battery_charge_kwh', 0.0):.1f} kWh"),
        ("Oddane z magazynu (AC, szacunek)", f"{summary['battery_ac_kwh']:.1f} kWh"),
        ("w tym prąd kupiony wcześniej z sieci", f"{summary['battery_from_grid_kwh']:.1f} kWh"),
        ("Straty sieć→magazyn→dom", f"{summary.get('grid_battery_losses_kwh', 0.0):.1f} kWh"),
    ]))

    story.append(Spacer(1, 4 * mm))
    story.append(Paragraph("Falownik", st["sec"]))
    story.append(Spacer(1, 1.5 * mm))
    story.append(_kv_table(_inverter_rows(summary)))

    story.append(Spacer(1, 4 * mm))
    story.append(Paragraph("Sieć i koszty", st["sec"]))
    story.append(Spacer(1, 1.5 * mm))
    story.append(_kv_table([
        ("Import T1 (szczyt)", f"{summary['grid_import_t1_kwh']:.1f} kWh"),
        ("Import T2 (poza szczytem)", f"{summary['grid_import_t2_kwh']:.1f} kWh"),
        ("Koszt wg G12W", f"{summary['cost_g12w_pln']:.2f} zł"),
        ("Gdyby G11", f"{summary['cost_g11_pln']:.2f} zł"),
        ("Oszczędności względem domu bez PV (G11)", f"{summary['period_savings_pln']:.2f} zł"),
    ]))

    story.append(Spacer(1, 4 * mm))
    story.append(Paragraph("Depozyt prosumencki", st["sec"]))
    story.append(Spacer(1, 1.5 * mm))
    story.append(_kv_table([
        ("Eksport w okresie", f"{grid_exp:.1f} kWh"),
        ("Wartość wg cen TGE", f"{summary['export_value_pln']:.2f} zł"),
    ]))

    story.append(Spacer(1, 4 * mm))
    story.append(Paragraph(
        "Straty magazynu = ładowanie − rozładowanie − zmiana naładowania (DC). "
        "Straty falownika = PV + bateria (DC) − moc AC falownika; w dniach bez pomiaru "
        "szacunek ze stałych sprawności (PV 97%, ładowanie 96%, rozładowanie 92%). "
        "Zużycie domu = import − eksport + energia AC z falownika. "
        "Podział energii magazynu na pochodzącą z PV i z sieci jest szacunkiem.",
        _styles()["foot"],
    ))
    story.append(Spacer(1, 1.5 * mm))
    story.append(Paragraph(
        "Deye Monitor · raport wygenerowany automatycznie",
        _styles()["foot"],
    ))

    if battery:
        story += _battery_pages(battery, soh_pct, lifetime_discharge_kwh)
    doc.build(story)
    return buf.getvalue()