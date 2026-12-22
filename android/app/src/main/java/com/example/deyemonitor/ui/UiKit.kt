package com.example.deyemonitor.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import java.time.LocalDate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.rememberLottieComposition
import com.example.deyemonitor.ui.theme.EnergyColors
import com.example.deyemonitor.ui.theme.Solar

/* ==================== kontener ekranu ==================== */

@Composable
fun FwScreen(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Solar.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        content()
    }
}

@Composable
fun FwTitle(text: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(text, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(subtitle, fontSize = 13.sp, color = Solar.Faint)
        }
    }
}

/* ==================== karty ==================== */

@Composable
fun FwCard(
    modifier: Modifier = Modifier,
    containerColor: Color = Solar.Card,
    contentColor: Color = Solar.Ink,
    containerBrush: Brush? = null,
    border: BorderStroke? = null,
    title: String? = null,
    titleColor: Color = Solar.Ink,
    aside: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (containerBrush != null)
                    Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(containerBrush)
                else Modifier
            ),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (containerBrush != null) Color.Transparent else containerColor,
            contentColor = contentColor
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = border ?: BorderStroke(1.dp, Solar.Line)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (title != null || aside != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (title != null) {
                        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = titleColor)
                    }
                    aside?.invoke(this)
                }
            }
            content()
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        color = Solar.Faint,
        modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp)
    )
}

@Composable
fun FwDivider(color: Color = Solar.Line) {
    Divider(color = color, thickness = 1.dp)
}

/* ==================== metki / chipy ==================== */

@Composable
fun FwPill(
    text: String,
    color: Color = Solar.InkSoft,
    container: Color = Solar.Card3,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null
) {
    Surface(shape = RoundedCornerShape(50), color = container, modifier = modifier) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            leading?.invoke()
            Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp, color = color)
        }
    }
}

@Composable
fun LivePill(text: String = "Na żywo", tint: Color = EnergyColors.Good) {
    val infinite = rememberInfiniteTransition(label = "live")
    val alpha by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "dot"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = alpha))
        )
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Solar.InkSoft)
    }
}

@Composable
fun FwBanner(
    icon: ImageVector,
    tint: Color,
    title: String,
    message: String,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(tint.copy(alpha = 0.10f))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Column {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink)
            Text(message, fontSize = 12.5.sp, color = Solar.InkSoft, modifier = Modifier.padding(top = 1.dp))
        }
    }
}

/* ==================== nagłówek ekranu + dzwonek ==================== */

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    alertCount: Int = 0,
    onAlerts: () -> Unit = {},
    freshness: Freshness? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (subtitle != null || freshness != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    freshness?.let { LivePill(it.label, it.tint) }
                    if (subtitle != null) {
                        Text(subtitle, fontSize = 12.sp, color = Solar.Faint, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Text(
                title,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.7).sp,
                color = Solar.Ink,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
        Box {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Solar.Card2)
                    .clickable(onClick = onAlerts),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Notifications, "Powiadomienia", tint = Solar.InkSoft, modifier = Modifier.size(20.dp))
            }
            if (alertCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(EnergyColors.Crit)
                        .border(2.dp, Solar.Bg, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text("$alertCount", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/* ==================== kafelki KPI ==================== */

@Composable
fun KpiTile(
    label: String,
    dot: Color?,
    value: String,
    unit: String? = null,
    sub: String? = null,
    meter: Float? = null,
    meterColor: Color = EnergyColors.Batt,
    chart: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(IntrinsicSize.Max)
            .clip(RoundedCornerShape(20.dp))
            .background(Solar.Card)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (dot != null) Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Text(label, fontSize = 12.sp, color = Solar.Faint, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 27.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.0).sp, color = Solar.Ink)
            if (unit != null) {
                Text(
                    unit,
                    fontSize = 13.sp,
                    color = Solar.InkSoft,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 3.dp, bottom = 4.dp)
                )
            }
        }
        if (chart != null) {
            Spacer(Modifier.height(6.dp))
            chart()
        }
        if (meter != null) {
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Solar.Card3)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(meter.coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(meterColor)
                )
            }
        }
        if (sub != null) {
            Spacer(Modifier.height(5.dp))
            Text(sub, fontSize = 11.5.sp, color = Solar.InkSoft, lineHeight = 15.sp)
        }
    }
}

/* ==================== poziomy pasek (hbars) ==================== */

@Composable
fun HBar(
    name: String,
    value: String,
    color: Color,
    fraction: Float,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            fontSize = 12.5.sp,
            color = Solar.InkSoft,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(64.dp)
        )
        Box(
            Modifier
                .weight(1f)
                .height(14.dp)
                .clip(RoundedCornerShape(0.dp, 4.dp, 4.dp, 0.dp))
                .background(Solar.Card3)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(14.dp)
                    .clip(RoundedCornerShape(0.dp, 4.dp, 4.dp, 0.dp))
                    .background(color)
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink)
    }
}

@Composable
fun ThinBar(
    value: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp,
    maxScale: Float = 1f
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(3.dp))
            .background(Solar.Card3)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth((value / maxScale).coerceIn(0f, 1f))
                .height(height)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
    }
}

@Composable
fun FwStackedBar(
    segments: List<Pair<Float, Color>>,
    height: Dp = 12.dp,
    modifier: Modifier = Modifier,
    trackColor: Color = Solar.Card3,
    corner: Dp = 6.dp
) {
    var acc = 0f
    segments.forEach { acc += it.first }
    val sum = acc.coerceAtLeast(0.0001f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(corner))
            .background(trackColor)
    ) {
        segments.forEach { (f, c) ->
            if (f > 0f) {
                Box(
                    modifier = Modifier
                        .weight((f / sum).coerceIn(0f, 1f))
                        .height(height)
                        .background(c)
                )
            }
        }
    }
}

/* ==================== przełącznik segmentowy ==================== */

@Composable
fun FwSegmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Solar.Card2,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(3.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            options.forEachIndexed { i, label ->
                val sel = i == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (sel) Solar.Card3 else Color.Transparent)
                        .clickable { onSelect(i) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (sel) Solar.Ink else Solar.Faint
                    )
                }
            }
        }
    }
}

/* ==================== pierścień / mierniki ==================== */

@Composable
fun FwGauge(
    value: Float,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    strokeWidth: Dp = 10.dp,
    colors: List<Color> = listOf(EnergyColors.Accent),
    trackColor: Color = Solar.Card3,
    center: @Composable (() -> Unit)? = null
) {
    val animated by animateFloatAsState(
        targetValue = value.coerceIn(0f, 1f),
        animationSpec = tween(800),
        label = "gauge"
    )
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cs = this.size
            val sw = strokeWidth.toPx()
            val inset = sw / 2f
            val arcSize = Size(cs.width - inset * 2f, cs.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = trackColor,
                startAngle = 150f,
                sweepAngle = 300f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(sw, cap = StrokeCap.Round)
            )
            drawArc(
                color = colors.firstOrNull() ?: EnergyColors.Accent,
                startAngle = 150f,
                sweepAngle = 300f * animated,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(sw, cap = StrokeCap.Round)
            )
        }
        center?.invoke()
    }
}

@Composable
fun FwDonut(
    segs: List<Pair<Float, Color>>,
    center: String,
    sub: String? = null,
    size: Dp = 128.dp,
    strokeWidth: Dp = 12.dp,
    total: Float? = null,
    modifier: Modifier = Modifier
) {
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size)) {
        Canvas(Modifier.fillMaxSize()) {
            val tot = total ?: segs.sumOf { it.first.toDouble() }.toFloat().coerceAtLeast(0.0001f)
            val r = (size.toPx() - strokeWidth.toPx()) / 2f
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val gap = if (segs.size > 1) 4f else 0f
            drawCircle(color = Solar.Card3, radius = r, center = Offset(cx, cy), style = Stroke(strokeWidth.toPx()))
            val L = 2 * Math.PI.toFloat() * r
            var off = 0f
            segs.forEach { (v, c) ->
                val len = (v / tot) * L
                drawArc(
                    color = c,
                    startAngle = -90f + (off / L) * 360f,
                    sweepAngle = maxOf(0f, (len - gap) / L * 360f),
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2, r * 2),
                    style = Stroke(strokeWidth.toPx(), cap = if (segs.size > 1) StrokeCap.Butt else StrokeCap.Round)
                )
                off += len
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(center, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
            if (sub != null) {
                Text(sub, fontSize = 10.5.sp, color = Solar.Faint, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/**
 * Pasek miernika ze znacznikami progów (np. napięcie 248 V / 253 V).
 */
@Composable
fun MeterRow(
    name: String,
    value: Double,
    unit: String,
    color: Color,
    lo: Float,
    hi: Float,
    marks: List<Pair<Float, Color>>,
    digits: Int = 1,
    extra: String? = null,
    modifier: Modifier = Modifier
) {
    val frac = ((value.toFloat() - lo) / (hi - lo)).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Solar.Ink,
                modifier = Modifier.width(36.dp)
            )
            Spacer(Modifier.weight(1f))
            Text(
                String.format("%.${digits}f %s", value, unit),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Solar.Ink
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Solar.Card3)
        ) {
            Canvas(Modifier.matchParentSize()) {
                drawRect(color, size = Size(size.width * frac, size.height))
                marks.forEach { (mv, mc) ->
                    val mf = ((mv - lo) / (hi - lo)).coerceIn(0f, 1f)
                    val x = size.width * mf
                    drawRect(
                        mc,
                        topLeft = Offset(x - 1.dp.toPx(), 0f),
                        size = Size(2.dp.toPx(), size.height)
                    )
                }
            }
        }
        if (extra != null) Text(extra, fontSize = 11.sp, color = Solar.Faint)
    }
}

/* ==================== plan dnia ==================== */

@Composable
fun PlanItem(
    time: String,
    color: Color,
    title: String,
    text: String,
    chip: String? = null,
    done: Boolean = false,
    now: Boolean = false,
    modifier: Modifier = Modifier
) {
    val opacity = if (done) 0.45f else 1f
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = opacity }
            .then(
                if (now)
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.035f))
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                else Modifier.padding(vertical = 6.dp)
            )
    ) {
        Text(
            time,
            fontSize = 12.sp,
            color = Solar.Faint,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(52.dp),
            lineHeight = 15.sp
        )
        Box(modifier = Modifier.width(14.dp), contentAlignment = Alignment.TopCenter) {
            Box(
                Modifier
                    .padding(top = 3.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .border(2.dp, color, CircleShape)
                    .background(if (now) color else Color.Transparent)
            )
        }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Solar.Ink)
                if (chip != null) {
                    FwPill(chip, EnergyColors.Accent, EnergyColors.Accent.copy(alpha = 0.14f))
                }
            }
            Text(text, fontSize = 12.5.sp, color = Solar.InkSoft, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/* ==================== seria pasków / sparkline ==================== */

@Composable
fun FwBars(
    values: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = EnergyColors.Solar,
    height: Dp = 100.dp,
    highlightMax: Boolean = true,
    maxHighlightColor: Color = EnergyColors.Accent
) {
    if (values.isEmpty()) return
    val max = values.maxOrNull()?.takeIf { it > 0f } ?: 1f
    val barW = 10.dp
    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        val cs = this.size
        val gap = (cs.width - barW.toPx() * values.size) / (values.size + 1)
        values.forEachIndexed { i, v ->
            val h = (v / max) * cs.height
            val x = gap + i * (barW.toPx() + gap)
            val isMax = highlightMax && v == max
            val c = if (isMax) maxHighlightColor else color
            drawRoundRect(
                color = c,
                topLeft = Offset(x, cs.height - h),
                size = Size(barW.toPx(), h),
                cornerRadius = CornerRadius(barW.toPx() / 2f, barW.toPx() / 2f)
            )
        }
    }
}

@Composable
fun Sparkline(
    values: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = EnergyColors.Solar,
    height: Dp = 34.dp,
    maxValue: Float? = null
) {
    if (values.size < 2) return
    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        val max = (maxValue ?: values.maxOrNull() ?: 1f).coerceAtLeast(0.01f)
        val w = this.size.width
        val h = this.size.height
        val step = w / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * step
            val y = h - (v / max) * h
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val area = Path().apply {
            addPath(path, Offset.Zero)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.16f), color.copy(alpha = 0f))))
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        val last = values.last()
        val lastPoint = Offset(w, h - (last / max) * h)
        drawCircle(Solar.Card, radius = 4.5.dp.toPx(), center = lastPoint)
        drawCircle(color, radius = 3.dp.toPx(), center = lastPoint)
    }
}

/* ==================== drobiazgi ==================== */

@Composable
fun IconTile(
    icon: ImageVector,
    tint: Color,
    size: Dp = 30.dp,
    corner: Dp = 10.dp,
    background: Color? = null
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(background ?: tint.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun LottieIcon(
    animationRes: Int,
    fallback: ImageVector,
    tint: Color,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(animationRes))
    if (composition != null) {
        LottieAnimation(
            composition = composition,
            iterations = LottieConstants.IterateForever,
            modifier = modifier.size(size)
        )
    } else {
        Icon(fallback, null, tint = tint, modifier = modifier.size(size))
    }
}

@Composable
fun AnimatedNumber(
    value: Double,
    format: (Double) -> String,
    fontSize: TextUnit = 14.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    color: Color = Solar.Ink,
    modifier: Modifier = Modifier
) {
    val animatedValue by animateFloatAsState(
        targetValue = value.toFloat(),
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "animatedNumber"
    )
    Text(
        text = format(animatedValue.toDouble()),
        fontSize = fontSize,
        fontWeight = fontWeight,
        color = color,
        modifier = modifier
    )
}

@Composable
fun FwStatRow(
    label: String,
    value: String,
    valueColor: Color = Solar.Ink,
    icon: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (icon != null) {
                Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) { icon() }
            }
            Text(label, fontSize = 13.sp, color = Solar.InkSoft)
        }
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

/* ==================== taryfy G12W ==================== */

/** Popołudniowe okno T2 jest sezonowe: lato (IV–IX) 15–17, zima (X–III) 13–15. */
fun t2Legend(day: LocalDate): String {
    val afternoon = if (day.monthValue in 4..9) "popołudnie 15–17" else "popołudnie 13–15"
    return "T2 noc 22–06 · $afternoon"
}

@Composable
fun LoadingCard(height: Dp = 130.dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(20.dp))
            .background(Solar.Card)
    )
}