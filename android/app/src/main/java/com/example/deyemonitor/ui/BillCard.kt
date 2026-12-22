package com.example.deyemonitor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.data.SummaryStats
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar
import kotlin.math.abs

private fun zl(v: Double) = "%.2f".format(v).replace('.', ',')
private fun kwh(v: Double) = "%.1f".format(v).replace('.', ',')

@Composable
fun BillCard(s: SummaryStats) {
    val importKwh = s.gridImportT1Kwh + s.gridImportT2Kwh

    FwCard(title = "Koszt prądu z sieci") {
        if (importKwh < 0.05) {
            Text("W tym okresie dom nie pobierał prądu z sieci.", fontSize = 13.sp, color = Solar.InkSoft)
            return@FwCard
        }
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(zl(s.costG12wPln), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
                Text(" zł", fontSize = 15.sp, color = Solar.InkSoft, modifier = Modifier.padding(bottom = 6.dp))
            }
            Text("za ${kwh(importKwh)} kWh w taryfie G12W", fontSize = 13.sp, color = Solar.InkSoft)
        }
        FwStackedBar(
            segments = listOf(
                s.gridImportT1Kwh.toFloat() to EnergyColors.T1,
                s.gridImportT2Kwh.toFloat() to EnergyColors.T2
            )
        )
        ZoneRow(EnergyColors.T1, "T1 droga", s.gridImportT1Kwh, s.costT1Pln)
        ZoneRow(EnergyColors.T2, "T2 tania", s.gridImportT2Kwh, s.costT2Pln)
        FwDivider()
        Text(g11Comparison(s.costG11Pln, s.costG12wPln), fontSize = 13.sp, lineHeight = 18.sp, color = Solar.InkSoft)
    }
}

private fun g11Comparison(g11: Double, g12w: Double): String {
    val difference = g11 - g12w
    val verdict = when {
        abs(difference) < 0.005 -> "tyle samo"
        difference > 0 -> "o ${zl(difference)} zł więcej"
        else -> "o ${zl(-difference)} zł mniej"
    }
    return "W taryfie G11 ten sam prąd kosztowałby ${zl(g11)} zł, czyli $verdict."
}

@Composable
private fun ZoneRow(color: Color, name: String, energy: Double, cost: Double) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Text(name, fontSize = 13.sp, color = Solar.InkSoft, modifier = Modifier.weight(1f))
        Text("${kwh(energy)} kWh", fontSize = 13.sp, color = Solar.InkSoft)
        Text("${zl(cost)} zł", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink)
    }
}
