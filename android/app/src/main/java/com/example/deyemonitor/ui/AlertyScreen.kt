package com.example.deyemonitor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.data.AlertItem
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar

@Composable
fun AlertyScreen(viewModel: MainViewModel, onBack: () -> Unit = {}) {
    val alerts by viewModel.alerts.collectAsState()

    Column(
        modifier = Modifier
            .background(Solar.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .bg(Solar.Card2)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.ArrowBack, null, tint = Solar.InkSoft, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.padding(start = 8.dp)) {
                Text("Powiadomienia", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
                Text("${alerts.size} aktywnych alertów", fontSize = 12.sp, color = Solar.Faint)
            }
        }

        if (alerts.isEmpty()) {
            FwCard(title = "Powiadomienia") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.NotificationsNone, null, tint = Solar.Faint, modifier = Modifier.size(20.dp))
                    Text("Brak aktywnych alertów", fontSize = 13.sp, color = Solar.InkSoft, modifier = Modifier.padding(start = 8.dp))
                }
            }
        } else {
            alerts.forEach { AlertRow(it) }
        }

        FwCard(title = "Raporty automatyczne") {
            var autoReports by rememberSaveable { mutableStateOf(true) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Description, null, tint = EnergyColors.Accent, modifier = Modifier.size(18.dp))
                Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                    Text("Raport tygodniowy", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink)
                    Text("Podsumowanie e-mail co poniedziałek", fontSize = 12.sp, color = Solar.Faint)
                }
                Switch(
                    checked = autoReports,
                    onCheckedChange = { autoReports = it }
                )
            }
        }
    }
}

@Composable
private fun AlertRow(item: AlertItem) {
    val tint = when (item.type) {
        "error", "danger", "critical" -> EnergyColors.Crit
        "warning" -> EnergyColors.Warn
        "info" -> EnergyColors.Accent
        else -> EnergyColors.Serious
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .bg(Solar.Card)
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 3.dp)
                .size(10.dp)
                .clip(CircleShape)
                .background(tint)
        )
        Column {
            Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink)
            Text(item.message, fontSize = 12.5.sp, color = Solar.InkSoft, lineHeight = 17.sp, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

private fun Modifier.bg(color: Color) = this.background(color)