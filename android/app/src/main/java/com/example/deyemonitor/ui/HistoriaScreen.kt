package com.example.deyemonitor.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import com.example.deyemonitor.data.ApiService
import com.example.deyemonitor.data.EnergySalesResponse
import com.example.deyemonitor.data.SolarStringDay
import com.example.deyemonitor.data.SalesPeriod
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class RangeOption(val label: String, val from: String, val to: String)

private val MONTHS = arrayOf(
    "styczeń", "luty", "marzec", "kwiecień", "maj", "czerwiec",
    "lipiec", "sierpień", "wrzesień", "październik", "listopad", "grudzień"
)

@Composable
fun HistoriaScreen(viewModel: MainViewModel, onAlerts: () -> Unit = {}) {
    val summary by viewModel.summaryStats.collectAsState()
    val strings by viewModel.solarStrings.collectAsState()
    val sales by viewModel.energySales.collectAsState()
    val alerts by viewModel.alerts.collectAsState()

    var selIdx by remember { mutableStateOf(1) }
    val now = LocalDate.now()
    var selectedYear by remember { mutableStateOf(now.year) }
    var selectedMonth by remember { mutableStateOf(now.monthValue) }
    var showMonthPicker by remember { mutableStateOf(false) }
    var showYearPicker by remember { mutableStateOf(false) }

    val ranges = remember(selIdx, selectedYear, selectedMonth, now) {
        val today = now.toString()
        val dayStart = today
        val monthStart = LocalDate.of(selectedYear, selectedMonth, 1).toString()
        val monthEnd = LocalDate.of(selectedYear, selectedMonth, 1)
            .withDayOfMonth(LocalDate.of(selectedYear, selectedMonth, 1).lengthOfMonth())
            .toString()
        val yearStart = LocalDate.of(selectedYear, 1, 1).toString()
        val yearEnd = LocalDate.of(selectedYear, 12, 31).toString()
        listOf(
            RangeOption("Dzień", dayStart, today),
            RangeOption("Miesiąc", monthStart, if (selectedYear == now.year && selectedMonth == now.monthValue) today else monthEnd),
            RangeOption("Rok", yearStart, if (selectedYear == now.year) today else yearEnd),
            RangeOption("Całość", "2000-01-01", today)
        )
    }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenHeader(
            title = "Historia",
            subtitle = "statystyki i bilans",
            alertCount = alerts.size,
            onAlerts = onAlerts,
            live = false
        )

        FwSegmented(
            options = ranges.map { it.label },
            selected = selIdx,
            onSelect = { i ->
                if (i == selIdx) {
                    if (i == 1) showMonthPicker = true else if (i == 2) showYearPicker = true
                    return@FwSegmented
                }
                selIdx = i
                if (i == 1) showMonthPicker = true else if (i == 2) showYearPicker = true
                val r = ranges[i]
                viewModel.loadSummaryStats(r.from, r.to)
                viewModel.loadSolarStrings(r.from, r.to)
            }
        )

        val canPickPeriod = selIdx == 1 || selIdx == 2
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .then(
                    if (canPickPeriod) Modifier.clickable {
                        if (selIdx == 1) showMonthPicker = true else showYearPicker = true
                    } else Modifier
                )
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            Text(
                periodLabel(ranges[selIdx]),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Solar.InkSoft
            )
            if (canPickPeriod) {
                Icon(
                    Icons.Filled.ArrowDropDown,
                    contentDescription = "Zmień okres",
                    tint = Solar.InkSoft,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        summary?.let { s ->
            val importTot = s.gridImportT1Kwh + s.gridImportT2Kwh
            val house = s.houseConsumptionKwh

            ProdukcjaCard(s.pvKwh, strings)
            if (house > 0.001) SkadDomCard(s)
            WskaznikiCard(s, ranges[selIdx].label)

            val selPeriod = when (selIdx) {
                0 -> sales?.today
                1 -> sales?.month
                2 -> sales?.year
                else -> sales?.total
            }
            PieniadzeCard(s)
            DepositCard(selPeriod, sales, ranges[selIdx].label, ranges[selIdx].from, ranges[selIdx].to)
        }

        if (showMonthPicker) {
            MonthYearPickerDialog(
                initialYear = selectedYear,
                initialMonth = selectedMonth,
                onDismiss = { showMonthPicker = false },
                onConfirm = { y, m ->
                    selectedYear = y
                    selectedMonth = m
                    showMonthPicker = false
                    selIdx = 1
                    val start = LocalDate.of(y, m, 1)
                    val cur = LocalDate.now()
                    val to = if (y == cur.year && m == cur.monthValue) cur.toString()
                    else start.withDayOfMonth(start.lengthOfMonth()).toString()
                    viewModel.loadSummaryStats(start.toString(), to)
                    viewModel.loadSolarStrings(start.toString(), to)
                }
            )
        }

        if (showYearPicker) {
            YearPickerDialog(
                initialYear = selectedYear,
                onDismiss = { showYearPicker = false },
                onConfirm = { y ->
                    selectedYear = y
                    showYearPicker = false
                    selIdx = 2
                    val cur = LocalDate.now()
                    val to = if (y == cur.year) cur.toString() else "$y-12-31"
                    viewModel.loadSummaryStats("$y-01-01", to)
                    viewModel.loadSolarStrings("$y-01-01", to)
                }
            )
        }
    }
}

private fun periodLabel(range: RangeOption): String {
    return when (range.label) {
        "Dzień" -> range.from.takeLast(5).replace('-', '.')
        "Miesiąc" -> {
            val d = LocalDate.parse(range.from)
            "${MONTHS[d.monthValue - 1]} ${d.year}"
        }
        "Rok" -> range.from.take(4)
        else -> "od 2000 r."
    }
}

/* ==================== produkcja ==================== */

@Composable
private fun ProdukcjaCard(totalKwh: Double, strings: com.example.deyemonitor.data.SolarStringsResponse?) {
    FwCard(
        title = "Produkcja",
        aside = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Filled.WbSunny, null, tint = EnergyColors.Solar, modifier = Modifier.size(14.dp))
                Text("PV 12 kW", fontSize = 12.sp, color = Solar.InkSoft)
            }
        }
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(f1(totalKwh), fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.2).sp, color = Solar.Ink)
            Text(" kWh", fontSize = 14.sp, color = Solar.InkSoft, modifier = Modifier.padding(bottom = 6.dp, start = 4.dp))
        }
        strings?.let { srt ->
            if (srt.series.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                ProductionStackedChart(srt.series)
                Spacer(Modifier.height(8.dp))
                val p1 = if (srt.totalKwh > 0) (srt.pv1Kwh / srt.totalKwh * 100.0).roundToInt() else 0
                val p2 = if (srt.totalKwh > 0) (srt.pv2Kwh / srt.totalKwh * 100.0).roundToInt() else 0
                LegendRowWire("Południe", srt.pv1Kwh, p1, EnergyColors.Solar)
                LegendRowWire("Zachód", srt.pv2Kwh, p2, EnergyColors.West)
            }
        }
    }
}

@Composable
private fun LegendRowWire(label: String, kwh: Double, pct: Int, color: Color) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
            Text(label, fontSize = 12.5.sp, color = Solar.InkSoft)
            Text("${f1(kwh)} kWh", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink)
        }
        Text("$pct%", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun ProductionStackedChart(series: List<SolarStringDay>) {
    if (series.isEmpty()) return
    val totals = series.map { it.pv1Kwh + it.pv2Kwh }
    val rawMax = totals.maxOrNull()?.coerceAtLeast(0.1) ?: 0.1
    val step = when {
        rawMax <= 2.0 -> 0.5
        rawMax <= 5.0 -> 1.0
        rawMax <= 10.0 -> 2.0
        rawMax <= 20.0 -> 5.0
        rawMax <= 50.0 -> 10.0
        else -> 20.0
    }
    val axisMax = (ceil(rawMax / step) * step).coerceAtLeast(step)
    val n = series.size

    Canvas(Modifier.fillMaxWidth().height(160.dp)) {
        val w = this.size.width
        val h = this.size.height
        val padL = 36.dp.toPx()
        val padR = 4.dp.toPx()
        val padT = 14.dp.toPx()
        val padB = 18.dp.toPx()
        val plotW = w - padL - padR
        val plotH = h - padT - padB
        val slot = plotW / n
        val barW = max(2.dp.toPx(), min(18.dp.toPx(), slot * 0.62f))
        val inkSoft = Solar.InkSoft.toArgb()
        val faint = Solar.Faint.toArgb()

        val tp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        fun axisText(s: String, x: Float, baseline: Float, color: Int, size: Float, alignRight: Boolean = false, center: Boolean = false) {
            tp.color = color
            tp.textSize = size
            val tw = tp.measureText(s)
            val sx = when {
                alignRight -> x - tw
                center -> x - tw / 2f
                else -> x
            }
            drawContext.canvas.nativeCanvas.drawText(s, sx, baseline, tp)
        }

        val gridLines = 4
        for (i in 0 until gridLines) {
            val frac = i.toFloat() / (gridLines - 1)
            val y = padT + plotH * (1f - frac)
            drawLine(
                Solar.GridLine,
                Offset(padL, y),
                Offset(w - padR, y),
                strokeWidth = 1.dp.toPx()
            )
            axisText(trimKw(axisMax * frac), padL - 5.dp.toPx(), y + 3.5.dp.toPx(), if (i == gridLines - 1) faint else inkSoft, 9.sp.toPx(), alignRight = true)
        }
        axisText("kWh", padL - 5.dp.toPx(), padT + 10.dp.toPx(), faint, 9.sp.toPx(), alignRight = true)

        series.forEachIndexed { i, day ->
            val x = padL + slot * i + (slot - barW) / 2f
            val yBase = padT + plotH
            val h1 = ((day.pv1Kwh / axisMax) * plotH).toFloat()
            val h2 = ((day.pv2Kwh / axisMax) * plotH).toFloat()
            if (h1 > 0f) {
                drawRect(EnergyColors.Solar, Offset(x, yBase - h1), Size(barW, h1))
            }
            if (h2 > 0f) {
                val top = yBase - h1 - h2
                val r = barW / 2f
                val p = Path().apply {
                    moveTo(x, top + h2)
                    lineTo(x, top + r)
                    quadraticBezierTo(x, top, x + r, top)
                    lineTo(x + barW - r, top)
                    quadraticBezierTo(x + barW, top, x + barW, top + r)
                    lineTo(x + barW, top + h2)
                    close()
                }
                drawPath(p, EnergyColors.West)
            }
        }

        val tickStep = max(1, ceil(n / 8f).toInt())
        var i = 0
        while (i < n) {
            val day = series[i].date.takeLast(2).toIntOrNull() ?: series[i].date.takeLast(2)
            axisText("$day", padL + slot * i + slot / 2f, h - padB + 13.dp.toPx(), inkSoft, 9.sp.toPx(), center = true)
            i += tickStep
        }
        if ((n - 1) % tickStep != 0) {
            val day = series.last().date.takeLast(2).toIntOrNull() ?: series.last().date.takeLast(2)
            axisText("$day", padL + slot * (n - 1) + slot / 2f, h - padB + 13.dp.toPx(), inkSoft, 9.sp.toPx(), center = true)
        }
    }
}

/* ==================== skąd dom brał energię ==================== */

@Composable
private fun SkadDomCard(s: com.example.deyemonitor.data.SummaryStats) {
    val importTot = s.gridImportT1Kwh + s.gridImportT2Kwh
    val sun = (s.houseConsumptionKwh - importTot - s.batteryDischargeKwh).coerceAtLeast(0.0)
    val batt = s.batteryDischargeKwh.coerceAtLeast(0.0)
    val grid = importTot.coerceAtLeast(0.0)
    val house = s.houseConsumptionKwh

    FwCard(
        title = "Skąd dom brał energię",
        aside = {
            Text("${f1(house)} kWh zużycia", fontSize = 12.sp, color = Solar.InkSoft)
        }
    ) {
        StackedBarPct(
            segments = listOf(
                sun.toFloat() to EnergyColors.Solar,
                batt.toFloat() to EnergyColors.Batt,
                grid.toFloat() to EnergyColors.Grid
            ),
            total = house
        )
        Spacer(Modifier.height(6.dp))
        LegendRowWire("Słońce", sun, pctOf(sun, house), EnergyColors.Solar)
        LegendRowWire("Bateria", batt, pctOf(batt, house), EnergyColors.Batt)
        LegendRowWire("Sieć", grid, pctOf(grid, house), EnergyColors.Grid)
    }
}

@Composable
private fun StackedBarPct(segments: List<Pair<Float, Color>>, total: Double) {
    val sum = segments.sumOf { it.first.toDouble() }
    Row(
        Modifier
            .fillMaxWidth()
            .height(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Solar.Card3)
    ) {
        if (sum <= 0.0) return@Row
        segments.forEach { (v, c) ->
            if (v > 0f) {
                val f = (v.toDouble() / sum).coerceIn(0.0, 1.0).toFloat()
                val pct = pctOf(v.toDouble(), total)
                Box(
                    Modifier
                        .weight(f)
                        .height(24.dp)
                        .background(c),
                    contentAlignment = Alignment.Center
                ) {
                    if (f > 0.06f) {
                        Text("${pct}%", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }
            }
        }
    }
}

private fun pctOf(v: Double, total: Double): Int =
    if (total > 0) (v / total * 100.0).roundToInt() else 0

/* ==================== wskaźniki ==================== */

@Composable
private fun WskaznikiCard(s: com.example.deyemonitor.data.SummaryStats, periodLabel: String) {
    val importTot = s.gridImportT1Kwh + s.gridImportT2Kwh
    val house = s.houseConsumptionKwh
    val selfSuff = if (house > 0) ((house - importTot) / house * 100.0).coerceIn(0.0, 100.0) else 0.0
    val autoCons = if (s.pvKwh > 0) ((s.pvKwh - s.gridExportKwh) / s.pvKwh * 100.0).coerceIn(0.0, 100.0) else 0.0
    val eff = s.batteryEfficiencyPct.coerceIn(0.0, 100.0)

    FwCard(
        title = "Wskaźniki",
        aside = { FwPill(periodLabel.lowercase(), Solar.InkSoft, Solar.Card3) }
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            GaugeCell("Samowystarcz.", "dom bez sieci", selfSuff, EnergyColors.Accent)
            GaugeCell("Autokonsumpcja", "PV na żywo", autoCons, EnergyColors.Solar)
            GaugeCell("Sprawność", "AC→AC", eff, EnergyColors.Batt)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Magazyn: naładowano ${f1(s.batteryChargeKwh)} kWh · oddano ${f1(s.batteryDischargeKwh)} kWh · straty ${f1(s.batteryLossesKwh)} kWh",
            fontSize = 12.sp,
            color = Solar.Faint,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun GaugeCell(label: String, sub: String, pct: Double, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FwGauge(
            value = (pct / 100.0).toFloat(),
            size = 84.dp,
            strokeWidth = 9.dp,
            colors = listOf(color),
            center = {
                Text("${pct.roundToInt()}%", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
            }
        )
        Spacer(Modifier.height(7.dp))
        Text(label, fontSize = 10.5.sp, color = Solar.InkSoft, fontWeight = FontWeight.Medium)
        Text(sub, fontSize = 9.5.sp, color = Solar.Faint)
    }
}

/* ==================== pieniądze ==================== */

@Composable
private fun PieniadzeCard(s: com.example.deyemonitor.data.SummaryStats) {
    val savings = s.costG11Pln - s.costG12wPln
    val periodStart = LocalDate.parse(s.from)
    val pct = if (s.costG11Pln > 0.01) (savings / s.costG11Pln * 100.0) else 0.0
    val t1 = s.gridImportT1Kwh
    val t2 = s.gridImportT2Kwh
    val tTot = t1 + t2
    val maxCost = max(s.costG11Pln.coerceAtLeast(0.01), s.costG12wPln.coerceAtLeast(0.01))

    FwCard(title = "Rachunek za import: G12 vs G11") {
        Text(
            if (savings >= 0) "Oszczędzasz na taryfie G12" else "G12 wychodzi drożej niż G11",
            fontSize = 12.5.sp,
            color = Solar.InkSoft
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "${f2(absOf(savings))}",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1).sp,
                color = if (savings >= 0) EnergyColors.Good else Solar.Ink
            )
            Text(" zł", fontSize = 14.sp, color = Solar.InkSoft, modifier = Modifier.padding(bottom = 6.dp, start = 4.dp))
        }
        Spacer(Modifier.height(8.dp))
        FwPill(
            if (savings >= 0) "G12 −${f1(pct)}%" else "G12 +${f1(absOf(pct))}%",
            if (savings >= 0) EnergyColors.Good else EnergyColors.Warn,
            (if (savings >= 0) EnergyColors.Good else EnergyColors.Warn).copy(alpha = 0.12f)
        )

        Spacer(Modifier.height(12.dp))
        HBar("G12 (Ty)", "${f2(s.costG12wPln)} zł", EnergyColors.T1, (s.costG12wPln / maxCost).toFloat())
        Spacer(Modifier.height(8.dp))
        HBar("G11", "${f2(s.costG11Pln)} zł", Solar.InkSoft.copy(alpha = 0.6f), (s.costG11Pln / maxCost).toFloat())

        FwDivider()

        Text("Import ${f1(tTot)} kWh wg strefy (G12)", fontSize = 12.5.sp, color = Solar.InkSoft)
        Spacer(Modifier.height(6.dp))
        FwStackedBar(
            segments = listOf(
                t1.toFloat() to EnergyColors.T1,
                t2.toFloat() to EnergyColors.T2
            ),
            height = 14.dp,
            corner = 7.dp
        )
        if (tTot > 0.001) {
            Spacer(Modifier.height(8.dp))
            TariffLegend("T1 dzień · ${f1(t1)} kWh · ${f2(t1 * TARIFF_G12W_T1)} zł", EnergyColors.T1)
            TariffLegend("${t2Legend(periodStart)} · ${f1(t2)} kWh · ${f2(t2 * TARIFF_G12W_T2)} zł", EnergyColors.T2)
        } else {
            Spacer(Modifier.height(4.dp))
            Text("W tym okresie nie pobierano energii z sieci.", fontSize = 12.sp, color = Solar.InkSoft)
        }
        FwDivider()
        FwStatRow(
            "Eksport (do depozytu)",
            "${f1(s.gridExportKwh)} kWh",
            valueColor = EnergyColors.Grid,
            icon = { Icon(Icons.Filled.ShowChart, null, tint = EnergyColors.Grid, modifier = Modifier.size(16.dp)) }
        )
    }
}

@Composable
private fun TariffLegend(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        Text(text, fontSize = 12.5.sp, color = Solar.InkSoft)
    }
}

/* ==================== depozyt prosumencki ==================== */

@Composable
private fun DepositCard(
    period: SalesPeriod?,
    sales: EnergySalesResponse?,
    periodLabel: String,
    reportFrom: String,
    reportTo: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = remember { ApiService.create() }
    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val resp = api.getReportPdf(reportFrom, reportTo)
                if (!resp.isSuccessful) {
                    Toast.makeText(context, "Błąd pobierania raportu (${resp.code()})", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val body = resp.body() ?: return@launch
                withContext(Dispatchers.IO) {
                    body.byteStream().use { input ->
                        context.contentResolver.openOutputStream(uri)?.use { input.copyTo(it) }
                    }
                }
                Toast.makeText(context, "Raport PDF zapisany", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Błąd: ${e.message ?: "nieznany"}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    FwCard(
        title = "Depozyt prosumencki",
        aside = { FwPill(periodLabel.lowercase(), Solar.InkSoft, Solar.Card3) }
    ) {
        if (period == null) {
            Text("Brak danych o eksporcie.", fontSize = 12.5.sp, color = Solar.InkSoft)
            return@FwCard
        }
        Text("kWh Eksport", fontSize = 11.sp, color = Solar.Faint)
        Text("${f2(period.kwh)}", fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp, color = Solar.Ink)
        Text(" wartość wg RCE: ${f2(period.pln)} zł", fontSize = 12.sp, color = Solar.Faint, modifier = Modifier.padding(top = 2.dp))
        FwDivider()
        val avgC = if (period.kwh > 0.01) period.pln / period.kwh else 0.0
        val saldo = sales?.year?.pln ?: period.pln
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            KVCell("Eksport", "${f2(period.kwh)} kWh", Modifier.weight(1f))
            KVCell("Wartość (RCE)", "${f2(period.pln)} zł", Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            KVCell("Śr. cena sprzedaży", "${f2(avgC)} zł/kWh", Modifier.weight(1f))
            KVCell("Saldo (rok)", "${f2(saldo)} zł", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionButton(
                "Raport PDF", Icons.Filled.PictureAsPdf, primary = true,
                modifier = Modifier.weight(1f),
                onClick = { pdfLauncher.launch("Raport_${reportFrom}_$reportTo.pdf") }
            )
            ActionButton("Telegram", Icons.Filled.Send, primary = false, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun KVCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, fontSize = 11.sp, color = Solar.Faint)
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun ActionButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    val bg = if (primary) EnergyColors.Accent else Solar.Card2
    val fg = if (primary) Color.Black else Solar.Ink
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(vertical = 12.dp, horizontal = 12.dp)
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(7.dp))
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg)
    }
}

private fun absOf(v: Double) = if (v < 0) -v else v

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MonthYearPickerDialog(
    initialYear: Int,
    initialMonth: Int,
    onDismiss: () -> Unit,
    onConfirm: (year: Int, month: Int) -> Unit
) {
    var year by remember { mutableStateOf(initialYear) }
    var month by remember { mutableStateOf(initialMonth) }
    val years = remember { (initialYear - 5)..(initialYear + 1) }
    val months = MONTHS

    var yearExpanded by remember { mutableStateOf(false) }
    var monthExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wybierz miesiąc i rok") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExposedDropdownMenuBox(
                    expanded = monthExpanded,
                    onExpandedChange = { monthExpanded = !monthExpanded }
                ) {
                    OutlinedTextField(
                        readOnly = true,
                        value = months[month - 1],
                        onValueChange = {},
                        label = { Text("Miesiąc") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = monthExpanded) },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = monthExpanded,
                        onDismissRequest = { monthExpanded = false }
                    ) {
                        months.forEachIndexed { index, label ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    month = index + 1
                                    monthExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = yearExpanded,
                    onExpandedChange = { yearExpanded = !yearExpanded }
                ) {
                    OutlinedTextField(
                        readOnly = true,
                        value = year.toString(),
                        onValueChange = {},
                        label = { Text("Rok") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = yearExpanded) },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = yearExpanded,
                        onDismissRequest = { yearExpanded = false }
                    ) {
                        years.forEach { y ->
                            DropdownMenuItem(
                                text = { Text(y.toString()) },
                                onClick = {
                                    year = y
                                    yearExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(year, month) }) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Anuluj")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun YearPickerDialog(
    initialYear: Int,
    onDismiss: () -> Unit,
    onConfirm: (year: Int) -> Unit
) {
    var year by remember { mutableStateOf(initialYear) }
    val years = remember { (initialYear - 10)..(initialYear + 1) }
    var yearExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wybierz rok") },
        text = {
            ExposedDropdownMenuBox(
                expanded = yearExpanded,
                onExpandedChange = { yearExpanded = !yearExpanded }
            ) {
                OutlinedTextField(
                    readOnly = true,
                    value = year.toString(),
                    onValueChange = {},
                    label = { Text("Rok") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = yearExpanded) },
                    modifier = Modifier
                        .menuAnchor()
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = yearExpanded,
                    onDismissRequest = { yearExpanded = false }
                ) {
                    years.forEach { y ->
                        DropdownMenuItem(
                            text = { Text(y.toString()) },
                            onClick = {
                                year = y
                                yearExpanded = false
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(year) }) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Anuluj")
            }
        }
    )
}

private fun trimKw(v: Double): String = if (v >= 10.0) String.format("%.0f", v) else String.format("%.1f", v)
private fun f1(v: Double) = String.format("%.1f", v).replace('.', ',')
private fun f2(v: Double) = String.format("%.2f", v).replace('.', ',')