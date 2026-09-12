package com.example.deyemonitor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun WskaznikiScreen(viewModel: MainViewModel) {
    val summary by viewModel.summaryStats.collectAsState()
    val liveStatus by viewModel.liveStatus.collectAsState()
    val selfSuffInfo by viewModel.selfSufficiency.collectAsState()
    val batteryRange by viewModel.batteryRange.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F6F8))
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("⚡ Panel Wskaźników & Roadmapa", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2C3E50))

        // 1. Sprawność magazynu energii (Round-trip efficiency)
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🔋 Sprawność Magazynu (RTE)", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF2C3E50))
                    Text("${String.format("%.1f", summary?.batteryEfficiencyPct ?: 0.0)}%", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF7B1FA2))
                }
                StatRow("⚡ Suma Wtłoczenia (Ładowanie)", "${String.format("%.2f", summary?.batteryChargeKwh ?: 0.0)} kWh", Color(0xFF1565C0))
                StatRow("🔋 Suma Rozładowania", "${String.format("%.2f", summary?.batteryDischargeKwh ?: 0.0)} kWh", Color(0xFF2E7D32))
                StatRow("📉 Suma Strat Energii", "${String.format("%.2f", summary?.batteryLossesKwh ?: 0.0)} kWh", Color(0xFFC62828))
            }
        }

        // 2. Wskaźnik Samowystarczalności
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🛡️ Wskaźnik Samowystarczalności", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF2C3E50))
                    Text("${String.format("%.1f", selfSuffInfo?.todaySelfSufficiencyPct ?: 0.0)}%", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                }
                StatRow("Stopień niezależności (Dzisiaj)", "${String.format("%.1f", selfSuffInfo?.todaySelfSufficiencyPct ?: 0.0)}%", Color(0xFF2E7D32))
                StatRow("Stopień niezależności (Miesiąc)", "${String.format("%.1f", selfSuffInfo?.monthSelfSufficiencyPct ?: 0.0)}%", Color(0xFF1565C0))
                
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🔥 Passa bez poboru z sieci:", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color(0xFFE65100))
                    Text("${selfSuffInfo?.currentStreakDays ?: 0} dni (Rekord: ${selfSuffInfo?.maxStreakDays ?: 0})", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFFE65100))
                }

                if (selfSuffInfo?.achievements?.isNotEmpty() == true) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("🏆 Odznaki Grywalizacji:", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF2C3E50))
                    selfSuffInfo?.achievements?.forEach { ach ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${if (ach.unlocked) "✅" else "🔒"} ${ach.title}", fontSize = 12.sp, color = if (ach.unlocked) Color(0xFF2E7D32) else Color.Gray)
                            Text(ach.desc, fontSize = 11.sp, color = Color.Gray)
                        }
                    }
                }
            }
        }

        // 3. Dynamiczny kalkulator zasięgu baterii (Zakres 20-100%)
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("⏱️ Dynamiczny Zasięg Baterii", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF2C3E50))
                    val statusText = when(batteryRange?.status) {
                        "Discharging" -> "🔋 Rozładowanie"
                        "Charging" -> "⚡ Ładowanie"
                        else -> "⏳ Czuwanie"
                    }
                    Text(statusText, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1565C0))
                }

                val soc = batteryRange?.soc ?: (liveStatus?.soc ?: 50.0)
                val reserveSoc = batteryRange?.reserveSoc ?: 20.0
                val rangeFormatted = batteryRange?.estimatedRangeFormatted ?: "7.0 godz. do rezerwy (20%)"
                val avgLoad = batteryRange?.averageLoad1hW ?: (liveStatus?.housePower ?: 500.0)
                val solarHours = batteryRange?.solarHoursToFull ?: 0.0

                StatRow("SOC Baterii (Zakres 20-100%)", "${soc.toInt()}% (Rezerwa: ${reserveSoc.toInt()}%)", Color(0xFF7B1FA2))
                StatRow("Średnie obciążenie domu (1h)", "${avgLoad.toInt()} W", Color(0xFF1565C0))
                StatRow("Szacowany czas pracy", rangeFormatted, Color(0xFF2E7D32))

                if (solarHours > 0.0) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFFFF3E0)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("☀️ Ładowanie ze słońca do 100%:", fontSize = 12.sp, color = Color(0xFFE65100), fontWeight = FontWeight.Medium)
                            Text("~${solarHours} godz.", fontSize = 13.sp, color = Color(0xFFE65100), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 4. Monitor Napięcia Fazowego & Symulator Taryf (Roadmap features)
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("🌐 Jakość Sieci & Monitor Napięcia", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF2C3E50))
                StatRow("Faza L1 / L2 / L3", "232V / 234V / 231V (Stabilnie)", Color(0xFF2E7D32))
                Text("Próg alarmowy odcięcia: 253V (Brak incydentów)", fontSize = 13.sp, color = Color.Gray)
            }
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("💡 Symulator Taryf G11 vs G12w", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF2C3E50))
                val g11Cost = summary?.costG11Pln ?: 0.0
                val g12wCost = summary?.costG12wPln ?: 0.0
                val diff = g11Cost - g12wCost
                StatRow("Koszty w G11 (Płaska)", "${String.format("%.2f", g11Cost)} zł", Color(0xFFC62828))
                StatRow("Koszty w G12w (DwuStrefowa)", "${String.format("%.2f", g12wCost)} zł", Color(0xFF2E7D32))
                Text("Oszczędność dzięki G12w: +${String.format("%.2f", maxOf(0.0, diff))} zł 🎉", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF1565C0))
            }
        }
    }
}
