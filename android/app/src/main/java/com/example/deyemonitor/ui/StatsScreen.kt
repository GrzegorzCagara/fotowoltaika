package com.example.deyemonitor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Recycling
import androidx.compose.material.icons.filled.SolarPower
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Whatshot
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.data.DailyStats
import com.example.deyemonitor.data.SolarStringDay
import com.example.deyemonitor.data.SolarStringsResponse
import com.example.deyemonitor.data.SummaryStats
import com.example.deyemonitor.ui.theme.Solar
import java.time.LocalDate

private fun fmt(v: Double) = String.format("%.1f", v)

private const val ALL_TIME_START = "2000-01-01"

@Composable
fun StatsScreen(viewModel: MainViewModel) {
    val stats by viewModel.dailyStats.collectAsState()
    val summary by viewModel.summaryStats.collectAsState()
    val solarStrings by viewModel.solarStrings.collectAsState()
    var tab by remember { mutableStateOf(0) }

    FwScreen {
        FwTitle("Statystyki", "Janowska 52c")
        FwSegmented(
            options = listOf("Dzień", "Miesiąc", "Cały okres"),
            selected = tab,
            onSelect = { i ->
                tab = i
                val today = LocalDate.now().toString()
                val rangeFrom = when (i) {
                    1 -> LocalDate.now().withDayOfMonth(1).toString()
                    2 -> ALL_TIME_START
                    else -> today
                }
                viewModel.loadSummaryStats(rangeFrom, today)
                viewModel.loadSolarStrings(rangeFrom, today)
            }
        )
        when (tab) {
            0 -> DayStats(stats)
            else -> PeriodStats(summary)
        }
        PvStringsCard(solarStrings)
    }
}

@Composable
private fun DayStats(stats: DailyStats?) {
    if (stats == null) {
        FwCard { Text("Brak danych…", fontSize = 13.sp, color = Solar.InkSoft) }
        return
    }
    FwCard(title = "Dzień (${stats.date.takeLast(5)})") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(Icons.Filled.SolarPower, Solar.Amber, size = 44.dp)
            Column {
                Text("Produkcja PV", fontSize = 12.sp, color = Solar.InkSoft)
                AnimatedNumber(
                    value = stats.pvKwh,
                    format = { fmt(it) + " kWh" },
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    color = Solar.Amber
                )
            }
            Spacer(Modifier.weight(1f))
            FwPill(
                "Oszczędność ${fmt(stats.todaySavingsPln)} zł",
                Solar.Green,
                Solar.Green.copy(alpha = 0.12f)
            )
        }

        FwDivider()

        FwStatRow("Zużycie domu", "${fmt(stats.houseConsumptionKwh)} kWh",
            icon = { Icon(Icons.Filled.Home, null, tint = Solar.InkSoft, modifier = Modifier.size(14.dp)) })
        FwStatRow("Bateria: ładowanie", "${fmt(stats.batteryChargeKwh)} kWh",
            valueColor = Solar.Teal,
            icon = { Icon(Icons.Filled.Bolt, null, tint = Solar.Teal, modifier = Modifier.size(14.dp)) })
        FwStatRow("Bateria: rozładowanie", "${fmt(stats.batteryDischargeKwh)} kWh",
            valueColor = Solar.Teal,
            icon = { Icon(Icons.Filled.NorthEast, null, tint = Solar.Teal, modifier = Modifier.size(14.dp)) })
        FwStatRow("Eksport do sieci", "${fmt(stats.gridExportKwh)} kWh",
            valueColor = Solar.Green,
            icon = { Icon(Icons.Filled.ArrowUpward, null, tint = Solar.Green, modifier = Modifier.size(14.dp)) })

        FwDivider()

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("T1 (droższa)", fontSize = 11.sp, color = Solar.InkSoft)
                Text("${fmt(stats.gridImportT1Kwh)} kWh", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Solar.Sky)
            }
            Column(Modifier.weight(1f)) {
                Text("T2 (tańsza)", fontSize = 11.sp, color = Solar.InkSoft)
                Text("${fmt(stats.gridImportT2Kwh)} kWh", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Solar.Purple)
            }
        }
    }
}

@Composable
private fun PeriodStats(summary: SummaryStats?) {
    if (summary == null) {
        FwCard { Text("Brak danych…", fontSize = 13.sp, color = Solar.InkSoft) }
        return
    }
    val isAllTime = summary.from.startsWith(ALL_TIME_START)
    val rangeLabel = if (isAllTime) "Cały okres" else "${summary.from.takeLast(5)} → ${summary.to.takeLast(5)}"
    FwCard(
        containerColor = Solar.Purple.copy(alpha = 0.06f),
        title = "Zysk w okresie",
        titleColor = Solar.Purple,
        headline = {
            FwPill(
                rangeLabel,
                Solar.Purple,
                Solar.Purple.copy(alpha = 0.12f)
            )
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconTile(Icons.Filled.Payments, Solar.Purple, size = 48.dp, corner = 14.dp)
            Column {
                Text(
                    "${fmt(summary.periodSavingsPln)} zł",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    color = Solar.Purple
                )
                Text("w porównaniu z wariantem bez PV", fontSize = 11.sp, color = Solar.InkSoft)
            }
        }
    }

    FwCard(title = "Akumulator") {
        FwStatRow("Napełnienie", "${fmt(summary.batteryChargeKwh)} kWh",
            valueColor = Solar.Teal,
            icon = { Icon(Icons.Filled.Bolt, null, tint = Solar.Teal, modifier = Modifier.size(14.dp)) })
        FwStatRow("Rozładowanie", "${fmt(summary.batteryDischargeKwh)} kWh",
            valueColor = Solar.Teal,
            icon = { Icon(Icons.Filled.Timer, null, tint = Solar.Teal, modifier = Modifier.size(14.dp)) })
        FwStatRow("Sprawność magazynu", "${fmt(summary.batteryEfficiencyPct)}%",
            valueColor = Solar.Green,
            icon = { Icon(Icons.Filled.Recycling, null, tint = Solar.Green, modifier = Modifier.size(14.dp)) })
        FwStatRow("Straty", "${fmt(summary.batteryLossesKwh)} kWh",
            valueColor = Solar.Orange,
            icon = { Icon(Icons.Filled.Whatshot, null, tint = Solar.Orange, modifier = Modifier.size(14.dp)) })
    }

    FwCard(title = "Taryfa — wyliczenie") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("G12w (obecna)", fontSize = 11.sp, color = Solar.InkSoft)
                Text("${fmt(summary.costG12wPln)} zł", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Solar.Sky)
                Text("T1 + T2 łącznie", fontSize = 10.sp, color = Solar.Faint)
            }
            Column(Modifier.weight(1f)) {
                Text("G11 (porównanie)", fontSize = 11.sp, color = Solar.InkSoft)
                Text("${fmt(summary.costG11Pln)} zł", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Solar.Purple)
                Text("bez taryf strefowych", fontSize = 10.sp, color = Solar.Faint)
            }
        }
        FwDivider()
        val diff = summary.costG12wPln - summary.costG11Pln
        Text(
            if (diff <= 0f) "G12w oszczędza ok. ${fmt(-diff)} zł w tym okresie."
            else "G11 byłby tańszy o ok. ${fmt(diff)} zł.",
            fontSize = 12.sp,
            color = if (diff <= 0f) Solar.Green else Solar.Orange
        )
    }
}

@Composable
private fun PvStringsCard(resp: SolarStringsResponse?) {
    if (resp == null) {
        FwCard(title = "Produkcja paneli (południe / zachód)") {
            Text("Brak danych…", fontSize = 13.sp, color = Solar.InkSoft)
        }
        return
    }
    if (resp.totalKwh <= 0.0) {
        FwCard(title = "Produkcja paneli (południe / zachód)") {
            Text("Brak zarejestrowanej produkcji w tym okresie.", fontSize = 13.sp, color = Solar.InkSoft)
        }
        return
    }
    FwCard(title = "Produkcja paneli (południe / zachód)") {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                FwGauge(
                    value = (resp.pv1Pct / 100.0).toFloat(),
                    size = 74.dp,
                    strokeWidth = 8.dp,
                    colors = listOf(Solar.Amber, Solar.Orange),
                    trackColor = Solar.Track,
                    segments = 16,
                    center = {
                        Text("${resp.pv1Pct.toInt()}%", fontSize = 14.sp, fontWeight = FontWeight.Black, color = Solar.Ink)
                    }
                )
                Spacer(Modifier.height(5.dp))
                Text("Południe (PV1)", fontSize = 11.sp, color = Solar.InkSoft)
                Text("${fmt(resp.pv1Kwh)} kWh", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Solar.Amber)
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                FwGauge(
                    value = (resp.pv2Pct / 100.0).toFloat(),
                    size = 74.dp,
                    strokeWidth = 8.dp,
                    colors = listOf(Solar.Teal, Solar.Sky),
                    trackColor = Solar.Track,
                    segments = 16,
                    center = {
                        Text("${resp.pv2Pct.toInt()}%", fontSize = 14.sp, fontWeight = FontWeight.Black, color = Solar.Ink)
                    }
                )
                Spacer(Modifier.height(5.dp))
                Text("Zachód (PV2)", fontSize = 11.sp, color = Solar.InkSoft)
                Text("${fmt(resp.pv2Kwh)} kWh", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Solar.Teal)
            }
        }

        FwDivider()

        FwStackedBar(
            segments = listOf(
                resp.pv1Kwh.toFloat() to Solar.Amber,
                resp.pv2Kwh.toFloat() to Solar.Teal
            )
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "Łącznie ${fmt(resp.totalKwh)} kWh w ${resp.daysIncluded} dniach z danymi.",
            fontSize = 12.sp, color = Solar.InkSoft
        )

        if (resp.series.size > 1) {
            PvGroupedBars(resp.series)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(Solar.Amber)
                    )
                    Text("Południe", fontSize = 11.sp, color = Solar.InkSoft)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(Solar.Teal)
                    )
                    Text("Zachód", fontSize = 11.sp, color = Solar.InkSoft)
                }
            }
            Text(
                "Ostatnie ${resp.series.size} dni (kWh/dzień)",
                fontSize = 10.sp, color = Solar.Faint
            )
        }
    }
}

@Composable
private fun PvGroupedBars(series: List<SolarStringDay>) {
    val max = (series.maxOfOrNull { maxOf(it.pv1Kwh, it.pv2Kwh) } ?: 0.0).toFloat()
    if (max <= 0f) return
    Canvas(Modifier.fillMaxWidth().height(96.dp)) {
        val w = this.size.width
        val h = this.size.height
        val n = series.size
        val gap = 3.dp.toPx()
        val pairW = (w - gap * (n - 1)) / n
        val innerGap = 4.dp.toPx()
        val barW = (pairW - innerGap) / 2f
        series.forEachIndexed { i, d ->
            val x0 = i * (pairW + gap)
            val h1 = (d.pv1Kwh / max).toFloat() * (h - 2.dp.toPx())
            val h2 = (d.pv2Kwh / max).toFloat() * (h - 2.dp.toPx())
            drawRoundRect(
                color = Solar.Amber,
                topLeft = Offset(x0, h - h1),
                size = Size(barW, h1),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
            drawRoundRect(
                color = Solar.Teal,
                topLeft = Offset(x0 + barW + innerGap, h - h2),
                size = Size(barW, h2),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}