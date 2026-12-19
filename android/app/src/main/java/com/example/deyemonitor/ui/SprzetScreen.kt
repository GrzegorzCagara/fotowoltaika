package com.example.deyemonitor.ui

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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EnergySavingsLeaf
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.data.BatteryRangeResponse
import com.example.deyemonitor.data.BatteryHealthResponse
import com.example.deyemonitor.data.DiagnosticsResponse
import com.example.deyemonitor.data.LiveStatus
import com.example.deyemonitor.data.SolarStringsResponse
import com.example.deyemonitor.data.SummaryStats
import com.example.deyemonitor.data.VoltageLossDay
import com.example.deyemonitor.data.VoltagePoint
import com.example.deyemonitor.data.VoltageResponse
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val V_GOOD = 248.0
private const val V_CRIT = 253.0

@Composable
fun SprzetScreen(viewModel: MainViewModel, onAlerts: () -> Unit = {}) {
    val live by viewModel.liveStatus.collectAsState()
    val diag by viewModel.diagnostics.collectAsState()
    val range by viewModel.batteryRange.collectAsState()
    val health by viewModel.batteryHealth.collectAsState()
    val strings by viewModel.solarStrings.collectAsState()
    val voltage by viewModel.voltage.collectAsState()
    val summary by viewModel.summaryStats.collectAsState()
    val alerts by viewModel.alerts.collectAsState()

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenHeader(
            title = "Sieć i sprzęt",
            subtitle = "diagnostyka i ochrona",
            alertCount = alerts.size,
            onAlerts = onAlerts,
            live = true
        )

        val vOk = voltage?.status == "ok" || voltage?.status == "warn" || voltage?.status == "brak"
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusChip("Napięcie", vOk, Icons.Filled.Bolt, Modifier.weight(1f))
            StatusChip("Bezpiecznik", voltage?.fuseGuard?.active == false, Icons.Filled.Warning, Modifier.weight(1f))
            StatusChip("Bateria", live?.soc?.let { it > 5.0 } ?: false, Icons.Filled.EnergySavingsLeaf, Modifier.weight(1f))
        }

        VoltageCard(voltage)
        FuseAndLossesCards(voltage)
        InverterCard(summary)
        BatteryCard(live, diag, range, health)
        StringsCard(live, strings)
        DiagnostykaCard(diag)
    }
}

/* ==================== napięcie faz ==================== */

@Composable
private fun VoltageCard(v: VoltageResponse?) {
    val status = v?.status ?: "brak"
    val (pillText, pillColor, pillBg) = when (status) {
        "ok" -> Triple("Prawidłowe", EnergyColors.Good, EnergyColors.Good.copy(alpha = 0.12f))
        "warn" -> Triple("Podwyższone", EnergyColors.Warn, EnergyColors.Warn.copy(alpha = 0.12f))
        "crit" -> Triple("Za wysokie", EnergyColors.Crit, EnergyColors.Crit.copy(alpha = 0.12f))
        else -> Triple("Brak danych", Solar.Faint, Solar.Card3)
    }
    val latest = v?.latest
    val todayMax = v?.todayMax

    FwCard(title = "Napięcie faz", aside = { FwPill(pillText, pillColor, pillBg) }) {
        todayMax?.let { tm ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("Najwyższe dziś", fontSize = 12.sp, color = Solar.Faint)
                Text(
                    "maks. ${f1(tm.voltage ?: 0.0)} V · o ${tm.time}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if ((tm.voltage ?: 0.0) > V_CRIT) EnergyColors.Crit else Solar.Ink
                )
            }
        }
        if (latest != null) {
            val phases = listOf(
                "L1" to latest.l1,
                "L2" to latest.l2,
                "L3" to latest.l3
            ).mapNotNull { (lbl, v) -> if (v != null && v > 0.0) lbl to v else null }
            if (phases.isEmpty()) {
                Text("Brak odczytów napięcia — kolektor nie zwrócił danych fazowych.", fontSize = 12.5.sp, color = Solar.InkSoft)
                return@FwCard
            }
            phases.forEach { (lbl, v) ->
                MeterRow(lbl, v, "V", phaseColor(v), 225f, 265f,
                    listOf(V_GOOD.toFloat() to EnergyColors.Warn, V_CRIT.toFloat() to EnergyColors.Crit), digits = 1)
            }
            Text("≥ 248 V ograniczanie mocy · ≥ 253 V wyłączenie falownika", fontSize = 11.sp, color = Solar.Faint)
            val maxPhase = phases.maxOf { it.second }
            if (maxPhase >= V_GOOD) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Uwaga: maks. faza ${f1(maxPhase)} V — podwyższone napięcie, może ograniczyć eksport.",
                    fontSize = 11.5.sp,
                    color = EnergyColors.Warn,
                    lineHeight = 15.sp
                )
            }
            FwDivider()
            VoltageLineChart(v.series)
        } else {
            Text("Brak odczytów napięcia — kolektor nie zwrócił danych fazowych.", fontSize = 12.5.sp, color = Solar.InkSoft)
        }
    }
}

private fun phaseColor(v: Double?): Color = when {
    v == null -> Solar.Faint
    v > V_CRIT -> EnergyColors.Crit
    v >= V_GOOD -> EnergyColors.Warn
    else -> EnergyColors.Good
}

@Composable
private fun VoltageLineChart(points: List<VoltagePoint>) {
    if (points.isEmpty()) {
        Text("Brak danych do wykresu.", fontSize = 12.sp, color = Solar.InkSoft)
        return
    }
    val lo = 230.0
    val hi = 265.0
    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        val w = this.size.width
        val h = this.size.height
        val padL = 36.dp.toPx()
        val padR = 4.dp.toPx()
        val padT = 12.dp.toPx()
        val padB = 18.dp.toPx()
        val plotW = w - padL - padR
        val plotH = h - padT - padB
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

        fun yOf(v: Double): Float = (padT + ((hi - v) / (hi - lo) * plotH)).toFloat()

        listOf(230, 240, 250, 260).forEach { gv ->
            val y = yOf(gv.toDouble())
            drawLine(Solar.GridLine, Offset(padL, y), Offset(w - padR, y), strokeWidth = 1.dp.toPx())
            axisText("$gv", padL - 5.dp.toPx(), y + 3.5.dp.toPx(), faint, 8.sp.toPx(), alignRight = true)
        }

        val yCrit = yOf(V_CRIT)
        drawLine(
            EnergyColors.Crit.copy(alpha = 0.7f),
            Offset(padL, yCrit),
            Offset(w - padR, yCrit),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
        )
        axisText("253 V", w - padR, yCrit - 4.dp.toPx(), EnergyColors.Crit.toArgb(), 8.sp.toPx(), alignRight = true)

        val line = Path()
        var prev: Offset? = null
        points.forEachIndexed { i, p ->
            val valMax = p.max ?: p.avg ?: return@forEachIndexed
            val x = padL + (if (points.size > 1) i * plotW / (points.size - 1) else plotW / 2f)
            val y = yOf(valMax)
            if (prev == null) line.moveTo(x, y) else line.lineTo(x, y)
            prev = Offset(x, y)
        }
        drawPath(line, EnergyColors.Accent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))

        val n = points.size
        val tickStep = max(1, (n / 6f).toInt())
        var i = 0
        while (i < n) {
            val x = padL + i * plotW / (n - 1)
            axisText(points[i].time, x, h - padB + 13.dp.toPx(), inkSoft, 8.sp.toPx(), center = true)
            i += tickStep
        }
        if ((n - 1) % tickStep != 0) {
            val x = padL + (n - 1) * plotW / (n - 1)
            axisText(points.last().time, x, h - padB + 13.dp.toPx(), inkSoft, 8.sp.toPx(), center = true)
        }
    }
}

/* ==================== strażnik bezpiecznika + straty ==================== */

@Composable
private fun FuseAndLossesCards(v: VoltageResponse?) {
    val fg = v?.fuseGuard
    val active = fg?.active == true
    FwCard(
        title = "Strażnik bezpiecznika",
        aside = {
            FwPill(
                when {
                    active -> "AKTYWNY"
                    fg == null || fg.status == "—" -> "—"
                    fg.todayCount > 0 -> "chronił dziś"
                    else -> "bezpiecznie"
                },
                if (active) EnergyColors.Crit else EnergyColors.Good,
                (if (active) EnergyColors.Crit else EnergyColors.Good).copy(alpha = 0.12f)
            )
        }
    ) {
        Text(
            "Ogranicza eksport, gdy napięcie fazowe przekracza 253 V — chroni bezpiecznik domowy przed przeciążeniem.",
            fontSize = 12.5.sp,
            color = Solar.InkSoft,
            lineHeight = 17.sp
        )
        Spacer(Modifier.height(6.dp))
        FwStatRow("Wyłączenia eksportu dziś", "${fg?.todayCount ?: 0}×", valueColor = if (fg?.todayCount ?: 0 > 0) EnergyColors.Warn else Solar.Ink)
        FwStatRow("Ostatnie zdarzenie", fg?.lastEventTime ?: "—")
        val overMin = (v?.overvoltageSeconds ?: 0) / 60
        FwStatRow("Czas powyżej 253 V dziś", "${overMin} min", valueColor = if (overMin > 0) EnergyColors.Warn else Solar.InkSoft)
    }

    FwCard(
        title = "Straty przez 253 V",
        aside = { FwPill(v?.month?.period ?: "miesiąc", Solar.InkSoft, Solar.Card3) }
    ) {
        val m = v?.month
        val kwh = m?.sumKwh ?: v?.losses?.kwh ?: 0.0
        val pln = m?.sumPln ?: v?.losses?.pln ?: 0.0
        Row(verticalAlignment = Alignment.Bottom) {
            Text(f2(kwh), fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp, color = Solar.Ink)
            Text(" kWh", fontSize = 14.sp, color = Solar.InkSoft, modifier = Modifier.padding(bottom = 6.dp, start = 4.dp))
            Spacer(Modifier.width(10.dp))
            FwPill(
                "≈ ${f2(pln)} zł",
                EnergyColors.Warn,
                EnergyColors.Warn.copy(alpha = 0.12f)
            )
        }
        if (m != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                if (m.episodes > 0) "${m.episodes} wyłączeń w ${m.daysWithEvents} dniach ${m.period}" else "Brak epizodów powyżej 253 V w ${m.period}.",
                fontSize = 12.sp,
                color = if (m.episodes > 0) Solar.InkSoft else Solar.Faint
            )
        }
        Spacer(Modifier.height(8.dp))
        VoltageLossChart(m?.series)
        Text(
            "Szacunek: eksport, który nie trafił do sieci przez limit 253 V (do 263 V wyłączenie pełne).",
            fontSize = 11.sp,
            color = Solar.Faint,
            lineHeight = 15.sp
        )
        FwDivider()
        ReportButtonRow()
    }
}

@Composable
private fun VoltageLossChart(series: List<VoltageLossDay>?) {
    if (series == null || series.isEmpty()) {
        Text("Brak danych miesięcznych.", fontSize = 12.sp, color = Solar.InkSoft)
        return
    }
    val maxV = series.maxOfOrNull { it.kwh }?.coerceAtLeast(0.1) ?: 0.1
    val step = when {
        maxV <= 0.5 -> 0.1
        maxV <= 1.0 -> 0.2
        maxV <= 3.0 -> 0.5
        maxV <= 6.0 -> 1.0
        maxV <= 12.0 -> 2.0
        else -> 5.0
    }
    val axisMax = (ceil(maxV / step) * step).coerceAtLeast(step)
    val n = series.size

    Canvas(Modifier.fillMaxWidth().height(96.dp)) {
        val w = this.size.width
        val h = this.size.height
        val padL = 34.dp.toPx()
        val padR = 4.dp.toPx()
        val padT = 6.dp.toPx()
        val padB = 14.dp.toPx()
        val plotW = w - padL - padR
        val plotH = h - padT - padB
        val slot = plotW / n
        val barW = min(12.dp.toPx(), slot * 0.6f)
        val inkSoft = Solar.InkSoft.toArgb()
        val faint = Solar.Faint.toArgb()
        val gridC = Solar.GridLine.toArgb()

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

        val gridLines = 3
        for (i in 0 until gridLines) {
            val frac = i.toFloat() / (gridLines - 1)
            val y = padT + plotH * (1f - frac)
            val v = axisMax * frac
            drawLine(
                Color(gridC),
                Offset(padL, y),
                Offset(w - padR, y),
                strokeWidth = 1.dp.toPx()
            )
            axisText(axisVal(v), padL - 6.dp.toPx(), y + 3.5.dp.toPx(), if (i == gridLines - 1) faint else inkSoft, 8.sp.toPx(), alignRight = true)
        }

        series.forEachIndexed { i, day ->
            val x = padL + slot * i + (slot - barW) / 2f
            val top = padT + plotH - ((day.kwh / axisMax) * plotH).toFloat()
            if (day.kwh > 0.001) {
                val r = barW / 2f
                val p = Path().apply {
                    moveTo(x, padT + plotH)
                    lineTo(x, top + r)
                    quadraticBezierTo(x, top, x + r, top)
                    lineTo(x + barW - r, top)
                    quadraticBezierTo(x + barW, top, x + barW, top + r)
                    lineTo(x + barW, padT + plotH)
                    close()
                }
                drawPath(p, EnergyColors.Warn)
            } else {
                drawLine(
                    EnergyColors.Warn.copy(alpha = 0.3f),
                    Offset(x + barW / 2f, padT + plotH),
                    Offset(x + barW / 2f, padT + plotH - 2.dp.toPx()),
                    strokeWidth = barW
                )
            }
        }

        val tickStep = max(1, ceil(n / 9f).toInt())
        var i = 0
        while (i < n) {
            val d = series[i].date.takeLast(2).toIntOrNull() ?: series[i].date.takeLast(2)
            axisText("$d", padL + slot * i + slot / 2f, h - padB + 12.dp.toPx(), inkSoft, 8.sp.toPx(), center = true)
            i += tickStep
        }
        if ((n - 1) % tickStep != 0) {
            val d = series.last().date.takeLast(2).toIntOrNull() ?: series.last().date.takeLast(2)
            axisText("$d", padL + slot * (n - 1) + slot / 2f, h - padB + 12.dp.toPx(), inkSoft, 8.sp.toPx(), center = true)
        }
    }
}

private fun axisVal(v: Double): String =
    if (v >= 10.0) String.format("%.0f", v) else String.format("%.1f", v)

@Composable
private fun ReportButtonRow() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(EnergyColors.Accent)
            .clickable { }
            .padding(vertical = 12.dp)
    ) {
        Icon(Icons.Filled.PictureAsPdf, null, tint = Color.Black, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text("Raport reklamacyjny dla operatora", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.Black)
    }
}

/* ==================== status ==================== */

@Composable
private fun StatusChip(label: String, online: Boolean, icon: ImageVector, modifier: Modifier = Modifier) {
    val c = if (online) EnergyColors.Good else EnergyColors.Crit
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Solar.Card2)
            .padding(vertical = 10.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c))
        Spacer(Modifier.size(6.dp))
        Icon(icon, null, tint = Solar.InkSoft, modifier = Modifier.size(14.dp))
        Spacer(Modifier.size(4.dp))
        Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Solar.InkSoft)
    }
}

@Composable
private fun InverterCard(s: SummaryStats?) {
    val hasData = (s?.inverterMetricsAvailable == true) && (s.inverterInputKwh > 0.001)
    val eff = if (hasData) s!!.inverterEfficiencyPct.coerceIn(0.0, 100.0) else 0.0
    val input = if (hasData) s!!.inverterInputKwh else 0.0
    val losses = if (hasData) s!!.inverterLossesKwh else 0.0
    val period = if (s != null) "${shortDate(s.from)}\u2013${shortDate(s.to)}" else "\u2014"

    FwCard(
        title = "Falownik",
        aside = {
            FwPill(
                if (hasData) "Sprawny" else "Brak danych",
                if (hasData) EnergyColors.Good else Solar.Faint,
                (if (hasData) EnergyColors.Good else Solar.Faint).copy(alpha = 0.12f)
            )
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            FwGauge(
                value = (eff / 100.0).toFloat(),
                size = 96.dp,
                strokeWidth = 10.dp,
                colors = listOf(EnergyColors.Accent),
                center = {
                    Text(if (hasData) "${eff.roundToInt()}%" else "—", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
                }
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniRow("Straty", if (hasData) "${f1(losses)} kWh" else "—", EnergyColors.Warn)
                MiniRow("Przetworzono", if (hasData) "${f1(input)} kWh" else "—", EnergyColors.Accent)
                MiniRow("Okres", period, Solar.InkSoft)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (hasData)
                "Bilans zacisków falownika (MPPT, ładowarka, DC/AC, pobór jałowy). Straty wewnętrzne baterii liczone osobno."
            else
                "Bilans falownika niedostępny: rejestr 653 (zużycie domu) jest wyliczany z PV + baterii + sieci, więc nie mierzy strat konwersji. Straty magazynu liczone osobno.",
            fontSize = 12.sp,
            color = Solar.Faint,
            lineHeight = 16.sp
        )
    }
}

private fun shortDate(iso: String): String = runCatching {
    val d = LocalDate.parse(iso)
    "${d.dayOfMonth}.${d.monthValue}"
}.getOrDefault(iso)

@Composable
private fun BatteryCard(
    live: LiveStatus?,
    diag: DiagnosticsResponse?,
    range: BatteryRangeResponse?,
    health: BatteryHealthResponse?
) {
    val soc = live?.soc ?: 0.0
    val soh = health?.estimatedSohPercent ?: diag?.estimatedSoh ?: 0.0
    val cycles = health?.actualCycles ?: diag?.estimatedCycles ?: 0.0
    val temp = live?.batteryTemp ?: diag?.batteryTemp ?: 0.0
    val healthy = soh >= 90.0

    FwCard(
        title = "Bateria",
        aside = {
            FwPill(
                if (healthy) "Zdrowa" else "Zużyta",
                if (healthy) EnergyColors.Good else EnergyColors.Warn,
                (if (healthy) EnergyColors.Good else EnergyColors.Warn).copy(alpha = 0.12f)
            )
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            FwDonut(
                segs = listOf((soh / 100.0).toFloat() to EnergyColors.Batt),
                center = "${soh.roundToInt()}%",
                sub = "SOH",
                size = 108.dp,
                strokeWidth = 11.dp
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniRow("Cykle", "${cycles.roundToInt()}", EnergyColors.Accent)
                MiniRow("Temp. ogniw", "${f1(temp)} °C", EnergyColors.Warn)
                MiniRow("Pojemność", "${f1(range?.usableCapacityKwh ?: 0.0)} kWh", EnergyColors.Batt)
                MiniRow("Do pełna z PV", "${f1(range?.solarHoursToFull ?: 0.0)} h", EnergyColors.Solar)
            }
        }
        FwDivider()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("SOC", fontSize = 12.sp, color = Solar.Faint, fontWeight = FontWeight.Medium)
            ThinBar(soc.toFloat() / 100f, EnergyColors.Batt, Modifier.weight(1f), height = 8.dp)
            Text("${soc.roundToInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TemperatureCell("Bateria", "${f1(temp)} °C", Icons.Filled.Thermostat)
            TemperatureCell("Falownik", "${f1(live?.inverterTemp ?: diag?.inverterTemp ?: 0.0)} °C", Icons.Filled.Speed)
            TemperatureCell("Taryfa", live?.tariffZone ?: "—", Icons.Filled.Bolt)
        }
        health?.let { h ->
            FwDivider()
            val harsh = h.harsh
            val parts = buildList {
                if (harsh != null) {
                    if (harsh.lowTempMin > 1) add("zimno <12°C: ${mins(harsh.lowTempMin)}")
                    if (harsh.highTempMin > 1) add("gorąco >40°C: ${mins(harsh.highTempMin)}")
                    if (harsh.chargeColdMin > 1) add("ładowanie <10°C: ${mins(harsh.chargeColdMin)}")
                    if (harsh.highCrateMin > 1) add(">0.8C: ${mins(harsh.highCrateMin)}")
                }
                add("łączne rozładowanie ${f1(h.totalDischargedKwh)} kWh · cykle ważone ${f1(h.weightedCycles)}")
            }
            Text(
                parts.joinToString(" · "),
                fontSize = 11.5.sp,
                color = if (harsh != null && (harsh.lowTempMin > 1 || harsh.highTempMin > 1 || harsh.chargeColdMin > 1 || harsh.highCrateMin > 1)) EnergyColors.Warn else Solar.Faint,
                lineHeight = 15.sp
            )
        }
    }
}

private fun mins(v: Double): String {
    val m = v.roundToInt()
    return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
}

@Composable
private fun MiniRow(label: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 11.sp, color = Solar.Faint, modifier = Modifier.width(102.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun TemperatureCell(label: String, value: String, icon: ImageVector) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = Solar.InkSoft, modifier = Modifier.size(16.dp))
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink, modifier = Modifier.padding(top = 3.dp))
        Text(label, fontSize = 10.5.sp, color = Solar.Faint)
    }
}

@Composable
private fun StringsCard(live: LiveStatus?, strings: SolarStringsResponse?) {
    val pv1 = live?.pv1Power ?: 0.0
    val pv2 = live?.pv2Power ?: 0.0
    val totalLive = max(1.0, pv1 + pv2)
    FwCard(title = "Łańcuchy PV") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Filled.EnergySavingsLeaf, null, tint = EnergyColors.Solar, modifier = Modifier.size(13.dp))
            Text("${f1(pv1 + pv2)} kW teraz", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink)
        }
        Spacer(Modifier.height(10.dp))
        HBar("PV1", "${f1(pv1)} kW", EnergyColors.Solar, (pv1 / totalLive).toFloat())
        Spacer(Modifier.height(8.dp))
        HBar("PV2", "${f1(pv2)} kW", EnergyColors.West, (pv2 / totalLive).toFloat())
        FwDivider()
        strings?.let { srt ->
            if (srt.totalKwh > 0) {
                Text(
                    "Rozkład w okresie: PV1 ${srt.pv1Pct.roundToInt()}% · PV2 ${srt.pv2Pct.roundToInt()}%",
                    fontSize = 12.sp,
                    color = Solar.Faint
                )
            }
        }
    }
}

@Composable
private fun DiagnostykaCard(diag: DiagnosticsResponse?) {
    FwCard(title = "Diagnostyka") {
        if (diag == null) {
            Text("Brak danych diagnostycznych.", fontSize = 12.5.sp, color = Solar.InkSoft)
            return@FwCard
        }
        if (diag.warnings.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.EnergySavingsLeaf, null, tint = EnergyColors.Good, modifier = Modifier.size(18.dp))
                Text("Brak ostrzeżeń — system działa poprawnie.", fontSize = 13.sp, color = Solar.InkSoft)
            }
        } else {
            diag.warnings.forEach { w ->
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Warning, null, tint = EnergyColors.Warn, modifier = Modifier.size(16.dp))
                    Text(w, fontSize = 13.sp, color = Solar.InkSoft)
                }
            }
        }
    }
}

private fun f1(v: Double) = String.format("%.1f", v)
private fun f2(v: Double) = String.format("%.2f", v).replace('.', ',')