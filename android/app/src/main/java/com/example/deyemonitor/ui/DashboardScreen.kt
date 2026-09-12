package com.example.deyemonitor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun DashboardScreen(viewModel: MainViewModel) {
    val live by viewModel.liveStatus.collectAsState()
    val advisor by viewModel.advisor.collectAsState()
    val diag by viewModel.diagnostics.collectAsState()
    val alerts by viewModel.alerts.collectAsState()

    val isT2 = live?.tariffZone == "T2"
    val tariffContainerColor = if (isT2) Color(0xFFE8F5E9) else Color(0xFFFFEBEE)
    val tariffContentColor = if (isT2) Color(0xFF2E7D32) else Color(0xFFC62828)
    val tariffText = if (isT2) "PGE T2 • Taryfa tania (Noc/Weekend)" else "PGE T1 • Taryfa szczytowa (Droga)"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F6F8))
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Janowska 52c", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2C3E50))
                Text("Lublin • Deye 12kW Hybrid", fontSize = 12.sp, color = Color.Gray)
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFFE8F5E9)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("🌧️", fontSize = 12.sp)
                    Text("12°C", color = Color(0xFF2E7D32), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // System Intelligent Alerts
        if (alerts.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                alerts.forEach { alert ->
                    val (bgColor, contentColor, icon) = when (alert.type) {
                        "success" -> Triple(Color(0xFFE8F5E9), Color(0xFF2E7D32), "🟢")
                        "warning" -> Triple(Color(0xFFFFF3E0), Color(0xFFE65100), "⚠️")
                        else -> Triple(Color(0xFFFFEBEE), Color(0xFFC62828), "🚨")
                    }
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = bgColor),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(icon, fontSize = 18.sp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(alert.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = contentColor)
                                Text(alert.message, fontSize = 12.sp, color = contentColor)
                            }
                        }
                    }
                }
            }
        }

        // Tariff Banner Card
        Card(
            colors = CardDefaults.cardColors(containerColor = tariffContainerColor),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(if (isT2) "🌙" else "⚡", fontSize = 26.sp)
                Column {
                    Text("Aktywna Strefa PGE G12w", color = tariffContentColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(tariffText, color = tariffContentColor, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Intelligent Night Charging Advisor Card
        advisor?.let { adv ->
            val cardBg = if (adv.shouldCharge) Color(0xFFFFF3E0) else Color(0xFFE8F5E9)
            val textColor = if (adv.shouldCharge) Color(0xFFE65100) else Color(0xFF2E7D32)
            Card(
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("🧠", fontSize = 26.sp)
                    Column {
                        Text("Inteligentny Doradca Nocny (21:30)", color = textColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(adv.recommendation, color = textColor, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        // --- SYSTEM HEALTH & DIAGNOSTICS CARD (SOH & Asymmetry) ---
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🩺", fontSize = 18.sp)
                        Text("Stan Zdrowia Systemu (Diagnostyka)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF2C3E50))
                    }
                    val soh = diag?.estimatedSoh ?: 100.0
                    Text("SOH: ${soh}%", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF2E7D32))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TempBadge("🌡️ Falownik", "${diag?.inverterTemp ?: 30.0}°C")
                    TempBadge("🔋 Akumulator", "${diag?.batteryTemp ?: 25.0}°C")
                    TempBadge("🔄 Cykle LiFePO4", "${diag?.estimatedCycles ?: 0.0}")
                }

                if (diag?.warnings.isNullOrEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFE8F5E9)
                    ) {
                        Text(
                            "✅ Brak usterek: Stringi PV (Południe/Zachód) w normie, brak cienia i asymetrii.",
                            color = Color(0xFF2E7D32),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else {
                    diag?.warnings?.forEach { warning ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFFFEBEE)
                        ) {
                            Text(
                                warning,
                                color = Color(0xFFC62828),
                                fontSize = 12.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // --- DEYE CLOUD POWER FLOW DIAGRAM ---
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Przepływ mocy", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF2C3E50))
                    Text("100% Offline Local", fontSize = 11.sp, color = Color(0xFF1976D2), fontWeight = FontWeight.Bold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DeyeNode(
                        title = "Produkcja PV",
                        value = "${live?.totalPvPower ?: 0.0} W",
                        icon = "☀️",
                        color = Color(0xFFF57F17)
                    )
                    
                    val grid = live?.gridPower ?: 0.0
                    val gridLabel = if (grid > 0) "Pobór: $grid W" else "Eksport: ${absVal(grid)} W"
                    val gridColor = if (grid > 0) Color(0xFFC62828) else Color(0xFF2E7D32)
                    DeyeNode(
                        title = "Sieć PGE",
                        value = gridLabel,
                        icon = "🗼",
                        color = gridColor
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFE3F2FD))
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🎛️", fontSize = 20.sp)
                        Text("Falownik Hybrydowy Deye 12kW", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF1565C0))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val soc = live?.soc ?: 0.0
                    val batPower = live?.batteryPower ?: 0.0
                    val batText = if (batPower < 0) "Ładowanie: ${absVal(batPower)}W" else "Praca: ${batPower}W"
                    DeyeNode(
                        title = "Akumulator (${soc.toInt()}%)",
                        value = batText,
                        icon = "🔋",
                        color = Color(0xFF7B1FA2)
                    )

                    DeyeNode(
                        title = "Obciążenie Domu",
                        value = "${live?.housePower ?: 0.0} W",
                        icon = "🏠",
                        color = Color(0xFF1565C0)
                    )
                }
            }
        }

        // Battery SOC Detailed Card
        val soc = live?.soc ?: 0.0
        val socColor = when {
            soc > 50 -> Color(0xFF2E7D32)
            soc > 20 -> Color(0xFFF57F17)
            else -> Color(0xFFC62828)
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🔋", fontSize = 20.sp)
                        Text("Magazyn Energii (SOC)", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Text("${soc}%", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = socColor)
                }

                LinearProgressIndicator(
                    progress = (soc / 100.0).toFloat(),
                    color = socColor,
                    trackColor = Color(0xFFE0E0E0),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(RoundedCornerShape(7.dp))
                )
            }
        }

        // PV Breakdown (Południe / Zachód)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DetailCard(title = "PV 1 (Południe)", value = "${live?.pv1Power ?: 0.0} W", icon = "☀️", modifier = Modifier.weight(1f))
            DetailCard(title = "PV 2 (Zachód)", value = "${live?.pv2Power ?: 0.0} W", icon = "🌤️", modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun TempBadge(label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFFF8F9FA),
        border = BorderStroke(1.dp, Color(0xFFE0E0E0))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, fontSize = 11.sp, color = Color.Gray)
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2C3E50))
        }
    }
}

@Composable
fun DeyeNode(title: String, value: String, icon: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFFF8F9FA),
        border = BorderStroke(1.dp, Color(0xFFE0E0E0)),
        modifier = Modifier.width(160.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(icon, fontSize = 16.sp)
                Text(title, fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Medium)
            }
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color)
        }
    }
}

@Composable
fun DetailCard(title: String, value: String, icon: String, modifier: Modifier = Modifier) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(icon, fontSize = 16.sp)
                Text(title, fontSize = 13.sp, color = Color.Gray)
            }
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF222222))
        }
    }
}

fun absVal(v: Double): Double = if (v < 0) -v else v
