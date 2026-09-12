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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import java.time.LocalDate

@Composable
fun StatsScreen(viewModel: MainViewModel) {
    val stats by viewModel.dailyStats.collectAsState()
    val summary by viewModel.summaryStats.collectAsState()
    val forecast by viewModel.forecast.collectAsState()

    var selectedTab by remember { mutableStateOf(0) } // 0: Dzień, 1: Miesiąc, 2: Rok, 3: W sumie

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F6F8))
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Deye Cloud Top Header & Filter Tabs (Dzień / Miesiąc / Rok / W sumie)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Janowska 52c • Statystyki", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2C3E50))

            // Filter Tabs Row
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.White,
                shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(4.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    TabButton("Dzień", selectedTab == 0) { selectedTab = 0 }
                    TabButton("Miesiąc", selectedTab == 1) { selectedTab = 1 }
                    TabButton("Rok", selectedTab == 2) { selectedTab = 2 }
                    TabButton("W sumie", selectedTab == 3) { selectedTab = 3 }
                }
            }
        }

        when (selectedTab) {
            0 -> {
                // DZIEŃ
                val t1 = stats?.gridImportT1Kwh ?: 0.0
                val t2 = stats?.gridImportT2Kwh ?: 0.0
                val totalImport = t1 + t2
                val t2Share = if (totalImport > 0) (t2 / totalImport) * 100.0 else 0.0

                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("🌿 Udział Taniej Energii (T2)", fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32), fontSize = 15.sp)
                            Text("${String.format("%.1f", t2Share)}%", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                        }
                        Text("Dzisiejsze oszczędności PLN: +${String.format("%.2f", stats?.todaySavingsPln ?: 0.0)} zł", fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32), fontSize = 13.sp)
                    }
                }

                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("📅 Bilans Dobowy (${stats?.date ?: "Dzisiaj"})", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF2C3E50))

                        StatRow("☀️ Produkcja PV", "${String.format("%.2f", stats?.pvKwh ?: 0.0)} kWh", Color(0xFFF57F17))
                        StatRow("🏠 Zużycie Domu", "${String.format("%.2f", stats?.houseConsumptionKwh ?: 0.0)} kWh", Color(0xFF1565C0))
                        Divider(color = Color(0xFFF0F0F0))
                        StatRow("⚡ Pobór T1 (Drogie)", "${String.format("%.2f", stats?.gridImportT1Kwh ?: 0.0)} kWh", Color(0xFFC62828))
                        StatRow("🌙 Pobór T2 (Tanie)", "${String.format("%.2f", stats?.gridImportT2Kwh ?: 0.0)} kWh", Color(0xFF2E7D32))
                        StatRow("📤 Eksport do Sieci", "${String.format("%.2f", stats?.gridExportKwh ?: 0.0)} kWh", Color(0xFF00897B))
                        Divider(color = Color(0xFFF0F0F0))
                        StatRow("💵 Koszt G12w / G11", "${String.format("%.2f", stats?.costG12wPln ?: 0.0)} zł / ${String.format("%.2f", stats?.costG11Pln ?: 0.0)} zł", Color(0xFF333333))
                    }
                }
            }
            1, 2, 3 -> {
                // MIESIĄC / ROK / W SUMIE
                val periodName = when(selectedTab) {
                    1 -> "Podsumowanie Miesięczne"
                    2 -> "Podsumowanie Roczne"
                    else -> "Podsumowanie Całkowite (W sumie)"
                }

                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("📈 Zysk okresu", fontWeight = FontWeight.Bold, color = Color(0xFF1565C0), fontSize = 15.sp)
                            Text("+${String.format("%.2f", summary?.periodSavingsPln ?: 0.0)} zł", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1565C0))
                        }
                        Text("Zakres: ${summary?.from ?: ""} do ${summary?.to ?: ""}", fontSize = 12.sp, color = Color(0xFF1976D2))
                    }
                }

                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("📊 $periodName", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF2C3E50))

                        StatRow("☀️ Łączna Produkcja PV", "${String.format("%.2f", summary?.pvKwh ?: 0.0)} kWh", Color(0xFFF57F17))
                        StatRow("🏠 Łączne Zużycie Domu", "${String.format("%.2f", summary?.houseConsumptionKwh ?: 0.0)} kWh", Color(0xFF1565C0))
                        Divider(color = Color(0xFFF0F0F0))
                        StatRow("⚡ Suma Pobór T1", "${String.format("%.2f", summary?.gridImportT1Kwh ?: 0.0)} kWh", Color(0xFFC62828))
                        StatRow("🌙 Suma Pobór T2", "${String.format("%.2f", summary?.gridImportT2Kwh ?: 0.0)} kWh", Color(0xFF2E7D32))
                        StatRow("📤 Łączny Eksport", "${String.format("%.2f", summary?.gridExportKwh ?: 0.0)} kWh", Color(0xFF00897B))
                        Divider(color = Color(0xFFF0F0F0))
                        StatRow("💵 Koszt G12w / G11", "${String.format("%.2f", summary?.costG12wPln ?: 0.0)} zł / ${String.format("%.2f", summary?.costG11Pln ?: 0.0)} zł", Color(0xFF333333))
                    }
                }
            }
        }
    }
}

@Composable
fun TabButton(text: String, isSelected: Boolean, onClick: () -> Unit) {
    val bgColor = if (isSelected) Color(0xFF1976D2) else Color.Transparent
    val textColor = if (isSelected) Color.White else Color.Gray

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        onClick = onClick
    ) {
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Text(text, color = textColor, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}

@Composable
fun StatRow(label: String, value: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color(0xFF555555), fontSize = 14.sp)
        Text(value, fontWeight = FontWeight.Bold, color = color, fontSize = 15.sp)
    }
}
