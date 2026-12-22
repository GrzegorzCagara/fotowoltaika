package com.example.deyemonitor.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.data.SummaryStats
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar

private fun oneDecimal(v: Double) = "%.1f".format(v).replace('.', ',')

@Composable
fun InverterLossCard(s: SummaryStats) {
    if (!s.inverterMetricsAvailable) return

    FwCard(title = "Straty falownika", aside = { FwPill(lossSource(s)) }) {
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(oneDecimal(s.inverterLossesKwh), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
                Text(" kWh", fontSize = 15.sp, color = Solar.InkSoft, modifier = Modifier.padding(bottom = 6.dp))
            }
            Text("zamienione w ciepło przy przetwarzaniu prądu", fontSize = 13.sp, color = Solar.InkSoft)
        }
        ThinBar((s.inverterEfficiencyPct / 100.0).toFloat(), EnergyColors.Accent, height = 8.dp)
        FwStatRow("Sprawność falownika", "${oneDecimal(s.inverterEfficiencyPct)}%")
        FwStatRow("Weszło do falownika", "${oneDecimal(s.inverterInputKwh)} kWh")
        FwStatRow("Wyszło z falownika", "${oneDecimal(s.inverterOutputKwh)} kWh")
        if (s.inverterMeasuredDays < s.inverterDays) {
            Text(
                "Dni bez pomiaru są szacowane. Prawdziwe straty są zwykle większe, bo szacunek pomija bieg jałowy.",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = Solar.Faint
            )
        }
    }
}

private fun lossSource(s: SummaryStats): String = when (s.inverterMeasuredDays) {
    s.inverterDays -> "Pomiar"
    0 -> "Szacunek"
    else -> "Pomiar: ${s.inverterMeasuredDays} z ${s.inverterDays} dni"
}
