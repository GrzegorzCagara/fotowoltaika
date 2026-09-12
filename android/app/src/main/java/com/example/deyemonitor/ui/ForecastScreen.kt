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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import java.time.LocalDate

@Composable
fun ForecastScreen(viewModel: MainViewModel) {
    val forecast by viewModel.forecast.collectAsState()
    val advisor by viewModel.advisor.collectAsState()
    val liveStatus by viewModel.liveStatus.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F6F8))
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("🌤️ Prognoza Pogody & Nasłonecznienie", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2C3E50))

        // 1. Current Weather / Environment Card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Stacja Lokalna (Lublin)", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF2C3E50))
                        Text("Współrzędne: 51.24°N, 22.56°E", fontSize = 12.sp, color = Color.Gray)
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFE3F2FD)
                    ) {
                        Text(
                            "11.0°C",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = Color(0xFF1565C0)
                        )
                    }
                }

                Divider(color = Color(0xFFF0F0F0))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Temperatura Otoczenia", fontSize = 12.sp, color = Color.Gray)
                        Text("11.0°C (Lublin)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF1565C0))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Indeks UV Max", fontSize = 12.sp, color = Color.Gray)
                        Text("${advisor?.tomorrowUvMax ?: 5.0} UV", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFFF57F17))
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Falownik / Bateria", fontSize = 12.sp, color = Color.Gray)
                        Text("${String.format("%.1f", liveStatus?.inverterTemp ?: 30.0)}°C / ${String.format("%.1f", liveStatus?.batteryTemp ?: 25.0)}°C", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF2E7D32))
                    }
                }
            }
        }

        // 2. Night Charging & Solar Advisor Card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = if (advisor?.shouldCharge == true) Color(0xFFFFEBEE) else Color(0xFFE8F5E9)),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (advisor?.shouldCharge == true) "⚠️" else "☀️", fontSize = 18.sp)
                    Text("Doradca Ładowania Nocnego", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if (advisor?.shouldCharge == true) Color(0xFFC62828) else Color(0xFF2E7D32))
                }
                Text(
                    advisor?.recommendation ?: "Analiza prognozy pogody w toku...",
                    fontSize = 14.sp,
                    color = if (advisor?.shouldCharge == true) Color(0xFFB71C1C) else Color(0xFF1B5E20),
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // 3. Hourly PV Generation Forecast
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val todayStr = LocalDate.now().toString()
                val availableDates = forecast?.hourlyForecast?.map { it.time.take(10) }?.distinct() ?: emptyList()
                var selectedForecastDate by remember(availableDates) { 
                    mutableStateOf(if (availableDates.contains(todayStr)) todayStr else (availableDates.firstOrNull() ?: todayStr)) 
                }

                val dayHours = forecast?.hourlyForecast?.filter { it.time.startsWith(selectedForecastDate) && it.forecastTotalW > 50.0 } ?: emptyList()
                val dayPeakW = dayHours.maxOfOrNull { it.forecastTotalW } ?: 0.0

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("⚡ Szacowana Produkcja PV", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF2C3E50))
                    Text("Szczyt: ${dayPeakW.toInt()} W", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFFF57F17))
                }

                // Day selector buttons
                if (availableDates.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        availableDates.take(3).forEach { dateStr ->
                            val label = if (dateStr == todayStr) "Dzisiaj" else if (dateStr == LocalDate.now().plusDays(1).toString()) "Jutro" else dateStr.takeLast(5)
                            val isSelected = dateStr == selectedForecastDate
                            Button(
                                onClick = { selectedForecastDate = dateStr },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isSelected) Color(0xFFF57F17) else Color(0xFFF0F0F0),
                                    contentColor = if (isSelected) Color.White else Color(0xFF333333)
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(36.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (dayHours.isNotEmpty()) {
                    val peakHour = dayHours.maxByOrNull { it.forecastTotalW }
                    peakHour?.let {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFFFF3E0)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Najwyższa produkcja o ${it.time.takeLast(5)}", fontSize = 13.sp, color = Color(0xFFE65100), fontWeight = FontWeight.Medium)
                                Text("${it.forecastTotalW.toInt()} W", fontSize = 14.sp, color = Color(0xFFE65100), fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Harmonogram godzinowy:", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF2C3E50))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        dayHours.forEach { item ->
                            val progress = if (dayPeakW > 0) (item.forecastTotalW / dayPeakW).toFloat() else 0f
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(item.time.takeLast(5), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xFF555555), modifier = Modifier.width(45.dp))
                                
                                LinearProgressIndicator(
                                    progress = progress.coerceIn(0f, 1f),
                                    color = Color(0xFFF57F17),
                                    trackColor = Color(0xFFF0F0F0),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(8.dp)
                                        .padding(horizontal = 8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )

                                Text("${item.forecastTotalW.toInt()} W", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF333333), modifier = Modifier.width(60.dp), textAlign = TextAlign.End)
                            }
                        }
                    }
                } else {
                    Text("Brak danych prognozy lub brak nasłonecznienia w wybranym dniu.", fontSize = 12.sp, color = Color.Gray)
                }
            }
        }
    }
}
