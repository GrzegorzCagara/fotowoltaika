package com.example.deyemonitor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.data.ChargePlanResponse
import com.example.deyemonitor.data.ControlCommand
import com.example.deyemonitor.data.ControlStatus
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar
import java.time.LocalDateTime

@Composable
fun BatteryControls(plan: ChargePlanResponse, busy: Boolean, requestError: String?, onCommand: (ControlCommand) -> Unit) {
    val control = plan.control ?: return
    if (!control.probed) return
    var toConfirm by remember { mutableStateOf<ControlCommand?>(null) }
    val currentSlot = plan.slots.firstOrNull()
    val expensiveNow = currentSlot?.zone == "T1"
    val untilHour = currentSlot?.let { LocalDateTime.parse(it.end).toLocalTime().toString() }.orEmpty()

    fun request(command: ControlCommand) {
        if (confirmationText(command, expensiveNow) == null) onCommand(command) else toConfirm = command
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FwDivider()
        Text(
            if (busy) "Wysyłam do falownika…" else statusText(control, untilHour),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Solar.Ink
        )
        (requestError ?: control.error)?.let {
            Text(it, fontSize = 13.sp, lineHeight = 18.sp, color = EnergyColors.Serious)
        }
        if (control.mode == "auto") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (control.override == null) {
                    ControlButton("Naładuj teraz", !busy) { request(ControlCommand.CHARGE_NOW) }
                    ControlButton("Wstrzymaj baterię", !busy) { request(ControlCommand.HOLD) }
                } else {
                    ControlButton("Wróć do planu", !busy, primary = true) { request(ControlCommand.FOLLOW_PLAN) }
                }
            }
            Row { ControlButton("Wyłącz sterowanie", !busy) { request(ControlCommand.DISABLE) } }
        } else {
            Row { ControlButton("Włącz sterowanie", !busy, primary = true) { request(ControlCommand.ENABLE) } }
        }
    }

    toConfirm?.let { command ->
        AlertDialog(
            onDismissRequest = { toConfirm = null },
            containerColor = Solar.Card2,
            title = { Text(confirmationTitle(command), color = Solar.Ink) },
            text = { Text(confirmationText(command, expensiveNow).orEmpty(), color = Solar.InkSoft) },
            confirmButton = {
                TextButton(onClick = { toConfirm = null; onCommand(command) }) { Text("Tak", color = EnergyColors.Accent) }
            },
            dismissButton = {
                TextButton(onClick = { toConfirm = null }) { Text("Anuluj", color = Solar.InkSoft) }
            }
        )
    }
}

private fun statusText(control: ControlStatus, untilHour: String): String = when {
    control.mode == "conflict" -> "Sterowanie zatrzymane: ktoś inny zmienia ustawienia falownika."
    control.mode != "auto" -> "Sterowanie wyłączone"
    control.override == "charge" -> "Ładuję baterię do $untilHour"
    control.override == "hold" -> "Bateria wstrzymana do $untilHour"
    else -> "Falownik działa według planu"
}

private fun confirmationTitle(command: ControlCommand): String = when (command) {
    ControlCommand.ENABLE -> "Włączyć sterowanie?"
    ControlCommand.DISABLE -> "Wyłączyć sterowanie?"
    ControlCommand.CHARGE_NOW -> "Ładować teraz?"
    ControlCommand.HOLD -> "Wstrzymać baterię?"
    ControlCommand.FOLLOW_PLAN -> "Wrócić do planu?"
}

private fun confirmationText(command: ControlCommand, expensiveNow: Boolean): String? = when (command) {
    ControlCommand.ENABLE -> "Najpierw odłącz Deye Cloud, inaczej będzie nadpisywać plan."
    ControlCommand.DISABLE -> "Bateria będzie zasilać dom, ale nie będzie ładowana z sieci w tanich godzinach."
    ControlCommand.CHARGE_NOW -> "Teraz jest drogi prąd (T1).".takeIf { expensiveNow }
    ControlCommand.HOLD -> "Teraz jest drogi prąd (T1), a dom będzie go brał z sieci.".takeIf { expensiveNow }
    ControlCommand.FOLLOW_PLAN -> null
}

@Composable
private fun RowScope.ControlButton(text: String, enabled: Boolean, primary: Boolean = false, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clip(RoundedCornerShape(14.dp))
            .background(if (primary) EnergyColors.Accent else Solar.Card3)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 8.dp)
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (primary) Color.Black else Solar.Ink)
    }
}
