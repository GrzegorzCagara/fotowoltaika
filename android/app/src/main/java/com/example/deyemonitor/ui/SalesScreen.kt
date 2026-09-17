package com.example.deyemonitor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.data.EnergySalesResponse
import com.example.deyemonitor.data.HourPrice
import com.example.deyemonitor.data.PriceAlert
import com.example.deyemonitor.data.SalesDayItem
import com.example.deyemonitor.data.SalesPeriod
import com.example.deyemonitor.ui.theme.Solar
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

private const val LOW_PRICE = 0.25

@Composable
fun SalesScreen(viewModel: MainViewModel) {
    val sales by viewModel.energySales.collectAsState()
    val loading by viewModel.salesLoading.collectAsState()
    val error by viewModel.salesError.collectAsState()

    FwScreen {
        FwTitle("Sprzedaż energii", "Ceny TGE RDN • Zarobki z eksportu")

        when {
            sales != null -> {
                val s = sales!!
                s.alerts.forEach { PriceAlertCard(it) }
                PriceChartCard(s.prices)
                SummaryCard(s)
                DailyRevenueCard(s.daily)
                SourceNoteCard(s.source)
            }
            loading -> LoadingCard(height = 170.dp)
            error != null -> FwCard(title = "Sprzedaż energii") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Nie udało się pobrać danych sprzedaży energii." +
                            (if (error != null) "\n${error}" else ""),
                        fontSize = 13.sp,
                        color = Solar.InkSoft
                    )
                    androidx.compose.material3.Button(
                        onClick = { viewModel.loadEnergySales() }
                    ) {
                        Text("Spróbuj ponownie")
                    }
                }
            }
        }
    }
}

@Composable
private fun PriceAlertCard(alert: PriceAlert) {
    val tint = if (alert.negative) Solar.Red else Solar.Orange
    val bg = if (alert.negative) Color(0xFFFEE2E2) else Color(0xFFFFF8E1)
    FwCard(
        containerColor = bg,
        title = if (alert.negative) "Ceny ujemne na giełdzie" else "Bardzo niskie ceny na giełdzie",
        titleColor = tint,
        headline = {
            FwPill(alert.label, tint, tint.copy(alpha = 0.10f))
        }
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(Icons.Filled.Warning, tint, size = 38.dp)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    alert.message,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = tint
                )
                FwPill(
                    "min ${f3(alert.minPrice)} zł/kWh",
                    tint,
                    tint.copy(alpha = 0.08f)
                )
            }
        }
    }
}

@Composable
private fun PriceChartCard(prices: List<HourPrice>) {
    if (prices.isEmpty()) return
    val todayStr = LocalDate.now().toString()
    val tomorrowStr = LocalDate.now().plusDays(1).toString()
    val available = prices.map { it.time.take(10) }.distinct()
        .filter { it == todayStr || it == tomorrowStr }
        .sorted()

    var sel by remember(available) {
        mutableStateOf(if (todayStr in available) todayStr else (available.firstOrNull() ?: ""))
    }
    if (sel !in available) sel = if (todayStr in available) todayStr else (available.firstOrNull() ?: "")

    val labels = available.map { d ->
        when (d) {
            todayStr -> "Dzisiaj"
            tomorrowStr -> "Jutro"
            else -> d.takeLast(5)
        }
    }
    val idx = available.indexOf(sel)

    FwCard(title = "Ceny godzinowe (zł/kWh)") {
        if (available.size > 1) {
            FwSegmented(
                options = labels,
                selected = idx.coerceAtLeast(0),
                onSelect = { available.getOrNull(it)?.let { d -> sel = d } }
            )
        }

        val hours = (0..23).map { h ->
            prices.firstOrNull { it.time.startsWith(sel) && it.time.substring(11, 13).toInt() == h }
        }.toTypedArray()
        val vals = hours.takeIf { it.any { p -> p != null } }
        if (vals == null || vals.none { it != null }) {
            Text("Brak danych cenowych dla tego dnia.", fontSize = 12.sp, color = Solar.InkSoft)
            return@FwCard
        }

        val present = vals.filterNotNull().map { it.pricePlnPerKwh }
        val minV = present.minOrNull() ?: 0.0
        val maxV = present.maxOrNull() ?: 0.0
        val avg = present.average()

        PriceBarChart(vals.map { it?.pricePlnPerKwh })

        FwDivider()

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("Średnia", fontSize = 11.sp, color = Solar.InkSoft)
                Text("${f3(avg)} zł/kWh", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink)
            }
            Column {
                Text("Minimum", fontSize = 11.sp, color = Solar.InkSoft)
                Text("${f3(minV)} zł/kWh", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (minV < 0) Solar.Red else Solar.Orange)
            }
            Column {
                Text("Maksimum", fontSize = 11.sp, color = Solar.InkSoft)
                Text("${f3(maxV)} zł/kWh", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Solar.Sky)
            }
        }
    }
}

@Composable
private fun PriceBarChart(values: List<Double?>) {
    val nonNull = values.filterNotNull()
    if (nonNull.isEmpty()) return
    val rawMax = nonNull.maxOf { abs(it) }
    val step = when {
        rawMax <= 0.25 -> 0.05
        rawMax <= 0.5 -> 0.10
        rawMax <= 1.0 -> 0.20
        rawMax <= 2.0 -> 0.50
        else -> 1.0
    }
    val axisMax = ceil(max(rawMax, 0.001) / step) * step
    val axisMin = if (nonNull.min() < 0) -axisMax else 0.0

    Canvas(Modifier.fillMaxWidth().height(190.dp)) {
        val w = this.size.width
        val h = this.size.height
        val padL = 40.dp.toPx()
        val padR = 4.dp.toPx()
        val padT = 18.dp.toPx()
        val padB = 18.dp.toPx()
        val plotW = w - padL - padR
        val plotH = h - padT - padB
        val n = values.size
        val slot = plotW / n
        val barW = min(16.dp.toPx(), slot * 0.58f)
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

        fun yOf(v: Double): Float = (padT + ((axisMax - v) / (axisMax - axisMin) * plotH).toFloat())

        val gridLines = 4
        for (i in 0 until gridLines) {
            val frac = i.toFloat() / (gridLines - 1)
            val v = axisMax - (axisMax - axisMin) * frac
            val y = padT + plotH * frac
            drawLine(
                Solar.Line,
                Offset(padL, y),
                Offset(w - padR, y),
                strokeWidth = 1.dp.toPx()
            )
            axisText(
                if (abs(v) < 0.0015) "0" else trimZ(v),
                padL - 6.dp.toPx(),
                y + 3.5.dp.toPx(),
                if (i == gridLines - 1) faint else inkSoft,
                9.sp.toPx(),
                alignRight = true
            )
        }

        if (axisMin < 0) {
            val y0 = yOf(0.0)
            drawLine(
                Solar.Ink,
                Offset(padL, y0),
                Offset(w - padR, y0),
                strokeWidth = 1.4.dp.toPx()
            )
        }

        values.forEachIndexed { i, p ->
            if (p == null) return@forEachIndexed
            val x = padL + slot * i + (slot - barW) / 2f
            val y = yOf(p)
            val bH = (padT + plotH) - y
            if (bH <= 0f) return@forEachIndexed
            val c = when {
                p <= -0.001 -> Solar.Red
                p < LOW_PRICE -> Solar.Orange
                else -> Solar.Sky
            }
            drawRoundRect(
                color = c,
                topLeft = Offset(x, min(y, padT + plotH - bH)),
                size = Size(barW, bH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }

        val tickHours = listOf(0, 6, 12, 18, 23)
        tickHours.forEach { hh ->
            val x = padL + slot * hh + slot / 2f
            axisText("$hh", x, h - padB + 13.dp.toPx(), inkSoft, 9.sp.toPx(), center = true)
        }
    }
}

private fun trimZ(v: Double): String =
    if (v == v.toLong().toDouble()) "%.0f".format(v) else "%.2f".format(v)

@Composable
private fun SummaryCard(s: EnergySalesResponse) {
    FwCard(
        title = "Podsumowanie sprzedaży",
        headline = {
            FwPill(s.source, Solar.Teal, Solar.Teal.copy(alpha = 0.10f))
        }
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SalesPeriodCell("Dziś", s.today, Modifier.weight(1f))
            SalesPeriodCell("Miesiąc", s.month, Modifier.weight(1f))
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SalesPeriodCell("Rok", s.year, Modifier.weight(1f))
            SalesPeriodCell("Razem", s.total, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SalesPeriodCell(label: String, period: SalesPeriod, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Solar.Bg)
            .padding(14.dp)
    ) {
        Text(label, fontSize = 11.sp, color = Solar.InkSoft)
        Spacer(Modifier.height(3.dp))
        Text("${f2(period.kwh)} kWh", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Solar.Orange)
        Text("${f2(period.pln)} zł", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
    }
}

@Composable
private fun DailyRevenueCard(daily: List<SalesDayItem>) {
    if (daily.isEmpty()) return
    val last = daily.takeLast(14)
    val total = last.sumOf { it.revenuePln }
    val maxRev = last.maxOf { abs(it.revenuePln) }.coerceAtLeast(0.01)

    FwCard(
        title = "Dzienny przychód",
        headline = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Filled.MonetizationOn, null, tint = Solar.Green, modifier = Modifier.size(14.dp))
                Text("Σ ${f2(total)} zł", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Solar.Green)
            }
        }
    ) {
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val w = this.size.width
            val h = this.size.height
            val padL = 34.dp.toPx()
            val padR = 4.dp.toPx()
            val padT = 16.dp.toPx()
            val padB = 20.dp.toPx()
            val plotW = w - padL - padR
            val plotH = h - padT - padB
            val n = last.size
            val slot = plotW / n
            val barW = min(18.dp.toPx(), slot * 0.6f)
            val inkSoft = Solar.InkSoft.toArgb()

            val tp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            fun axisText(s: String, x: Float, baseline: Float, color: Int, center: Boolean = false) {
                tp.color = color
                tp.textSize = 9.sp.toPx()
                val tw = tp.measureText(s)
                val sx = if (center) x - tw / 2f else x
                drawContext.canvas.nativeCanvas.drawText(s, sx, baseline, tp)
            }

            val y0 = padT + plotH

            last.forEachIndexed { i, day ->
                val g = day.revenuePln / maxRev
                val isMax = abs(day.revenuePln) == maxRev
                val c = if (day.revenuePln < 0) Solar.Red else if (isMax) Solar.Teal else Solar.Green
                val bh = (g * plotH).toFloat().coerceAtLeast(1.dp.toPx())
                val x = padL + slot * i + (slot - barW) / 2f
                drawRoundRect(
                    color = c,
                    topLeft = Offset(x, y0 - bh),
                    size = Size(barW, bh),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
                if (i == 0 || i == n - 1 || (n > 6 && i % 4 == 0)) {
                    axisText(day.date.takeLast(5), padL + slot * i + slot / 2f, h - padB + 13.dp.toPx(), inkSoft, center = true)
                }
            }
        }
    }
}

@Composable
private fun SourceNoteCard(source: String) {
    FwCard(title = "Źródło i metoda") {
        Text(
            "Ceny godzinowe pochodzą z giełdy TGE (Rynek Dnia Następnego, fixing II — podstawa RCE). " +
                "Przychód liczony jest za każdą kWh oddaną do sieci wg ceny godziny, w której została wyeksportowana. " +
                "Źródło: ${source}.",
            fontSize = 12.sp,
            color = Solar.InkSoft
        )
    }
}

private fun f2(v: Double) = String.format("%.2f", v)
private fun f3(v: Double) = String.format("%.3f", v)