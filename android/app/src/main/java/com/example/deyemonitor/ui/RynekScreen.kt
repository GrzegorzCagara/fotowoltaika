package com.example.deyemonitor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.data.DailyStats
import com.example.deyemonitor.data.EnergySalesResponse
import com.example.deyemonitor.data.ForecastItem
import com.example.deyemonitor.data.ForecastResponse
import com.example.deyemonitor.data.SalesDayItem
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

fun negativePriceBanner(sales: EnergySalesResponse?): Double? {
    val currentHour = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH"))
    return sales?.prices
        ?.firstOrNull { it.time.startsWith(currentHour) }
        ?.pricePlnPerKwh
        ?.takeIf { it < 0 }
}

@Composable
fun RynekScreen(viewModel: MainViewModel, onAlerts: () -> Unit = {}) {
    val sales by viewModel.energySales.collectAsState()
    val loading by viewModel.salesLoading.collectAsState()
    val error by viewModel.salesError.collectAsState()
    val forecast by viewModel.forecast.collectAsState()
    val daily by viewModel.dailyStats.collectAsState()
    val live by viewModel.liveStatus.collectAsState()
    val alerts by viewModel.alerts.collectAsState()
    val connected by viewModel.connected.collectAsState()

    Column(
        modifier = Modifier
            .background(Solar.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenHeader(
            title = "Rynek",
            subtitle = "ceny godzinowe TGE",
            alertCount = alerts.size,
            onAlerts = onAlerts,
            freshness = freshnessOf(live, connected)
        )

        val negPrice = negativePriceBanner(sales)
        if (negPrice != null) {
            FwBanner(
                icon = Icons.Filled.Warning,
                tint = EnergyColors.Warn,
                title = "Ujemna cena energii (${f2(negPrice)} zł/kWh)",
                message = "Eksport w tej godzinie nic nie daje. Zużyj nadwyżkę lub ładuj baterię."
            )
        }

        when {
            sales != null -> {
                val s = sales!!
                PriceCard(s)
                ForecastCard(forecast, daily)
                DepositCard(s)
            }
            loading -> LoadingCard(height = 170.dp)
            error != null -> FwCard(title = "Rynek") {
                Text(
                    "Nie udało się pobrać danych cenowych.\n${error}",
                    fontSize = 13.sp,
                    color = Solar.InkSoft
                )
            }
        }
    }
}

/* ==================== prognoza produkcji ==================== */

@Composable
private fun ForecastCard(forecast: ForecastResponse?, daily: DailyStats?) {
    if (forecast == null) return
    val todayStr = LocalDate.now().toString()
    val tomorrowStr = LocalDate.now().plusDays(1).toString()
    val data = forecast.hourlyForecast

    val today = data.filter { it.time.startsWith(todayStr) }
    val tomorrow = data.filter { it.time.startsWith(tomorrowStr) }
    if (today.isEmpty() && tomorrow.isEmpty()) return

    val todayKwh = (today.sumOf { it.forecastTotalW } / 1000.0)
    val tomorrowKwh = (tomorrow.sumOf { it.forecastTotalW } / 1000.0)
    val producedNow = daily?.pvKwh ?: 0.0
    var showTomorrow by remember { mutableStateOf(false) }

    FwCard(title = "Prognoza produkcji") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showTomorrow) {
                Column {
                    Text("prognoza na jutro", fontSize = 11.sp, color = Solar.Faint)
                    Text(
                        "${f1c(tomorrowKwh)} kWh",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = EnergyColors.Solar,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            } else {
                Column {
                    Text("wyprodukowano · prognoza dziś", fontSize = 11.sp, color = Solar.Faint)
                    Text(
                        "${f1c(producedNow)} / ${f1c(todayKwh)} kWh",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = EnergyColors.Solar,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            ForecastToggle(showTomorrow) { showTomorrow = it }
        }
        Spacer(Modifier.height(4.dp))
        if (showTomorrow) {
            if (tomorrow.isEmpty()) {
                Text("Brak prognozy na jutro.", fontSize = 12.sp, color = Solar.InkSoft)
                return@FwCard
            }
            PvForecastLine(tomorrow, 24)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendLine(true, EnergyColors.Solar.copy(alpha = 0.6f), "Prognoza")
            }
        } else {
            if (today.isEmpty()) {
                Text("Brak nasłonecznienia dzisiaj.", fontSize = 12.sp, color = Solar.InkSoft)
                return@FwCard
            }
            PvForecastLine(today, LocalTime.now().hour)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                LegendLine(false, EnergyColors.Solar, "Rzeczywista")
                LegendLine(true, EnergyColors.Solar.copy(alpha = 0.6f), "Prognoza")
            }
        }
    }
}

@Composable
private fun ForecastToggle(showTomorrow: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Solar.Card3)
            .padding(2.dp)
    ) {
        ToggleOption("Dziś", !showTomorrow) { onChange(false) }
        ToggleOption("Jutro", showTomorrow) { onChange(true) }
    }
}

@Composable
private fun RowScope.ToggleOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) EnergyColors.Accent else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.Black else Solar.InkSoft)
    }
}

@Composable
private fun LegendLine(dashed: Boolean, color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(width = 22.dp, height = 8.dp)) {
            val y = this.size.height / 2f
            if (dashed) {
                drawLine(
                    color,
                    Offset(0f, y),
                    Offset(size.width, y),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx()))
                )
            } else {
                drawLine(
                    color,
                    Offset(0f, y),
                    Offset(size.width, y),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Text(label, fontSize = 11.sp, color = Solar.InkSoft)
    }
}

@Composable
private fun PvForecastLine(items: List<ForecastItem>, nowHour: Int) {
    if (items.isEmpty()) return
    val forecastVals = arrayOfNulls<Double>(24)
    val actualVals = arrayOfNulls<Double>(24)
    items.forEach {
        val h = it.time.substring(11, 13).toIntOrNull()
        if (h != null && h in 0..23) {
            forecastVals[h] = it.forecastTotalW
            if (it.actualW != null) actualVals[h] = it.actualW
        }
    }
    val values = forecastVals.map { it ?: 0.0 }
    val maxW = ((forecastVals.filterNotNull() + actualVals.filterNotNull()).maxOrNull()
        ?.coerceAtLeast(1.0)) ?: 1.0
    val rawMaxKw = maxW / 1000.0
    val step = when {
        rawMaxKw <= 0.5 -> 0.2
        rawMaxKw <= 1.0 -> 0.25
        rawMaxKw <= 2.5 -> 0.5
        rawMaxKw <= 6.0 -> 1.0
        rawMaxKw <= 12.0 -> 2.0
        else -> 5.0
    }
    val axisMax = (ceil(rawMaxKw / step) * step).coerceAtLeast(step)

    var lastActualIdx = -1
    for (i in 0..min(nowHour, 23)) {
        if (actualVals[i] != null) lastActualIdx = i
    }
    val hasActual = lastActualIdx >= 0

    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val w = this.size.width
        val h = this.size.height
        val padL = 38.dp.toPx()
        val padR = 4.dp.toPx()
        val padT = 18.dp.toPx()
        val padB = 18.dp.toPx()
        val plotW = w - padL - padR
        val plotH = h - padT - padB
        val inkSoft = Solar.InkSoft.toArgb()
        val faint = Solar.Faint.toArgb()
        val solar = EnergyColors.Solar
        val solarSoft = solar.copy(alpha = 0.55f)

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

        fun xOf(i: Int): Float = padL + (if (23 > 0) i * plotW / 23f else plotW / 2f)
        fun yOf(w: Double): Float = (padT + plotH - ((w / 1000.0) / axisMax * plotH)).toFloat()

        val gridLines = 4
        for (i in 0 until gridLines) {
            val frac = i.toFloat() / (gridLines - 1)
            val y = padT + plotH * (1f - frac)
            drawLine(
                Solar.GridLine,
                Offset(padL, y),
                Offset(w - padR, y),
                strokeWidth = 1.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))
            )
            axisText(trimKw(axisMax * frac), padL - 6.dp.toPx(), y + 3.5.dp.toPx(), if (i == gridLines - 1) faint else inkSoft, 9.sp.toPx(), alignRight = true)
        }
        axisText("kW", padL - 6.dp.toPx(), padT - 5.dp.toPx(), faint, 9.sp.toPx(), alignRight = true)

        val forecastPath = Path()
        forecastVals.forEachIndexed { i, v ->
            val y = yOf(v ?: 0.0)
            val x = xOf(i)
            if (i == 0) forecastPath.moveTo(x, y) else forecastPath.lineTo(x, y)
        }
        drawPath(
            forecastPath,
            solarSoft,
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
            )
        )

        if (hasActual) {
            val actualPath = Path()
            var lastPoint: Offset? = null
            var lastValue = 0.0
            for (i in 0..lastActualIdx) {
                val v = actualVals[i] ?: 0.0
                val x = xOf(i)
                val y = yOf(v)
                if (i == 0) actualPath.moveTo(x, y) else actualPath.lineTo(x, y)
                if (v > 0.0) {
                    lastPoint = Offset(x, y)
                    lastValue = v
                }
            }
            val area = Path().apply {
                addPath(actualPath, Offset.Zero)
                lineTo(xOf(lastActualIdx), padT + plotH)
                lineTo(xOf(0), padT + plotH)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(solar.copy(alpha = 0.22f), solar.copy(alpha = 0.02f))))
            drawPath(actualPath, solar, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))

            if (lastPoint != null) {
                drawCircle(solar, radius = 4.dp.toPx(), center = lastPoint)
                drawCircle(Solar.Bg, radius = 1.6.dp.toPx(), center = lastPoint)
                axisText(String.format("%.1f", lastValue / 1000.0), lastPoint.x, lastPoint.y - 8.dp.toPx(), solar.toArgb(), 10.sp.toPx(), center = true)
            }
        }

        val tickHours = listOf(0, 3, 6, 9, 12, 15, 18, 21, 23)
        tickHours.forEach { hh ->
            axisText("%02d".format(hh), xOf(hh), h - padB + 13.dp.toPx(), inkSoft, 9.sp.toPx(), center = true)
        }
    }
}

private fun monthName(month: Month): String =
    month.getDisplayName(TextStyle.FULL_STANDALONE, Locale("pl")).replaceFirstChar { it.uppercase() }

/* ==================== depozyt ==================== */

@Composable
private fun DepositCard(s: EnergySalesResponse) {
    val avg = if (s.today.kwh > 0.01) s.today.pln / s.today.kwh else 0.0
    FwCard(
        title = "Depozyt prosumencki",
        aside = { FwPill("dziś +${f2(s.today.pln)} zł", EnergyColors.Good, EnergyColors.Good.copy(alpha = 0.12f)) }
    ) {
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${f2(s.today.pln)}", fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp, color = Solar.Ink)
                Text("zł", fontSize = 14.sp, color = Solar.InkSoft, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 3.dp, bottom = 5.dp))
            }
            Text(
                "za ${f1(s.today.kwh)} kWh · śr. ${f2(avg)} zł/kWh",
                fontSize = 12.sp,
                color = Solar.Faint,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        DepositChart(s.daily.takeLast(14))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            DepositCell(monthName(LocalDate.now().month), f2(s.month.pln) + " zł", Modifier.weight(1f))
            DepositCell("Saldo (rok)", f2(s.year.pln) + " zł", Modifier.weight(1f))
            DepositCell("Eksport dziś", f1(s.today.kwh) + " kWh", Modifier.weight(1f))
        }
        FwDivider()
        Text(
            "Za eksport liczysz kWh po cenie godziny, w której trafiła do sieci — rozliczenie następuje w ramach depozytu.",
            fontSize = 12.sp,
            color = Solar.Faint,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun DepositCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, fontSize = 11.sp, color = Solar.Faint)
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun DepositChart(rows: List<SalesDayItem>) {
    if (rows.isEmpty()) return
    val maxV = rows.maxOfOrNull { it.revenuePln }?.coerceAtLeast(0.1) ?: 0.1
    val step = when {
        maxV <= 0.5 -> 0.1
        maxV <= 1.0 -> 0.2
        maxV <= 2.5 -> 0.5
        maxV <= 6.0 -> 1.0
        maxV <= 12.0 -> 2.0
        else -> 5.0
    }
    val axisMax = (ceil(maxV / step) * step).coerceAtLeast(step)

    Canvas(Modifier.fillMaxWidth().height(104.dp)) {
        val w = this.size.width
        val h = this.size.height
        val padL = 32.dp.toPx()
        val padR = 4.dp.toPx()
        val padT = 8.dp.toPx()
        val padB = 16.dp.toPx()
        val plotW = w - padL - padR
        val plotH = h - padT - padB
        val n = rows.size
        val slot = plotW / n
        val barW = min(14.dp.toPx(), slot * 0.6f)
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
            axisText(trimZ(v), padL - 6.dp.toPx(), y + 3.5.dp.toPx(), if (i == gridLines - 1) faint else inkSoft, 9.sp.toPx(), alignRight = true)
        }

        rows.forEachIndexed { i, row ->
            val x = padL + slot * i + (slot - barW) / 2f
            val top = padT + plotH - ((row.revenuePln / axisMax) * plotH).toFloat()
            if (row.revenuePln > 0.001) {
                val r = barW / 2f
                val barPath = Path().apply {
                    moveTo(x, padT + plotH)
                    lineTo(x, top + r)
                    quadraticBezierTo(x, top, x + r, top)
                    lineTo(x + barW - r, top)
                    quadraticBezierTo(x + barW, top, x + barW, top + r)
                    lineTo(x + barW, padT + plotH)
                    close()
                }
                drawPath(barPath, EnergyColors.Grid)
            } else {
                drawLine(
                    EnergyColors.Grid.copy(alpha = 0.35f),
                    Offset(x + barW / 2f, padT + plotH),
                    Offset(x + barW / 2f, padT + plotH - 2.dp.toPx()),
                    strokeWidth = barW
                )
            }
        }

        val tickStep = max(1, ceil(n / 7f).toInt())
        var i = 0
        while (i < n) {
            val day = rows[i].date.takeLast(2).toIntOrNull() ?: rows[i].date.takeLast(2)
            axisText("$day", padL + slot * i + slot / 2f, h - padB + 13.dp.toPx(), inkSoft, 9.sp.toPx(), center = true)
            i += tickStep
        }
        if ((n - 1) % tickStep != 0) {
            val day = rows.last().date.takeLast(2).toIntOrNull() ?: rows.last().date.takeLast(2)
            axisText("$day", padL + slot * (n - 1) + slot / 2f, h - padB + 13.dp.toPx(), inkSoft, 9.sp.toPx(), center = true)
        }
    }
}

private fun trimZ(v: Double): String =
    if (v == v.toLong().toDouble()) "%.0f".format(v) else "%.2f".format(v)
private fun f1(v: Double) = String.format("%.1f", v)
private fun f1c(v: Double) = String.format("%.1f", v).replace('.', ',')
private fun f2(v: Double) = String.format("%.2f", v).replace('.', ',')
private fun trimKw(v: Double): String = if (v >= 10.0) String.format("%.0f", v) else String.format("%.1f", v)