package com.example.deyemonitor.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.SolarPower
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deyemonitor.BuildConfig
import com.example.deyemonitor.data.AdvisorResponse
import com.example.deyemonitor.data.DailyStats
import com.example.deyemonitor.data.EnergySalesResponse
import com.example.deyemonitor.data.ForecastResponse
import com.example.deyemonitor.data.LiveStatus
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private fun f1(v: Double) = String.format("%.1f", v).replace('.', ',')
private fun f2(v: Double) = String.format("%.2f", v).replace('.', ',')
private fun kw(w: Double) = f1(w / 1000.0)

@Composable
fun TerazScreen(viewModel: MainViewModel, onAlerts: () -> Unit = {}, onMarket: () -> Unit = {}) {
    val live by viewModel.liveStatus.collectAsState()
    val daily by viewModel.dailyStats.collectAsState()
    val advisor by viewModel.advisor.collectAsState()
    val chargePlan by viewModel.chargePlan.collectAsState()
    val controlBusy by viewModel.controlBusy.collectAsState()
    val controlError by viewModel.controlError.collectAsState()
    val forecast by viewModel.forecast.collectAsState()
    val sales by viewModel.energySales.collectAsState()
    val alerts by viewModel.alerts.collectAsState()
    val connected by viewModel.connected.collectAsState()
    val productionCurve = todayProductionKw(forecast)

    FwScreen {
        ScreenHeader(
            title = "Dom",
            alertCount = alerts.size,
            onAlerts = onAlerts,
            freshness = freshnessOf(live, connected)
        )

        val negPrice = negativePriceBanner(sales)
        if (negPrice != null) {
            FwBanner(
                icon = Icons.Filled.Warning,
                tint = EnergyColors.Warn,
                title = "Ujemna cena energii (${f2(negPrice)} zł/kWh)",
                message = "Eksport w tej godzinie nic nie daje. Zużyj nadwyżkę lub ładuj baterię."
            )
        }
        alerts.take(2).forEach { a ->
            val tint = when (a.type) {
                "error", "danger", "critical" -> EnergyColors.Crit
                "warning" -> EnergyColors.Warn
                else -> EnergyColors.Serious
            }
            FwBanner(icon = Icons.Filled.Warning, tint = tint, title = a.title, message = a.message)
        }

        AdvisorCard(advisor, forecast, sales, onMarket)
        chargePlan?.let { plan ->
            ChargePlanCard(plan) {
                if (BuildConfig.CONTROL_TOKEN.isNotEmpty()) {
                    BatteryControls(plan, controlBusy, controlError, viewModel::sendControl)
                }
            }
        }
        PowerFlowCard(live)

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KpiTile(
                label = "Produkcja PV",
                dot = EnergyColors.Solar,
                value = live?.let { kw(it.totalPvPower) } ?: "—",
                unit = "kW",
                chart = if (productionCurve.size >= 2) {
                    { Sparkline(productionCurve, color = EnergyColors.Solar, maxValue = 8f) }
                } else null,
                modifier = Modifier.weight(1f)
            )
            KpiTile(
                label = "Bateria",
                dot = EnergyColors.Batt,
                value = live?.soc?.roundToInt()?.toString() ?: "—",
                unit = "%",
                meter = (live?.soc?.toFloat() ?: 0f) / 100f,
                meterColor = EnergyColors.Batt,
                sub = batterySub(live),
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KpiTile(
                label = "Zużycie domu",
                dot = EnergyColors.Home,
                value = live?.let { kw(it.housePower) } ?: "—",
                unit = "kW",
                sub = "Dziś: ${f1(daily?.houseConsumptionKwh ?: 0.0)} kWh",
                modifier = Modifier.weight(1f)
            )
            KpiTile(
                label = "Sieć (netto)",
                dot = EnergyColors.Grid,
                value = live?.let { kw(it.gridPower) } ?: "—",
                unit = "kW",
                sub = gridSub(live, daily),
                modifier = Modifier.weight(1f)
            )
        }

        TodayCard(daily, sales, forecast)
    }
}

private fun batterySub(live: LiveStatus?): String {
    if (live == null) return "—"
    val dir = when {
        live.batteryPower < -50.0 -> "Ładowanie"
        live.batteryPower > 50.0 -> "Rozładowanie"
        else -> "Bezczynna"
    }
    return "$dir ${kw(abs(live.batteryPower))} kW · ${live.batteryTemp?.let(::f1) ?: "—"} °C"
}

private fun gridSub(live: LiveStatus?, daily: DailyStats?): String {
    val dir = when {
        live == null -> "—"
        live.gridPower < -50.0 -> "Eksport"
        live.gridPower > 50.0 -> "Pobór"
        else -> "Netto 0"
    }
    if (daily == null) return dir
    val totalImport = daily.gridImportT1Kwh + daily.gridImportT2Kwh
    return "$dir · Dziś↑ ${f1(daily.gridExportKwh)} · ↓ ${f1(totalImport)} kWh (mag. ${f1(daily.gridBatteryChargeKwh)})"
}

/* ==================== Doradca ==================== */

@Composable
private fun AdvisorCard(advisor: AdvisorResponse?, forecast: ForecastResponse?, sales: EnergySalesResponse?, onMarket: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(EnergyColors.Accent.copy(alpha = 0.13f), Solar.Card, Solar.Card),
                    start = androidx.compose.ui.geometry.Offset(0f, 0f),
                    end = androidx.compose.ui.geometry.Offset(500f, 400f)
                )
            )
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FwPill("Doradca", EnergyColors.Accent, EnergyColors.Accent.copy(alpha = 0.16f)) {
                    Icon(Icons.Filled.Lightbulb, null, tint = EnergyColors.Accent, modifier = Modifier.size(12.dp))
                }
                Text("aktualizacja", fontSize = 11.sp, color = Solar.Faint)
            }
            Text(
                advisor?.recommendation ?: "Analiza w toku…",
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                lineHeight = 26.sp,
                color = Solar.Ink
            )
            Text(
                advisorWhy(advisor),
                fontSize = 13.sp,
                color = Solar.InkSoft,
                lineHeight = 19.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChipDot(EnergyColors.Solar, "Prognoza ${f1(todayForecastKwh(forecast))} kWh")
                ChipDot(EnergyColors.Batt, "SOC ${advisor?.currentSoc?.roundToInt() ?: "—"}%")
                ChipDot(EnergyColors.Good, "+${f1(sales?.today?.pln ?: 0.0)} zł dziś")
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onMarket)
                    .padding(vertical = 4.dp)
            ) {
                Text("Zobacz ceny", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = EnergyColors.Accent)
                Icon(Icons.Filled.ChevronRight, null, tint = EnergyColors.Accent, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun ChipDot(color: Color, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .padding(horizontal = 9.dp, vertical = 5.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(text, fontSize = 12.sp, color = Solar.InkSoft)
    }
}

private fun advisorWhy(advisor: AdvisorResponse?): String = when {
    advisor == null -> "Czekam na dane z serwera."
    advisor.shouldCharge -> "Naładuj w taniej strefie T2, a w drogiej T1 zasilaj dom z baterii."
    else -> "Ładowanie z sieci nie jest teraz potrzebne. Zużywaj własną energię z PV i baterii."
}

private fun todayProductionKw(fc: ForecastResponse?): List<Float> {
    val today = LocalDate.now().toString()
    return fc?.hourlyForecast
        ?.filter { it.time.startsWith(today) && it.actualW != null }
        ?.mapNotNull { it.actualW }
        ?.map { (it / 1000.0).toFloat() }
        ?.dropWhile { it <= 0f }
        .orEmpty()
}

private fun todayForecastKwh(fc: ForecastResponse?): Double {
    val today = LocalDate.now().toString()
    return fc?.hourlyForecast
        ?.filter { it.time.startsWith(today) }
        ?.sumOf { it.forecastTotalW }?.div(1000.0) ?: 0.0
}

/* ==================== przepływ mocy ==================== */

@Composable
private fun PowerFlowCard(live: LiveStatus?) {
    FwCard(modifier = Modifier.padding(0.dp)) {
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

    val boxBounds = remember { mutableStateOf(Rect.Zero) }
    val pvC = remember { mutableStateOf(Offset.Zero) }
    val battC = remember { mutableStateOf(Offset.Zero) }
    val gridC = remember { mutableStateOf(Offset.Zero) }
    val loadC = remember { mutableStateOf(Offset.Zero) }

    fun relPos(c: LayoutCoordinates): Offset {
        val box = boxBounds.value
        val b = c.boundsInRoot()
        return Offset(b.center.x - box.left, b.center.y - box.top)
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(280.dp)
            .onGloballyPositioned { boxBounds.value = it.boundsInRoot() }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val tile = 42.dp.toPx()
            val colW = 60.dp.toPx()
            val colPad = 10.dp.toPx()
            val nodeH = 70.dp.toPx()
            val hubR = 32.dp.toPx()
            val vPad = 8.dp.toPx()
            val cx = w / 2f
            val cy = h / 2f
            val nodeYOff = nodeH / 2f - tile / 2f
            val sideW = 58.dp.toPx()
            val sideGap = 5.dp.toPx()
            val sideOff = (tile + sideGap + sideW) / 2f - tile / 2f

            val estPv = Offset(cx - sideOff, vPad + tile)
            val estLoad = Offset(cx + sideOff, h - vPad - tile)
            val estBatt = Offset(colPad + colW / 2f, cy - nodeYOff)
            val estGrid = Offset(w - colPad - colW / 2f, cy - nodeYOff)

            fun real(m: Offset, est: Offset) = if (m != Offset.Zero) m else est
            val pvEnd = real(pvC.value, estPv)
            val battEnd = real(battC.value, estBatt)
            val gridEnd = real(gridC.value, estGrid)
            val loadEnd = real(loadC.value, estLoad)

            val hub = Offset(cx, cy)

            drawCircle(Solar.Card3, radius = hubR + 2.dp.toPx(), center = hub, style = Stroke(2.dp.toPx()))

            fun ringPoint(node: Offset, r: Float): Offset {
                val d = kotlin.math.hypot((node.x - hub.x).toDouble(), (node.y - hub.y).toDouble()).toFloat()
                if (d <= 0f) return hub
                return Offset(hub.x + (node.x - hub.x) / d * r, hub.y + (node.y - hub.y) / d * r)
            }

            fun particle(q: Offset, ux: Float, uy: Float, tint: Color, strength: Float) {
                val core = 3.2.dp.toPx()
                drawCircle(tint.copy(alpha = 0.14f * strength + 0.05f), radius = core * 2.1f, center = q)
                drawCircle(tint, radius = core, center = q)
                val tail = Offset(q.x - ux * 10.dp.toPx(), q.y - uy * 10.dp.toPx())
                drawLine(tint.copy(alpha = 0.4f * strength), tail, q, strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
            }

            fun drawFlow(node: Offset, hubPoint: Offset, tint: Color, active: Boolean, strength: Float, inbound: Boolean) {
                val dx = hubPoint.x - node.x
                val dy = hubPoint.y - node.y
                val len = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (len <= 0.0f) return
                val nx = dx / len
                val ny = dy / len
                val flowX = if (inbound) nx else -nx
                val flowY = if (inbound) ny else -ny
                val from = if (inbound) node else hubPoint

                if (!active) {
                    drawLine(tint.copy(alpha = 0.16f), node, hubPoint, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                    return
                }
                drawLine(tint.copy(alpha = 0.12f + 0.14f * strength), node, hubPoint, strokeWidth = 8.dp.toPx(), cap = StrokeCap.Round)
                drawLine(tint.copy(alpha = 0.5f + 0.4f * strength), node, hubPoint, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)

                val base = when { len > 130.dp.toPx() -> 4; len > 55.dp.toPx() -> 3; else -> 2 }
                val num = (base * strength).roundToInt().coerceAtLeast(1)
                val spacing = len / num
                for (k in 0 until num) {
                    var dist = phase * spacing + k * spacing
                    dist %= len
                    val q = Offset(from.x + flowX * dist, from.y + flowY * dist)
                    particle(q, flowX, flowY, tint, strength)
                }
            }

            fun intensity(w: Double) = (abs(w) / 2500.0).toFloat().coerceIn(0f, 1f)
            val pvS = intensity(pv)
            val batS = intensity(batt)
            val gridS = intensity(grid)
            val loadS = intensity(load)

            drawFlow(pvEnd, ringPoint(pvEnd, hubR), EnergyColors.Solar, pv > 50.0, pvS, inbound = true)
            when {
                batt > 50.0 -> drawFlow(battEnd, ringPoint(battEnd, hubR), EnergyColors.Batt, true, batS, inbound = true)
                batt < -50.0 -> drawFlow(battEnd, ringPoint(battEnd, hubR), EnergyColors.Batt, true, batS, inbound = false)
                else -> drawFlow(battEnd, ringPoint(battEnd, hubR), EnergyColors.Batt, false, batS, inbound = true)
            }
            when {
                grid > 50.0 -> drawFlow(gridEnd, ringPoint(gridEnd, hubR), EnergyColors.Grid, true, gridS, inbound = true)
                grid < -50.0 -> drawFlow(gridEnd, ringPoint(gridEnd, hubR), EnergyColors.Grid, true, gridS, inbound = false)
                else -> drawFlow(gridEnd, ringPoint(gridEnd, hubR), EnergyColors.Grid, false, gridS, inbound = true)
            }
            drawFlow(loadEnd, ringPoint(loadEnd, hubR), EnergyColors.Home, load > 50.0, loadS, inbound = false)

            drawCircle(Solar.Card3, radius = hubR - 4.dp.toPx(), center = hub)
        }

        Box(
            Modifier.matchParentSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Live "efficiency" from the derived load register was tautological
                // (~100%); keep the hub branded instead of showing a fake metric.
                Text("Deye", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
                Text("Hybrid", fontSize = 9.sp, color = Solar.Faint)
            }
        }

        FlowNodeSide(Icons.Filled.SolarPower, EnergyColors.Solar, kw(pv) + " kW", "Produkcja", labelLeft = false,
            Modifier.align(Alignment.TopCenter).padding(top = 6.dp), onTile = { pvC.value = relPos(it) })
        FlowNode(Icons.Filled.BatteryChargingFull, EnergyColors.Batt, kw(abs(batt)) + " kW", battCaption(batt),
            Modifier.align(Alignment.CenterStart).padding(start = 12.dp), onTile = { battC.value = relPos(it) })
        FlowNode(Icons.Filled.CellTower, EnergyColors.Grid, kw(abs(grid)) + " kW", gridCaption(grid),
            Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), onTile = { gridC.value = relPos(it) })
        FlowNodeSide(Icons.Filled.Home, EnergyColors.Home, kw(load) + " kW", "Dom", labelLeft = true,
            Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp), onTile = { loadC.value = relPos(it) })
    }
}

private fun battCaption(w: Double) = when {
    w > 50.0 -> "Rozładunek"
    w < -50.0 -> "Ładowanie"
    else -> ""
}
private fun gridCaption(w: Double) = when {
    w > 50.0 -> "Pobór"
    w < -50.0 -> "Eksport"
    else -> ""
}

@Composable
private fun FlowNode(
    icon: ImageVector,
    tint: Color,
    value: String,
    caption: String,
    modifier: Modifier = Modifier,
    onTile: ((LayoutCoordinates) -> Unit)? = null
) {
    Column(modifier.width(62.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .then(if (onTile != null) Modifier.onGloballyPositioned(onTile) else Modifier)
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Solar.Card2)
                .border(1.dp, tint.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(3.dp))
        Text(value, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
        caption.takeIf { it.isNotEmpty() }?.let {
            Text(it, fontSize = 9.sp, color = Solar.Faint)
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
    modifier: Modifier = Modifier,
    onTile: ((LayoutCoordinates) -> Unit)? = null
) {
    val tile: @Composable RowScope.() -> Unit = {
        Box(
            modifier = Modifier
                .then(if (onTile != null) Modifier.onGloballyPositioned(onTile) else Modifier)
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Solar.Card2)
                .border(1.dp, tint.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
    val labels: @Composable RowScope.() -> Unit = {
        Column(horizontalAlignment = if (labelLeft) Alignment.End else Alignment.Start) {
            Text(value, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
            Text(caption, fontSize = 9.sp, color = Solar.Faint)
        }
    }
    Row(modifier.width(118.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (labelLeft) {
            labels()
            tile()
        } else {
            tile()
            labels()
        }
    }
}

/* ==================== karta Dziś ==================== */

@Composable
private fun TodayCard(daily: DailyStats?, sales: EnergySalesResponse?, forecast: ForecastResponse?) {
    val battery = daily?.batteryAcKwh ?: 0.0
    val gridImport = daily?.houseGridImportKwh ?: 0.0
    val batteryFromGrid = daily?.batteryFromGridKwh ?: 0.0
    val house = daily?.houseConsumptionKwh ?: 0.0
    val sun = max(0.0, house - battery - gridImport)
    val selfSuff = if (house > 0) ((house - gridImport - batteryFromGrid) / house * 100.0).coerceIn(0.0, 100.0).roundToInt() else 0
    val forecastToday = f1(todayForecastKwh(forecast))

    FwCard(title = "Dziś", aside = { Text("od 00:00", fontSize = 12.sp, color = Solar.Faint) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            FwDonut(
                segs = listOf(
                    sun.toFloat() to EnergyColors.Solar,
                    battery.toFloat() to EnergyColors.Batt,
                    gridImport.toFloat() to EnergyColors.Grid
                ),
                center = "$selfSuff%",
                sub = "samowystarcz.",
                size = 128.dp
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                LegendRow(EnergyColors.Solar, "Słońce", f1(sun) + " kWh")
                LegendRow(EnergyColors.Batt, "Bateria", f1(battery) + " kWh")
                LegendRow(EnergyColors.Grid, "Sieć", f1(gridImport) + " kWh")
            }
        }
        FwDivider()
        FwStatRow("Z sieci do magazynu", "${f1(daily?.gridBatteryChargeKwh ?: 0.0)} kWh", valueColor = EnergyColors.T2)
        FwStatRow("Z magazynu do domu", "${f1(batteryFromGrid)} kWh", valueColor = EnergyColors.West)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniStat("Produkcja (z prognozy $forecastToday kWh)", "${f1(daily?.pvKwh ?: 0.0)} kWh", Modifier.weight(1f))
            MiniStat("Eksport", "${f1(daily?.gridExportKwh ?: 0.0)} kWh", Modifier.weight(1f))
            MiniStat("Do depozytu", "${f2(sales?.today?.pln ?: 0.0)} zł", Modifier.weight(1f))
        }
    }
}

@Composable
private fun LegendRow(color: Color, label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
            Text(label, fontSize = 12.5.sp, color = Solar.InkSoft)
        }
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink)
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink)
        Text(label, fontSize = 11.sp, color = Solar.Faint, modifier = Modifier.padding(top = 2.dp), lineHeight = 14.sp)
    }
}