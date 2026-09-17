package com.example.deyemonitor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.SolarPower
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.data.BatteryRangeResponse
import com.example.deyemonitor.data.DiagnosticsResponse
import com.example.deyemonitor.data.LiveStatus
import com.example.deyemonitor.data.SelfSufficiencyResponse
import com.example.deyemonitor.data.SummaryStats
import com.example.deyemonitor.R
import com.example.deyemonitor.ui.theme.Solar

private fun fmt(v: Double) = String.format("%.1f", v)

@Composable
fun WskaznikiScreen(viewModel: MainViewModel) {
    val summary by viewModel.summaryStats.collectAsState()
    val live by viewModel.liveStatus.collectAsState()
    val selfSuff by viewModel.selfSufficiency.collectAsState()
    val range by viewModel.batteryRange.collectAsState()
    val diag by viewModel.diagnostics.collectAsState()

    FwScreen {
        FwTitle("Wskaźniki", "Sprawność i samowystarczalność")
        RteCard(summary)
        SelfSufficiencyCard(selfSuff)
        BatteryRangeCard(range, live)
        HealthCard(diag)
        TariffSimulatorCard(summary)
    }
}

@Composable
private fun RteCard(summary: SummaryStats?) {
    val eff = summary?.batteryEfficiencyPct ?: 0.0
    FwCard(title = "Sprawność magazynu") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            FwGauge(
                value = (eff / 100.0).toFloat(),
                colors = listOf(Solar.Green, Solar.Teal),
                size = 110.dp,
                center = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${eff.toInt()}%", fontSize = 21.sp, fontWeight = FontWeight.Black, color = Solar.Ink)
                        Text("RTE", fontSize = 10.sp, color = Solar.InkSoft)
                    }
                }
            )
            Column(Modifier.weight(1f)) {
                FwStatRow("Napełniono", "${fmt(summary?.batteryChargeKwh ?: 0.0)} kWh",
                    icon = { Icon(Icons.Filled.Bolt, null, tint = Solar.Teal, modifier = Modifier.size(14.dp)) })
                FwStatRow("Rozładowano", "${fmt(summary?.batteryDischargeKwh ?: 0.0)} kWh",
                    icon = { Icon(Icons.Filled.Timer, null, tint = Solar.Teal, modifier = Modifier.size(14.dp)) })
                FwStatRow("Straty", "${fmt(summary?.batteryLossesKwh ?: 0.0)} kWh",
                    valueColor = Solar.Orange,
                    icon = { Icon(Icons.Filled.Whatshot, null, tint = Solar.Orange, modifier = Modifier.size(14.dp)) })
            }
        }
    }
}

@Composable
private fun SelfSufficiencyCard(resp: SelfSufficiencyResponse?) {
    val today = resp?.todaySelfSufficiencyPct ?: 0.0
    val month = resp?.monthSelfSufficiencyPct ?: 0.0
    val streak = resp?.currentStreakDays ?: 0
    val maxStreak = resp?.maxStreakDays ?: 0

    FwCard(title = "Samowystarczalność") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            FwGauge(
                value = (today / 100.0).toFloat(),
                colors = listOf(Solar.Teal, Solar.Purple),
                size = 110.dp,
                center = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${today.toInt()}%", fontSize = 21.sp, fontWeight = FontWeight.Black, color = Solar.Ink)
                        Text("dziś", fontSize = 10.sp, color = Solar.InkSoft)
                    }
                }
            )
            Column(Modifier.weight(1f)) {
                FwStatRow("Miesiąc", "${month.toInt()}%",
                    valueColor = Solar.Purple,
                    icon = { Icon(Icons.Filled.SolarPower, null, tint = Solar.Purple, modifier = Modifier.size(14.dp)) })
                FwStatRow("Seria (rekord)", "$streak dni ($maxStreak)",
                    valueColor = if (streak > 0) Solar.Green else Solar.InkSoft,
                    icon = { Icon(Icons.Filled.CheckCircle, null, tint = Solar.Green, modifier = Modifier.size(14.dp)) })
            }
        }
        if (resp?.last7Days?.isNotEmpty() == true) {
            FwDivider()
            Text("Ostatnie 7 dni", fontSize = 11.sp, color = Solar.InkSoft)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                resp.last7Days.take(7).forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(d.date.takeLast(5), fontSize = 11.sp, color = Solar.InkSoft, modifier = Modifier.size(48.dp))
                        ThinBar((d.selfSufficiencyPct / 100.0).toFloat(), Solar.Teal, Modifier.weight(1f))
                        Text("${d.selfSufficiencyPct.toInt()}%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Solar.Ink, modifier = Modifier.size(38.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryRangeCard(range: BatteryRangeResponse?, live: LiveStatus?) {
    val status = range?.status ?: "—"
    val statusColor = when (status) {
        "Discharging" -> Solar.Orange
        "Charging" -> Solar.Teal
        "Standby" -> Solar.Sky
        "ok" -> Solar.Green
        "low" -> Solar.Orange
        else -> Solar.InkSoft
    }
    FwCard(title = "Zasięg baterii") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LottieIcon(R.raw.battery, Icons.Filled.BatteryChargingFull, Solar.Teal, 46.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    range?.estimatedRangeFormatted ?: "—",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    color = Solar.Ink
                )
                Text("do wyczerpania (est.)", fontSize = 11.sp, color = Solar.InkSoft)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("SOC", fontSize = 10.sp, color = Solar.InkSoft)
                Text("${range?.soc?.toInt() ?: live?.soc?.toInt() ?: 0}%",
                    fontSize = 17.sp, fontWeight = FontWeight.Black, color = Solar.Teal)
            }
        }
        FwDivider()
        FwStatRow("Poziom teraz", "${fmt(range?.currentSocKwh ?: 0.0)} kWh", icon = {
            Icon(Icons.Filled.BatteryChargingFull, null, tint = Solar.Teal, modifier = Modifier.size(14.dp))
        })
        FwStatRow("Zużycie domu", "${fmt((range?.housePowerW ?: 0.0) / 1000.0)} kW", icon = {
            Icon(Icons.Filled.Home, null, tint = Solar.InkSoft, modifier = Modifier.size(14.dp))
        })
        FwStatRow("Pobór z baterii", "${fmt((range?.batteryPowerW ?: 0.0) / 1000.0)} kW", icon = {
            Icon(Icons.Filled.NorthEast, null, tint = Solar.Amber, modifier = Modifier.size(14.dp))
        })
        FwDivider()
        val shtf = range?.solarHoursToFull ?: 0.0
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FwPill("Stan: $status", statusColor, statusColor.copy(alpha = 0.12f))
            if (shtf > 0.0) {
                FwPill(
                    "Słońce do pełna ~${fmt(shtf)} h",
                    Solar.Amber,
                    Solar.Amber.copy(alpha = 0.12f)
                )
            }
        }
    }
}

@Composable
private fun HealthCard(diag: DiagnosticsResponse?) {
    val soh = diag?.estimatedSoh ?: 100.0
    FwCard(title = "Kondycja baterii") {
        FwGauge(
            value = (soh / 100.0).toFloat(),
            colors = listOf(Solar.Green, Solar.Teal),
            size = 108.dp,
            center = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${soh.toInt()}%", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Solar.Ink)
                    Text("SOH", fontSize = 10.sp, color = Solar.InkSoft)
                }
            }
        )
        FwDivider()
        FwStatRow(
            "Szacowane cykle",
            "${diag?.estimatedCycles?.toInt() ?: 0}",
            icon = { Icon(Icons.Filled.BatteryChargingFull, null, tint = Solar.Teal, modifier = Modifier.size(14.dp)) }
        )
        FwStatRow(
            "Falownik / bateria",
            "${fmt(diag?.inverterTemp ?: 0.0)}°C / ${fmt(diag?.batteryTemp ?: 0.0)}°C",
            icon = { Icon(Icons.Filled.Thermostat, null, tint = Solar.Orange, modifier = Modifier.size(14.dp)) }
        )
    }
}

@Composable
private fun TariffSimulatorCard(summary: SummaryStats?) {
    if (summary == null) return
    FwCard(title = "Taryfa — G11 vs G12w") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(Icons.Filled.Payments, Solar.Purple, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text("Twoja obecna G12w", fontSize = 11.sp, color = Solar.InkSoft)
                Text("${fmt(summary.costG12wPln)} zł", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Solar.Ink)
            }
            FwPill("${fmt(summary.costG11Pln)} zł", Solar.Purple, Solar.Purple.copy(alpha = 0.12f))
        }
        Spacer(Modifier.height(2.dp))
        val diff = summary.costG12wPln - summary.costG11Pln
        Text(
            if (diff <= 0.0) "W tym okresie oszczędzasz vs G11: ${fmt(-diff)} zł."
            else "G11 byłby tu tańszy o ${fmt(diff)} zł.",
            fontSize = 12.sp,
            color = if (diff <= 0.0) Solar.Green else Solar.Orange
        )
    }
}