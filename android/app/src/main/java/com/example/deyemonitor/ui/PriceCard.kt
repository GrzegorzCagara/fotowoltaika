package com.example.deyemonitor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.data.EnergySalesResponse
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

private const val GOOD_EXPORT_PRICE = 0.55
private val CHART_LEFT = 34.dp
private val CHART_RIGHT = 2.dp

fun isT2Hour(day: LocalDate, h: Int, zones: Map<String, List<String>>?): Boolean {
    zones?.get(day.toString())?.getOrNull(h)?.let { return it == "T2" }
    if (day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY) return true
    if (h >= 22 || h < 6) return true
    return if (day.monthValue in 4..9) h in 15..16 else h in 13..14
}

private fun priceColor(price: Double): Color = when {
    price < 0 -> EnergyColors.Crit
    price >= GOOD_EXPORT_PRICE -> EnergyColors.Good
    else -> Solar.Faint
}

private fun hourRange(h: Int) = "%02d:00–%02d:00".format(h, h + 1)
private fun zl(v: Double) = "%.2f".format(v).replace('.', ',')

@Composable
fun PriceCard(s: EnergySalesResponse) {
    val today = LocalDate.now()
    val days = listOf(today, today.plusDays(1)).filter { d -> s.prices.any { it.time.startsWith(d.toString()) } }
    if (days.isEmpty()) {
        FwCard(title = "Cena sprzedaży prądu") {
            Text("Brak cen z giełdy. Ceny na jutro pojawiają się zwykle po 14:00.", fontSize = 13.sp, color = Solar.InkSoft)
        }
        return
    }

    var pickedDay by remember { mutableStateOf(today) }
    val day = pickedDay.takeIf { it in days } ?: days.first()
    val prices = remember(s, day) {
        val byHour = s.prices.filter { it.time.startsWith(day.toString()) }
            .associate { it.time.substring(11, 13).toInt() to it.pricePlnPerKwh }
        (0..23).map { byHour[it] }
    }
    val known = prices.withIndex().filter { it.value != null }
    val best = known.maxBy { it.value!! }.index
    val worst = known.minBy { it.value!! }.index
    val currentHour = if (day == today) LocalTime.now().hour else null

    var pickedHour by remember(day) { mutableStateOf<Int?>(null) }
    val hour = pickedHour ?: currentHour ?: best
    val t2 = (0..23).map { isT2Hour(day, it, s.tariffZones) }

    FwCard(title = "Cena sprzedaży prądu", aside = { Text("zł za kWh", fontSize = 12.sp, color = Solar.Faint) }) {
        if (days.size > 1) {
            FwSegmented(
                options = days.map { if (it == today) "Dziś" else "Jutro" },
                selected = days.indexOf(day),
                onSelect = { pickedDay = days[it] }
            )
        }
        PriceHeadline(
            label = when {
                hour == currentHour -> "Teraz · ${hourRange(hour)}"
                pickedHour == null -> "Najlepsza godzina · ${hourRange(hour)}"
                else -> "Godzina ${hourRange(hour)}"
            },
            price = prices[hour],
            cheapZone = t2[hour]
        )
        PriceChart(prices, t2, hour, currentHour) { pickedHour = it }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LegendMark(EnergyColors.Good, "Warto sprzedać (od ${zl(GOOD_EXPORT_PRICE)} zł)")
            LegendMark(EnergyColors.T1, "T1 droga")
            LegendMark(EnergyColors.T2, "T2 tania")
        }
        FwDivider()
        FwStatRow("Najwyższa cena · ${hourRange(best)}", "${zl(prices[best]!!)} zł")
        FwStatRow("Najniższa cena · ${hourRange(worst)}", "${zl(prices[worst]!!)} zł")
    }
}

@Composable
private fun PriceHeadline(label: String, price: Double?, cheapZone: Boolean) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column {
            Text(label, fontSize = 12.5.sp, color = Solar.InkSoft)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(price?.let(::zl) ?: "—", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
                Text(" zł", fontSize = 15.sp, color = Solar.InkSoft, modifier = Modifier.padding(bottom = 6.dp))
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                price == null -> Unit
                price < 0 -> FwPill("Nie sprzedawaj", Solar.Ink, EnergyColors.Crit.copy(alpha = 0.35f))
                price >= GOOD_EXPORT_PRICE -> FwPill("Warto sprzedać", Solar.Ink, EnergyColors.Good.copy(alpha = 0.35f))
                else -> FwPill("Zwykła cena")
            }
            Text(if (cheapZone) "Zakup: tania T2" else "Zakup: droga T1", fontSize = 12.sp, color = Solar.InkSoft)
        }
    }
}

@Composable
private fun LegendMark(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Text(text, fontSize = 12.sp, color = Solar.InkSoft)
    }
}

@Composable
private fun PriceChart(
    prices: List<Double?>,
    t2: List<Boolean>,
    selected: Int,
    currentHour: Int?,
    onSelect: (Int) -> Unit
) {
    val measurer = rememberTextMeasurer()
    val axis = remember(prices) { priceAxis(prices.filterNotNull()) }

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(210.dp)
            .semantics { contentDescription = "Wykres cen godzinowych. Dotknij, aby wybrać godzinę." }
            .pointerInput(prices) { detectTapGestures { onSelect(hourAt(it.x)) } }
            .pointerInput(prices) { detectHorizontalDragGestures { change, _ -> onSelect(hourAt(change.position.x)) } }
    ) {
        val left = CHART_LEFT.toPx()
        val top = 10.dp.toPx()
        val bottom = size.height - 36.dp.toPx()
        val slot = (size.width - left - CHART_RIGHT.toPx()) / 24f
        val barWidth = min(slot - 2.dp.toPx(), 14.dp.toPx())
        fun yOf(v: Double) = (top + (axis.last() - v) / (axis.last() - axis.first()) * (bottom - top)).toFloat()

        drawRoundRect(
            Solar.Card3,
            Offset(left + slot * selected, top),
            Size(slot, bottom - top),
            CornerRadius(4.dp.toPx())
        )
        axis.forEach { v ->
            val isZero = abs(v) < 1e-9
            drawLine(
                if (isZero) Solar.Track else Solar.GridLine,
                Offset(left, yOf(v)), Offset(size.width - CHART_RIGHT.toPx(), yOf(v)),
                strokeWidth = 1.dp.toPx()
            )
            label(measurer, if (isZero) "0" else zl(v), left - 6.dp.toPx(), yOf(v), alignEnd = true)
        }
        prices.forEachIndexed { h, price ->
            if (price == null) return@forEachIndexed
            val isPast = currentHour != null && h < currentHour && h != selected
            drawPath(
                barPath(left + slot * h + (slot - barWidth) / 2f, barWidth, yOf(0.0), yOf(price), 4.dp.toPx()),
                priceColor(price).copy(alpha = if (isPast) 0.4f else 1f)
            )
        }
        if (axis.last() >= GOOD_EXPORT_PRICE) {
            drawLine(
                Solar.InkSoft,
                Offset(left, yOf(GOOD_EXPORT_PRICE)), Offset(size.width - CHART_RIGHT.toPx(), yOf(GOOD_EXPORT_PRICE)),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
            )
        }
        t2.forEachIndexed { h, cheap ->
            drawRect(
                if (cheap) EnergyColors.T2 else EnergyColors.T1,
                Offset(left + slot * h, bottom + 6.dp.toPx()),
                Size(slot + if (h < 23 && t2[h + 1] == cheap) 0.5f else -2.dp.toPx(), 5.dp.toPx())
            )
        }
        listOf(0, 6, 12, 18, 23).forEach { h ->
            label(measurer, "$h", left + slot * (h + 0.5f), size.height - 9.dp.toPx(), alignEnd = false)
        }
    }
}

private fun PointerInputScope.hourAt(x: Float): Int {
    val left = CHART_LEFT.toPx()
    val slot = (size.width - left - CHART_RIGHT.toPx()) / 24f
    return ((x - left) / slot).toInt().coerceIn(0, 23)
}

private fun priceAxis(prices: List<Double>): List<Double> {
    val low = min(0.0, prices.min())
    val high = max(0.1, prices.max())
    val step = listOf(0.05, 0.1, 0.2, 0.5, 1.0, 2.0).firstOrNull { (high - low) / it <= 5 } ?: 5.0
    val from = floor(low / step + 1e-9).toInt()
    val to = ceil(high / step - 1e-9).toInt()
    return (from..to).map { it * step }
}

private fun barPath(x: Float, width: Float, zeroY: Float, valueY: Float, radius: Float): Path {
    val r = CornerRadius(min(radius, abs(zeroY - valueY)))
    val rect = Rect(x, min(zeroY, valueY), x + width, max(zeroY, valueY))
    val square = CornerRadius.Zero
    return Path().apply {
        addRoundRect(
            if (valueY <= zeroY) RoundRect(rect, topLeft = r, topRight = r, bottomRight = square, bottomLeft = square)
            else RoundRect(rect, topLeft = square, topRight = square, bottomRight = r, bottomLeft = r)
        )
    }
}

private fun DrawScope.label(measurer: TextMeasurer, text: String, x: Float, centerY: Float, alignEnd: Boolean) {
    val layout = measurer.measure(text, TextStyle(color = Solar.InkSoft, fontSize = 11.sp))
    val left = if (alignEnd) x - layout.size.width else x - layout.size.width / 2f
    drawText(layout, topLeft = Offset(left, centerY - layout.size.height / 2f))
}
