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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import com.example.deyemonitor.data.HourPrice
import com.example.deyemonitor.data.SalesDayItem
import com.example.deyemonitor.data.SalesPeriod
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val EXPORT_TRESHOLD = 0.55

val priceColor = { p: Double ->
    when {
        p <= -0.001 -> EnergyColors.Crit
        p >= EXPORT_TRESHOLD -> EnergyColors.Good
        else -> Solar.Faint
    }
}

fun negativePriceBanner(sales: EnergySalesResponse?): Double? {
    val currentHour = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH"))
    return sales?.prices
        ?.firstOrNull { it.time.startsWith(currentHour) }
        ?.pricePlnPerKwh
        ?.takeIf { it < 0 }
}

fun isT2Hour(day: LocalDate, h: Int, zones: Map<String, List<String>>?): Boolean {
    zones?.get(day.toString())?.getOrNull(h)?.let { return it == "T2" }
    val dow = day.dayOfWeek
    if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) return true
    if (h >= 22 || h < 6) return true
    val m = day.monthValue
    return if (m in 4..9) h in 15..16 else h in 13..14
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
                PlanCard(forecast, live?.soc, s.tariffZones)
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

/* ==================== ceny godzinowe ==================== */

@Composable
private fun PriceCard(s: EnergySalesResponse) {
    val prices = s.prices
    if (prices.isEmpty()) {
        FwCard(title = "Ceny godzinowe (zł/kWh)") {
            Text("TGE nie udostępniła jeszcze cen.", fontSize = 13.sp, color = Solar.InkSoft)
        }
        return
    }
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
            todayStr -> "Dziś"
            tomorrowStr -> "Jutro"
            else -> d.takeLast(5)
        }
    }
    val idx = available.indexOf(sel)

    FwCard(
        title = "Ceny godzinowe (zł/kWh)",
        aside = { FwPill("RDN II", EnergyColors.Accent, EnergyColors.Accent.copy(alpha = 0.14f)) }
    ) {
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
        if (hours.none { it != null }) {
            Text("Brak danych cenowych dla tego dnia.", fontSize = 12.sp, color = Solar.InkSoft)
            return@FwCard
        }

        val present = hours.filterNotNull().map { it.pricePlnPerKwh }
        val minV = present.minOrNull() ?: 0.0
        val maxV = present.maxOrNull() ?: 0.0
        val avg = present.average()
        val maxIdx = hours.indexOfFirst { it != null && it.pricePlnPerKwh == maxV }
        val minIdx = hours.indexOfFirst { it != null && it.pricePlnPerKwh == minV }

        if (sel == todayStr) {
            val now = LocalTime.now().hour
            val hp = hours.getOrNull(now)?.pricePlnPerKwh
            val label = if (hp != null) "Cena teraz (%02d:00–%02d:00)".format(now, now + 1) else "Cena teraz"
            PriceHero(label, hp?.let { f3C2(it) + " zł/kWh" } ?: "—", hp)
        } else {
            PriceHero("Najlepsza godzina jutro (%02d:00–%02d:00)".format(maxIdx, maxIdx + 1), "${f3C2(maxV)} zł/kWh", maxV)
        }

        PriceBarChart(hours.map { it?.pricePlnPerKwh })

        TariffStrip(sel, s.tariffZones)
        LegendRow()

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            PriceStat("Maksimum · %02d:00".format(maxIdx), f4(maxV) + " zł/kWh", EnergyColors.Good)
            PriceStat("Minimum · %02d:00".format(minIdx), f4(minV) + " zł/kWh", if (minV < 0) EnergyColors.Crit else EnergyColors.Warn)
            PriceStat("Średnia", f3p(avg) + " zł/kWh", Solar.Ink)
        }
    }
}

@Composable
private fun PriceHero(label: String, value: String, price: Double?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(label, fontSize = 11.sp, color = Solar.Faint, fontWeight = FontWeight.Medium)
            Text(
                value,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.8).sp,
                color = if (price != null && price < 0) EnergyColors.Crit else Solar.Ink,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
        when {
            price == null -> FwPill("brak ceny", Solar.Faint, Solar.Card3)
            price < 0 -> FwPill("Cena ujemna", EnergyColors.Crit, EnergyColors.Crit.copy(alpha = 0.12f))
            price >= EXPORT_TRESHOLD -> FwPill("Opłaca się sprzedawać", EnergyColors.Good, EnergyColors.Good.copy(alpha = 0.12f))
            else -> FwPill("Standard", Solar.InkSoft, Solar.Card3)
        }
    }
}

@Composable
private fun PriceStat(label: String, value: String, color: Color = Solar.Ink) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 11.sp, color = Solar.Faint)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun TariffStrip(day: String, zones: Map<String, List<String>>?) {
    val date = runCatching { LocalDate.parse(day) }.getOrDefault(LocalDate.now())
    val t2 = BooleanArray(24) { h -> isT2Hour(date, h, zones) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Solar.Card3)
        ) {
            for (h in 0..23) {
                if (t2[h]) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .height(8.dp)
                            .background(EnergyColors.T2)
                    )
                } else {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .height(8.dp)
                            .background(EnergyColors.T1)
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("G12W · taryfa", fontSize = 11.sp, color = Solar.Faint)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(2.dp)).background(EnergyColors.T1))
                    Text("T1 dzień", fontSize = 11.sp, color = Solar.InkSoft)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(2.dp)).background(EnergyColors.T2))
                    Text(t2Legend(LocalDate.now()), fontSize = 11.sp, color = Solar.InkSoft)
                }
            }
        }
    }
}

@Composable
private fun LegendRow() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LegendDot(EnergyColors.Good, "Opłaca się ≥ ${f2(EXPORT_TRESHOLD)} zł")
        LegendDot(Solar.InkSoft, "Standard")
        LegendDot(EnergyColors.Crit, "Poniżej zera")
    }
}

@Composable
private fun LegendDot(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(7.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Text(text, fontSize = 11.sp, color = Solar.InkSoft)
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
            val y0 = yOf(0.0)
            if (abs(v) <= 0.0015 || abs(y - y0) < 1.dp.toPx()) continue
            drawLine(
                Solar.GridLine,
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

        val thrY = yOf(EXPORT_TRESHOLD.toDouble())
        if (thrY > padT && thrY < padT + plotH) {
            drawLine(
                EnergyColors.Good.copy(alpha = 0.5f),
                Offset(padL, thrY),
                Offset(w - padR, thrY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
            )
        }

        values.forEachIndexed { i, p ->
            if (p == null) return@forEachIndexed
            val x = padL + slot * i + (slot - barW) / 2f
            val zeroY = yOf(0.0)
            val y = yOf(p)
            val bH = abs(zeroY - y)
            if (bH <= 0f) return@forEachIndexed
            drawRoundRect(
                color = priceColor(p),
                topLeft = Offset(x, min(y, zeroY)),
                size = Size(barW, bH),
                cornerRadius = CornerRadius(min(barW, bH) / 2f, min(barW, bH) / 2f)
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

/* ==================== plan dnia ==================== */

@Composable
private fun PlanCard(forecast: ForecastResponse?, socPct: Double?, zones: Map<String, List<String>>?) {
    val today = LocalDate.now()
    val now = LocalTime.now().hour
    val t2 = (0..23).map { isT2Hour(today, it, zones) }
    val tomorrowKwh = forecast?.takeIf { it.success }?.let { tomorrowForecastKwh(it) }

    FwCard(title = "Plan dnia", aside = { FwPill("G12W", Solar.InkSoft, Solar.Card3) }) {
        tariffBlocks(t2).forEach { (from, to) ->
            PlanItem(
                time = "%02d:00".format(from),
                color = if (t2[from]) EnergyColors.T2 else EnergyColors.T1,
                title = if (t2[from]) "Tania strefa T2" else "Droga strefa T1",
                text = if (t2[from]) "Do %02d:00. Dobry czas na pralkę, zmywarkę i ładowanie.".format(to)
                else "Do %02d:00. Korzystaj z PV i baterii, unikaj poboru z sieci.".format(to),
                chip = if (t2[from]) "T2 · 0,68 zł" else "T1 · 1,29 zł",
                done = now >= to,
                now = now in from until to
            )
        }
        Text(
            chargeAdvice(tomorrowKwh, socPct),
            fontSize = 12.5.sp,
            color = Solar.InkSoft,
            lineHeight = 17.sp
        )
    }
}

private fun tariffBlocks(t2: List<Boolean>): List<Pair<Int, Int>> {
    val starts = t2.indices.filter { it == 0 || t2[it] != t2[it - 1] }
    return starts.zip(starts.drop(1) + t2.size)
}

private fun chargeAdvice(tomorrowKwh: Double?, socPct: Double?): String = when {
    tomorrowKwh == null -> "Brak prognozy na jutro."
    tomorrowKwh >= 18.0 -> "Jutro ok. ${f1c(tomorrowKwh)} kWh z PV. Nie musisz ładować baterii w nocy."
    (socPct ?: 0.0) >= 85.0 -> "Jutro ok. ${f1c(tomorrowKwh)} kWh z PV, ale bateria jest prawie pełna."
    else -> "Jutro tylko ok. ${f1c(tomorrowKwh)} kWh z PV. Rozważ ładowanie baterii w nocnej T2."
}

private fun tomorrowForecastKwh(fc: ForecastResponse?): Double {
    val tomorrow = LocalDate.now().plusDays(1).toString()
    return fc?.hourlyForecast
        ?.filter { it.time.startsWith(tomorrow) }
        ?.sumOf { it.forecastTotalW }?.div(1000.0) ?: 0.0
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

private fun f1(v: Double) = String.format("%.1f", v)
private fun f1c(v: Double) = String.format("%.1f", v).replace('.', ',')
private fun f2(v: Double) = String.format("%.2f", v).replace('.', ',')
private fun f3p(v: Double) = String.format("%.3f", v).replace('.', ',')
private fun f3C2(v: Double) = String.format("%.2f", v).replace('.', ',')
private fun f4(v: Double) = String.format("%.2f", v).replace('.', ',')
private fun trimKw(v: Double): String = if (v >= 10.0) String.format("%.0f", v) else String.format("%.1f", v)