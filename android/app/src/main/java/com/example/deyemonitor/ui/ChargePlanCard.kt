package com.example.deyemonitor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.data.ChargePlanResponse
import com.example.deyemonitor.data.ChargeSlot
import com.example.deyemonitor.data.PlanComparison
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs

private const val HOURS_FOR_COMPARISON = 24

@Composable
fun ChargePlanCard(plan: ChargePlanResponse, controls: @Composable () -> Unit = {}) {
    FwCard(title = "Plan baterii", aside = { PlanPill(plan.dryRun) }) {
        if (plan.available) {
            plan.slots.forEach { SlotRow(it) }
        } else {
            Text("Zbieram dane do planu.", fontSize = 14.sp, color = Solar.InkSoft)
        }
        plan.comparison?.let { ComparisonText(it) }
        if (plan.dryRun) {
            Text(
                "To tylko podgląd. Falownik działa według własnych ustawień lub Deye Cloud.",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = Solar.Faint
            )
        }
        controls()
    }
}

@Composable
private fun PlanPill(dryRun: Boolean) {
    if (dryRun) FwPill("Na sucho")
    else FwPill("Steruje", EnergyColors.Good, EnergyColors.Good.copy(alpha = 0.12f))
}

@Composable
private fun SlotRow(slot: ChargeSlot) {
    val start = LocalDateTime.parse(slot.start)
    val end = LocalDateTime.parse(slot.end)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.width(92.dp)) {
            Text(
                "${start.toLocalTime()}–${end.toLocalTime()}",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Solar.Ink
            )
            Text(if (slot.zone == "T1") "drogi prąd" else "tani prąd", fontSize = 11.sp, color = Solar.Faint)
        }
        Text(
            slot.action(),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = slot.actionColor(),
            modifier = Modifier.weight(1f)
        )
        Text("${slot.expectedEndSoc}%", fontSize = 14.sp, color = Solar.InkSoft)
    }
}

private fun ChargeSlot.action(): String = when (mode) {
    "charge" -> "Ładuj do $targetSoc%"
    "hold" -> "Trzymaj baterię"
    else -> "Zasilaj dom z baterii"
}

private fun ChargeSlot.actionColor(): Color = when (mode) {
    "charge" -> EnergyColors.Accent
    "hold" -> Solar.InkSoft
    else -> EnergyColors.Batt
}

@Composable
private fun ComparisonText(c: PlanComparison) {
    if (c.hours < HOURS_FOR_COMPARISON || c.since == null) {
        Text("Porównanie kosztów pojawi się po pierwszej dobie.", fontSize = 13.sp, color = Solar.InkSoft)
        return
    }
    val since = LocalDate.parse(c.since)
    val result = if (c.savedPln >= 0) "taniej" else "drożej"
    Text(
        "Od ${since.dayOfMonth}.${"%02d".format(since.monthValue)} z tym planem byłoby o " +
            "${decimals(abs(c.savedPln), 2)} zł $result. Drogi prąd z sieci: " +
            "${decimals(c.plannedT1Kwh, 1)} zamiast ${decimals(c.realT1Kwh, 1)} kWh.",
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = Solar.InkSoft
    )
}

private fun decimals(v: Double, digits: Int) = "%.${digits}f".format(v).replace('.', ',')
