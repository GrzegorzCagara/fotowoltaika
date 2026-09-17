package com.example.deyemonitor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.ChargingStation
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.SolarPower
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.filled.WbSunny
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.data.ForecastItem
import com.example.deyemonitor.data.ForecastResponse
import com.example.deyemonitor.data.LiveStatus
import com.example.deyemonitor.R
import com.example.deyemonitor.ui.theme.Solar
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

private fun fmt(v: Double) = String.format("%.1f", v)

@Composable
fun ForecastScreen(viewModel: MainViewModel) {
    val forecast by viewModel.forecast.collectAsState()
    val advisor by viewModel.advisor.collectAsState()
    val live by viewModel.liveStatus.collectAsState()

    FwScreen {
        FwTitle("Prognoza", "Lublin • Stacja lokalna")

        WeatherCard(live, advisor?.tomorrowUvMax)
        NightAdvisorCard(advisor?.recommendation, advisor?.shouldCharge)
        forecast?.let { ProductionForecastCard(it) }
    }
}

@Composable
private fun WeatherCard(live: LiveStatus?, uvMax: Double?) {
    FwCard(title = "Otoczenie i ogniwa") {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LottieIcon(R.raw.sun, Icons.Filled.WbSunny, Solar.Amber, 46.dp)
            Column(Modifier.weight(1f)) {
                Text("Lublin", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Solar.Ink)
                Text("Instalacja 12 kW (8,5 + 3,5)", fontSize = 12.sp, color = Solar.InkSoft)
            }
            FwPill("12 kW PV", Solar.Amber, Solar.Amber.copy(alpha = 0.10f))
        }
        FwDivider()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("Falownik", fontSize = 11.sp, color = Solar.InkSoft)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Thermostat, null, tint = Solar.Orange, modifier = Modifier.size(12.dp))
                    Text("${fmt(live?.inverterTemp ?: 0.0)}°C", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Solar.Orange)
                }
            }
            Column {
                Text("Bateria", fontSize = 11.sp, color = Solar.InkSoft)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.AcUnit, null, tint = Solar.Sky, modifier = Modifier.size(12.dp))
                    Text("${fmt(live?.batteryTemp ?: 0.0)}°C", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Solar.Sky)
                }
            }
            Column {
                Text("Indeks UV max", fontSize = 11.sp, color = Solar.InkSoft)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.WbSunny, null, tint = Solar.Amber, modifier = Modifier.size(12.dp))
                    Text("jutro: ${fmt(uvMax ?: 0.0)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Solar.Amber)
                }
            }
        }
    }
}

@Composable
private fun NightAdvisorCard(recommendation: String?, shouldCharge: Boolean?) {
    val should = shouldCharge ?: false
    val tint = if (should) Solar.Orange else Solar.Green
    val bg = if (should) Color(0xFFFFF8E1) else Color(0xFFECFDF5)
    FwCard(
        containerColor = bg,
        title = "Doradca ładowania nocnego",
        titleColor = tint,
        headline = {
            FwPill(if (should) "Doładuj" else "OK", tint, tint.copy(alpha = 0.10f))
        }
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(
                if (should) Icons.Filled.ChargingStation else Icons.Filled.WbTwilight,
                tint,
                size = 38.dp
            )
            Text(
                recommendation ?: "Analiza prognozy w toku…",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = tint
            )
        }
    }
}

@Composable
private fun ProductionForecastCard(forecast: ForecastResponse) {
    val todayStr = LocalDate.now().toString()
    val tomorrowStr = LocalDate.now().plusDays(1).toString()
    val data = forecast.hourlyForecast ?: emptyList()
    val availableDates = data.map { it.time.take(10) }.distinct()

    var sel by remember(availableDates) {
        mutableStateOf(
            if (availableDates.contains(todayStr)) todayStr
            else availableDates.firstOrNull() ?: todayStr
        )
    }
    val day = data.filter { it.time.startsWith(sel) && it.forecastTotalW > 50 }
    val peak = day.maxOfOrNull { it.forecastTotalW } ?: 0.0
    val peakIdx = day.indexOfFirst { it.forecastTotalW == peak }

    FwCard(title = "Szacowana produkcja PV") {
        if (availableDates.size > 1) {
            val labels = availableDates.take(3).map { d ->
                when (d) {
                    todayStr -> "Dzisiaj"
                    tomorrowStr -> "Jutro"
                    else -> d.takeLast(5)
                }
            }
            val idx = if (sel in availableDates) availableDates.indexOf(sel) else 0
            FwSegmented(
                options = labels,
                selected = idx.coerceAtMost(labels.lastIndex),
                onSelect = { availableDates.getOrNull(it)?.let { d -> sel = d } }
            )
        }

        if (day.isEmpty()) {
            Text("Brak nasłonecznienia / danych w tym dniu.", fontSize = 12.sp, color = Solar.InkSoft)
            return@FwCard
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Szczyt produkcji", fontSize = 12.sp, color = Solar.InkSoft)
                Text("o ${day.getOrNull(peakIdx)?.time?.takeLast(5) ?: "—"}", fontSize = 11.sp, color = Solar.Faint)
            }
            FwPill(
                "${String.format("%.2f", peak / 1000.0)} kW",
                Solar.Amber,
                Solar.Amber.copy(alpha = 0.10f),
                leading = {
                    Icon(Icons.Filled.SolarPower, null, tint = Solar.Amber, modifier = Modifier.size(13.dp))
                }
            )
        }

        PvForecastChart(day)

        FwDivider()

        val energy = day.sumOf { it.forecastTotalW } / 1000.0
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.NorthEast, null, tint = Solar.Amber, modifier = Modifier.size(15.dp))
            Text(
                "Przewidywana produkcja za cały dzień — ${String.format("%.2f", energy)} kWh",
                fontSize = 12.sp,
                color = Solar.InkSoft
            )
        }
    }
}

private fun trimKw(v: Double): String = when {
    v >= 10.0 -> String.format("%.0f", v)
    v >= 1.0 -> String.format("%.1f", v)
    else -> String.format("%.1f", v)
}

@Composable
private fun PvForecastChart(items: List<ForecastItem>) {
    if (items.isEmpty()) return
    val maxW = items.maxOf { it.forecastTotalW }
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

    Canvas(Modifier.fillMaxWidth().height(172.dp)) {
        val w = this.size.width
        val h = this.size.height
        val padL = 38.dp.toPx()
        val padR = 4.dp.toPx()
        val padT = 20.dp.toPx()
        val padB = 18.dp.toPx()
        val plotW = w - padL - padR
        val plotH = h - padT - padB
        val n = items.size
        val slot = plotW / n
        val barW = min(20.dp.toPx(), slot * 0.56f)
        val inkSoft = Solar.InkSoft.toArgb()
        val faint = Solar.Faint.toArgb()
        val orange = Solar.Orange.toArgb()

        val tp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        fun axisText(
            s: String,
            x: Float,
            baseline: Float,
            color: Int,
            size: Float,
            center: Boolean = false,
            alignRight: Boolean = false
        ) {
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
                Solar.Line,
                Offset(padL, y),
                Offset(w - padR, y),
                strokeWidth = 1.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = if (i == gridLines - 1) null
                else PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))
            )
            axisText(
                trimKw(axisMax * frac),
                padL - 6.dp.toPx(),
                y + 3.5.dp.toPx(),
                if (i == gridLines - 1) faint else inkSoft,
                9.sp.toPx(),
                alignRight = true
            )
        }
        axisText("kW", padL - 6.dp.toPx(), padT - 5.dp.toPx(), faint, 9.sp.toPx(), alignRight = true)

        items.forEachIndexed { i, it ->
            val x = padL + slot * i + (slot - barW) / 2f
            val bH = ((it.forecastTotalW / maxW) * plotH.toDouble()).toFloat().coerceAtLeast(1.dp.toPx())
            val isPeak = it.forecastTotalW == maxW
            drawRoundRect(
                color = if (isPeak) Solar.Orange else Solar.Amber,
                topLeft = Offset(x, padT + plotH - bH),
                size = Size(barW, bH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
            if (isPeak && bH > 20.dp.toPx()) {
                axisText(
                    String.format("%.1f", maxW / 1000.0),
                    x + barW / 2f,
                    padT + plotH - bH - 4.dp.toPx(),
                    orange,
                    10.sp.toPx(),
                    center = true
                )
            }
        }

        val tickStep = max(1, ceil(n / 7f).toInt())
        var i = 0
        while (i < n) {
            val x = padL + slot * i + slot / 2f
            axisText(
                items[i].time.take(13).takeLast(2),
                x,
                h - padB + 13.dp.toPx(),
                inkSoft,
                9.sp.toPx(),
                center = true
            )
            i += tickStep
        }
        if ((n - 1) % tickStep != 0) {
            val x = padL + slot * (n - 1) + slot / 2f
            axisText(
                items.last().time.take(13).takeLast(2),
                x,
                h - padB + 13.dp.toPx(),
                inkSoft,
                9.sp.toPx(),
                center = true
            )
        }
    }
}