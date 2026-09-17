package com.example.deyemonitor.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.SolarPower
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.R
import com.example.deyemonitor.data.AlertItem
import com.example.deyemonitor.data.DailyStats
import com.example.deyemonitor.data.LiveStatus
import com.example.deyemonitor.data.SummaryStats
import com.example.deyemonitor.ui.theme.Solar
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private fun fmt(v: Double) = String.format("%.1f", v)

private fun fmtKw(v: Double) = String.format("%.2f", v / 1000.0)

private fun AlertItem.tint(): Color = when (type) {
    "error", "danger", "critical" -> Solar.Red
    "warning" -> Solar.Orange
    else -> Solar.Amber
}

private fun AlertItem.icon(): androidx.compose.ui.graphics.vector.ImageVector = when (type) {
    "error", "danger", "critical" -> Icons.Filled.Error
    "warning" -> Icons.Filled.Warning
    else -> Icons.Filled.Info
}

@Composable
fun DashboardScreen(viewModel: MainViewModel) {
    val live by viewModel.liveStatus.collectAsState()
    val daily by viewModel.dailyStats.collectAsState()
    val alerts by viewModel.alerts.collectAsState()
    val advisor by viewModel.advisor.collectAsState()

    FwScreen {
        FwTitle("DeyeMonitor", "Janowska 52c")

        HeroCard(live)
        AlertsBlock(alerts)
        PowerFlowCard(live)
        TariffBanner(live)
        DaySnapshot(daily)

        live?.let { BatterySocCard(it) }
        live?.let { PvBreakdownCard(it) }
        AdvisorCard(advisor?.recommendation, advisor?.shouldCharge)
    }
}

@Composable
private fun DaySnapshot(day: DailyStats?) {
    if (day == null) return
    FwCard(title = "Dziś") {
        val imported = day.gridImportT1Kwh + day.gridImportT2Kwh
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                FwStatRow(
                    "Produkcja PV",
                    "${fmt(day.pvKwh)} kWh",
                    valueColor = Solar.Teal,
                    icon = {
                        Icon(Icons.Filled.SolarPower, null, tint = Solar.Teal, modifier = Modifier.size(14.dp))
                    }
                )
                FwStatRow(
                    "Zużycie",
                    "${fmt(day.houseConsumptionKwh)} kWh",
                    icon = {
                        Icon(Icons.Filled.Home, null, tint = Solar.InkSoft, modifier = Modifier.size(14.dp))
                    }
                )
            }
            Column(Modifier.weight(1f)) {
                FwStatRow(
                    "Pobór z sieci",
                    "${fmt(imported)} kWh",
                    valueColor = Solar.Red,
                    icon = {
                        Icon(Icons.Filled.CellTower, null, tint = Solar.Red, modifier = Modifier.size(14.dp))
                    }
                )
                FwStatRow(
                    "Eksport",
                    "${fmt(day.gridExportKwh)} kWh",
                    valueColor = Solar.Green,
                    icon = {
                        Icon(Icons.Filled.NorthEast, null, tint = Solar.Green, modifier = Modifier.size(14.dp))
                    }
                )
            }
        }
    }
}

@Composable
private fun HeroCard(live: LiveStatus?) {
    if (live == null) {
        LoadingCard(height = 168.dp)
        return
    }
    val infiniteShimmer = rememberInfiniteTransition(label = "shimmer")
    val shimmerPhase by infiniteShimmer.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(3500, easing = LinearEasing)),
        label = "shimmerPhase"
    )
    Box {
        FwCard(containerBrush = Solar.HeroGradient, contentColor = Color.White) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                FwGauge(
                    value = (live.soc / 100.0).toFloat(),
                    size = 96.dp,
                    strokeWidth = 10.dp,
                    colors = listOf(Solar.Amber, Solar.Orange),
                    trackColor = Color.White.copy(alpha = 0.18f)
                )
                SunArt(Modifier.size(34.dp))
            }
            Spacer(Modifier.size(16.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnimatedNumber(
                        value = live.totalPvPower,
                        format = { fmtKw(it) + " kW" },
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White
                    )
                    StaleBadge(live.timestamp)
                }
                AnimatedNumber(
                    value = live.soc,
                    format = { "${it.roundToInt()}% • strefa ${live.tariffZone}" },
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Gdzie płynie energia", fontSize = 10.sp, color = Color.White.copy(alpha = 0.6f), fontWeight = FontWeight.SemiBold)
        }
        FwStackedBar(
            segments = listOf(
                live.housePower.toFloat() to Solar.Orange,
                (-live.batteryPower).coerceAtLeast(0.0).toFloat() to Solar.Teal,
                (-live.gridPower).coerceAtLeast(0.0).toFloat() to Solar.Sky
            ),
            height = 7.dp,
            trackColor = Color.White.copy(alpha = 0.14f)
        )
        FwDivider()
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Bolt, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(12.dp))
                    Text("Sieć", fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f))
                }
                Spacer(Modifier.height(2.dp))
                AnimatedNumber(
                    value = Math.abs(live.gridPower),
                    format = { fmtKw(it) + " kW" },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    when {
                        live.gridPower > 50.0 -> "Pobór"
                        live.gridPower < -50.0 -> "Eksport"
                        else -> "—"
                    },
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Home, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(12.dp))
                    Text("Dom", fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f))
                }
                Spacer(Modifier.height(2.dp))
                AnimatedNumber(
                    value = live.housePower,
                    format = { fmtKw(it) + " kW" },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.BatteryChargingFull, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(12.dp))
                    Text("Bateria", fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f))
                }
                Spacer(Modifier.height(2.dp))
                AnimatedNumber(
                    value = Math.abs(live.batteryPower),
                    format = { fmtKw(it) + " kW" },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    when {
                        live.batteryPower > 50.0 -> "Rozładowanie"
                        live.batteryPower < -50.0 -> "Ładowanie"
                        else -> "—"
                    },
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
        }
        }

        Canvas(
            Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(20.dp))
        ) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.07f),
                        Color.Transparent
                    ),
                    start = Offset(shimmerPhase * size.width - size.width * 0.3f, 0f),
                    end = Offset(shimmerPhase * size.width + size.width * 0.3f, size.height)
                )
            )
        }
    }
}

@Composable
private fun SunArt(modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "sun")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing)),
        label = "phase"
    )
    Canvas(modifier) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val r = this.size.minDimension / 2f * 0.55f
        drawCircle(Color.White, radius = r, center = c)
        val rayLen = r * 0.8f
        val rayW = this.size.minDimension * 0.06f
        for (k in 0 until 8) {
            val a = Math.toRadians((phase + k * 45).toDouble())
            val ix = (c.x + r * cos(a)).toFloat()
            val iy = (c.y + r * sin(a)).toFloat()
            val ox = (c.x + (r + rayLen) * cos(a)).toFloat()
            val oy = (c.y + (r + rayLen) * sin(a)).toFloat()
            drawLine(
                Color.White.copy(alpha = 0.9f),
                Offset(ix, iy),
                Offset(ox, oy),
                strokeWidth = rayW,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun AlertsBlock(alerts: List<AlertItem>) {
    if (alerts.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        alerts.take(3).forEach { alert ->
            val tint = alert.tint()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(tint.copy(alpha = 0.10f))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Icon(alert.icon(), null, tint = tint, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(alert.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = tint)
                    Text(alert.message, fontSize = 11.sp, color = Solar.InkSoft, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PowerFlowCard(live: LiveStatus?) {
    FwCard(
        title = "Przepływ mocy",
        headline = {
            LottieIcon(R.raw.sun, Icons.Filled.SolarPower, Solar.Amber, 24.dp)
        }
    ) {
        PowerFlow(
            pv = live?.totalPvPower ?: 0.0,
            batt = live?.batteryPower ?: 0.0,
            load = live?.housePower ?: 0.0,
            grid = live?.gridPower ?: 0.0
        )
    }
}

@Composable
private fun PowerFlow(pv: Double, batt: Double, load: Double, grid: Double) {
    val infinite = rememberInfiniteTransition(label = "flow")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing)),
        label = "chevron"
    )

    Box(Modifier.fillMaxWidth().height(300.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val tile = 42.dp.toPx()
            val colW = 62.dp.toPx()
            val colPad = 12.dp.toPx()
            val nodeH = 72.dp.toPx()
            val hubR = 34.dp.toPx()
            val vPad = 10.dp.toPx()
            val cx = w / 2f
            val cy = h / 2f
            val nodeYOff = nodeH / 2f - tile / 2f

            val sideW = 60.dp.toPx()
            val sideGap = 5.dp.toPx()
            val sideOff = (tile + sideGap + sideW) / 2f - tile / 2f

            val yPv = vPad + tile
            val yLoad = h - vPad - tile
            val pvX = cx - sideOff
            val loadX = cx + sideOff
            val xBat = colPad + colW / 2f
            val xGrid = w - colPad - colW / 2f

            val hub = Offset(cx, cy)
            val pvEnd = Offset(pvX, yPv)
            val battEnd = Offset(xBat, cy - nodeYOff)
            val gridEnd = Offset(xGrid, cy - nodeYOff)
            val loadEnd = Offset(loadX, yLoad)

            drawCircle(
                Solar.Navy.copy(alpha = 0.22f),
                radius = hubR + 2.dp.toPx(),
                center = hub,
                style = Stroke(2.dp.toPx())
            )

            val totalPower = abs(pv) + abs(batt) + abs(grid) + abs(load)
            if (totalPower > 100.0) {
                val rippleStrength = (totalPower / 5000.0).toFloat().coerceIn(0.15f, 1f)
                for (i in 1..3) {
                    val rp = (phase + i * 0.33f) % 1f
                    drawCircle(
                        Solar.Amber.copy(alpha = 0.18f * (1f - rp) * rippleStrength),
                        radius = hubR + rp * 46.dp.toPx(),
                        center = hub,
                        style = Stroke(1.8.dp.toPx())
                    )
                }
            }

            fun ringPoint(node: Offset, r: Float): Offset {
                val d = Math.hypot(
                    (node.x - hub.x).toDouble(),
                    (node.y - hub.y).toDouble()
                ).toFloat()
                if (d <= 0f) return hub
                return Offset(
                    hub.x + (node.x - hub.x) / d * r,
                    hub.y + (node.y - hub.y) / d * r
                )
            }

            fun arrowAt(center: Offset, ux: Float, uy: Float, tint: Color) {
                val ang = Math.atan2(uy.toDouble(), ux.toDouble())
                val tipLen = 12.dp.toPx()
                val half = tipLen * 0.58f
                val tip = Offset(
                    center.x + tipLen / 2f * Math.cos(ang).toFloat(),
                    center.y + tipLen / 2f * Math.sin(ang).toFloat()
                )
                val base = Offset(
                    center.x - tipLen / 2f * Math.cos(ang).toFloat(),
                    center.y - tipLen / 2f * Math.sin(ang).toFloat()
                )
                val wx = half * Math.cos((ang - Math.PI / 2).toDouble()).toFloat()
                val wy = half * Math.sin((ang - Math.PI / 2).toDouble()).toFloat()
                val head = Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(base.x + wx, base.y + wy)
                    lineTo(base.x - wx, base.y - wy)
                    close()
                }
                drawPath(head, Color.White, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                drawPath(head, tint)
            }

            fun particle(q: Offset, ux: Float, uy: Float, tint: Color, strength: Float) {
                val core = 3.4.dp.toPx()
                drawCircle(tint.copy(alpha = 0.14f * strength + 0.05f), radius = core * 2.1f, center = q)
                drawCircle(tint, radius = core, center = q)
                val tail = Offset(q.x - ux * 12.dp.toPx(), q.y - uy * 12.dp.toPx())
                drawLine(
                    tint.copy(alpha = 0.4f * strength),
                    tail, q,
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            fun drawFlow(node: Offset, hubPoint: Offset, tint: Color, active: Boolean, strength: Float, inbound: Boolean) {
                val dx = hubPoint.x - node.x
                val dy = hubPoint.y - node.y
                val len = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (len <= 0.0f) return
                val nx = dx / len
                val ny = dy / len
                val flowX = if (inbound) nx else -nx
                val flowY = if (inbound) ny else -ny
                val from = if (inbound) node else hubPoint

                if (!active) {
                    drawLine(
                        tint.copy(alpha = 0.15f),
                        node, hubPoint,
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    return
                }

                drawLine(
                    tint.copy(alpha = 0.14f + 0.12f * strength),
                    node, hubPoint,
                    strokeWidth = 9.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    tint.copy(alpha = 0.55f + 0.45f * strength),
                    node, hubPoint,
                    strokeWidth = 4.dp.toPx(),
                    cap = StrokeCap.Round
                )

                val base = when {
                    len > 130.dp.toPx() -> 4
                    len > 55.dp.toPx() -> 3
                    else -> 2
                }
                val num = (base * strength).roundToInt().coerceAtLeast(1)
                val spacing = len / num
                for (k in 0 until num) {
                    var dist = phase * spacing + k * spacing
                    dist %= len
                    val q = Offset(from.x + flowX * dist, from.y + flowY * dist)
                    particle(q, flowX, flowY, tint, strength)
                }

                val ac = Offset(node.x + nx * (len * 0.38f), node.y + ny * (len * 0.38f))
                arrowAt(ac, flowX, flowY, tint)
            }

            fun intensity(w: Double) = (abs(w) / 2500.0).toFloat().coerceIn(0f, 1f)

            val pvS = intensity(pv)
            val batS = intensity(batt)
            val gridS = intensity(grid)
            val loadS = intensity(load)

            drawFlow(pvEnd, ringPoint(pvEnd, hubR), Solar.Amber, pv > 50.0, pvS, inbound = true)
            when {
                batt > 50.0 -> drawFlow(battEnd, ringPoint(battEnd, hubR), Solar.Teal, true, batS, inbound = true)
                batt < -50.0 -> drawFlow(battEnd, ringPoint(battEnd, hubR), Solar.Teal, true, batS, inbound = false)
                else -> drawFlow(battEnd, ringPoint(battEnd, hubR), Solar.Teal, false, batS, inbound = true)
            }
            when {
                grid > 50.0 -> drawFlow(gridEnd, ringPoint(gridEnd, hubR), Solar.Sky, true, gridS, inbound = true)
                grid < -50.0 -> drawFlow(gridEnd, ringPoint(gridEnd, hubR), Solar.Sky, true, gridS, inbound = false)
                else -> drawFlow(gridEnd, ringPoint(gridEnd, hubR), Solar.Sky, false, gridS, inbound = true)
            }
            drawFlow(loadEnd, ringPoint(loadEnd, hubR), Solar.Orange, load > 50.0, loadS, inbound = false)
        }

        FlowNodeSide(
            Icons.Filled.SolarPower, Solar.Amber, fmtKw(pv) + " kW", "Produkcja",
            labelLeft = false,
            Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
        )
        FlowNode(
            Icons.Filled.BatteryChargingFull, Solar.Teal, fmtKw(Math.abs(batt)) + " kW",
            when {
                batt > 50.0 -> "Rozładunek"
                batt < -50.0 -> "Ładowanie"
                else -> ""
            },
            Modifier.align(Alignment.CenterStart).padding(start = 12.dp)
        )
        FlowNode(
            Icons.Filled.CellTower, Solar.Sky, fmtKw(Math.abs(grid)) + " kW",
            when {
                grid > 50.0 -> "Import"
                grid < -50.0 -> "Eksport"
                else -> ""
            },
            Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)
        )
        FlowNodeSide(
            Icons.Filled.Home, Solar.Orange, fmtKw(load) + " kW", "Zużycie",
            labelLeft = true,
            Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)
        )

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Solar.Navy),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Bolt, null, tint = Solar.Amber, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
private fun FlowNode(
    icon: ImageVector,
    tint: Color,
    value: String,
    caption: String,
    modifier: Modifier = Modifier
) {
    Column(modifier.width(62.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(7.dp))
                .background(tint.copy(alpha = 0.14f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = tint, maxLines = 1)
                caption.takeIf { it.isNotEmpty() }?.let {
                    Spacer(Modifier.height(1.dp))
                    Text(it, fontSize = 8.sp, fontWeight = FontWeight.Medium, color = Solar.InkSoft, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun FlowNodeSide(
    icon: ImageVector,
    tint: Color,
    value: String,
    caption: String,
    labelLeft: Boolean,
    modifier: Modifier = Modifier
) {
    val tileBox: @Composable RowScope.() -> Unit = {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
    val pill: @Composable RowScope.() -> Unit = {
        Box(
            modifier = Modifier
                .width(60.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = tint, maxLines = 1)
                caption.takeIf { it.isNotEmpty() }?.let {
                    Text(it, fontSize = 8.sp, fontWeight = FontWeight.Medium, color = Solar.InkSoft, maxLines = 1)
                }
            }
        }
    }
    Row(
        modifier.width(107.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (labelLeft) {
            pill()
            tileBox()
        } else {
            tileBox()
            pill()
        }
    }
}

@Composable
private fun TariffBanner(live: LiveStatus?) {
    val kind = live?.tariffZone ?: "T1"
    val isT1 = kind.uppercase().startsWith("T1")
    val tint = if (isT1) Solar.Sky else Solar.Purple
    FwCard(
        containerColor = tint.copy(alpha = 0.06f),
        title = "Strefa taryfowa",
        titleColor = tint,
        headline = {
            FwPill(kind.uppercase(), tint, tint.copy(alpha = 0.14f))
        }
    ) {
        Text(
            if (isT1) "Droższa energia — rozważ zasilanie z baterii."
            else "Tańsza energia — opłaca się doładować baterię.",
            fontSize = 13.sp,
            color = Solar.Ink
        )
    }
}

@Composable
private fun AdvisorCard(recommendation: String?, shouldCharge: Boolean?) {
    val tint = if (shouldCharge == true) Solar.Orange else Solar.Amber
    FwCard(title = "Doradca") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconTile(Icons.Filled.Lightbulb, tint)
            Column(Modifier.weight(1f)) {
                Text(
                    if (shouldCharge == true) "Doładuj nocą" else "Podpowiedź dnia",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tint
                )
                Text(recommendation ?: "Analiza w toku…", fontSize = 13.sp, color = Solar.InkSoft)
            }
        }
    }
}

@Composable
private fun BatterySocCard(live: LiveStatus) {
    val soc = live.soc
    FwCard(
        title = "Bateria",
        headline = {
            LottieIcon(R.raw.battery, Icons.Filled.BatteryChargingFull, Solar.Teal, 28.dp)
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            FwGauge(
                value = (soc / 100.0).toFloat(),
                colors = listOf(Solar.Sky, Solar.Purple),
                size = 120.dp,
                center = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${soc.toInt()}%", fontSize = 24.sp, fontWeight = FontWeight.Black, color = Solar.Ink)
                        Text("SOC", fontSize = 10.sp, color = Solar.InkSoft)
                    }
                }
            )
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        live.batteryPower > 50.0 -> "Rozładowanie"
                        live.batteryPower < -50.0 -> "Ładowanie…"
                        else -> "Bezczynna"
                    },
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink
                )
                Spacer(Modifier.height(6.dp))
                FwStatRow(
                    "Moc", fmtKw(Math.abs(live.batteryPower)) + " kW",
                    icon = { Icon(Icons.Filled.BatteryChargingFull, null, tint = Solar.Teal, modifier = Modifier.size(14.dp)) }
                )
                FwStatRow(
                    "Temp. baterii", fmt(live.batteryTemp) + "°C",
                    icon = { Icon(Icons.Filled.Thermostat, null, tint = Solar.Orange, modifier = Modifier.size(14.dp)) }
                )
                FwStatRow(
                    "Temp. falownika", fmt(live.inverterTemp) + "°C",
                    icon = { Icon(Icons.Filled.Bolt, null, tint = Solar.Amber, modifier = Modifier.size(14.dp)) }
                )
            }
        }
    }
}

@Composable
private fun PvBreakdownCard(live: LiveStatus) {
    val total = live.totalPvPower
    FwCard(title = "Produkcja paneli (południe / zachód)") {
        if (total <= 0.0) {
            Text("Brak produkcji w tej chwili.", fontSize = 12.sp, color = Solar.InkSoft)
            return@FwCard
        }
        val items = listOf(
            "Południe (PV1)" to live.pv1Power,
            "Zachód (PV2)" to live.pv2Power
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items.forEach { (label, p) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    FwGauge(
                        value = (p / total).toFloat(),
                        size = 60.dp,
                        strokeWidth = 7.dp,
                        colors = listOf(Solar.Amber, Solar.Orange),
                        trackColor = Solar.Track,
                        segments = 12
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(label, fontSize = 10.sp, color = Solar.InkSoft)
                    Text(fmtKw(p) + " kW", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Solar.Amber)
                }
            }
        }
    }
}

@Composable
private fun StaleBadge(timestamp: String?) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    val ageSec = timestamp?.let { t ->
        try {
            val ts = LocalDateTime.parse(t.take(19)).atZone(ZoneOffset.UTC).toInstant()
            Duration.between(ts, Instant.ofEpochMilli(now)).seconds
        } catch (_: Exception) {
            null
        }
    }
    when {
        ageSec == null -> FwPill("Brak danych", Solar.Red, Solar.Red.copy(alpha = 0.12f))
        ageSec <= 90 -> LivePill()
        ageSec < 600 -> FwPill("${ageSec / 60} min temu", Solar.Orange, Solar.Orange.copy(alpha = 0.12f))
        else -> FwPill("${(ageSec / 3600).coerceAtLeast(1)} h temu", Solar.Red, Solar.Red.copy(alpha = 0.12f))
    }
}