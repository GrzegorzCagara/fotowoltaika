package com.example.deyemonitor.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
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
import com.example.deyemonitor.ui.theme.Solar
import kotlin.math.min

@Composable
fun FwScreen(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Solar.Bg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        content()
    }
}

@Composable
fun FwTitle(text: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Solar.Ink)
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(subtitle, fontSize = 13.sp, color = Solar.InkSoft)
        }
    }
}

@Composable
fun FwCard(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.White,
    contentColor: Color = Solar.Ink,
    containerBrush: Brush? = null,
    title: String? = null,
    titleColor: Color = Solar.Ink,
    headline: (@Composable RowScope.() -> Unit)? = null,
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
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (title != null || headline != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    title?.let {
                        Text(it, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = titleColor)
                    }
                    headline?.invoke(this)
                }
            }
            content()
        }
    }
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
                Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) { icon() }
            }
            Text(label, fontSize = 13.sp, color = Solar.InkSoft)
        }
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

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
fun LoadingCard(height: Dp = 130.dp) {
    val infinite = rememberInfiniteTransition(label = "skeleton")
    val phase by infinite.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "sweep"
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(height)) {
            Canvas(Modifier.matchParentSize()) {
                drawRect(Solar.Track)
                val sweep = size.width * 0.55f
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.85f),
                            Color.Transparent
                        )
                    ),
                    topLeft = Offset(phase * size.width - sweep, 0f),
                    size = Size(sweep * 2f, size.height)
                )
            }
        }
    }
}

@Composable
fun FwPill(
    text: String,
    color: Color,
    container: Color,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null
) {
    Surface(shape = RoundedCornerShape(50), color = container, modifier = modifier) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            leading?.invoke()
            Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color)
        }
    }
}

@Composable
fun LivePill(text: String = "Na żywo", tint: Color = Solar.Green) {
    val infinite = rememberInfiniteTransition(label = "live")
    val alpha by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "dot"
    )
    Surface(shape = RoundedCornerShape(50), color = tint.copy(alpha = 0.12f)) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = alpha))
            )
            Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = tint)
        }
    }
}

@Composable
fun FwDivider() {
    Divider(color = Solar.Line, thickness = 1.dp)
}

@Composable
fun FwGauge(
    value: Float,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    strokeWidth: Dp = 11.dp,
    colors: List<Color> = listOf(Solar.Amber, Solar.Orange),
    trackColor: Color = Solar.Track,
    segments: Int = 28,
    center: @Composable (() -> Unit)? = null
) {
    val animated by animateFloatAsState(
        targetValue = value.coerceIn(0f, 1f),
        animationSpec = tween(900),
        label = "gauge"
    )
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cs = this.size
            val sw = strokeWidth.toPx()
            val inset = sw / 2f
            val arcSize = Size(cs.width - inset * 2f, cs.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val gap = 2.2f
            val total = 300f
            val startA = 150f
            val n = segments
            val seg = (total - gap * n) / n
            val step = seg + gap

            drawArc(
                color = trackColor,
                startAngle = startA,
                sweepAngle = total,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(sw, cap = StrokeCap.Round)
            )

            val c0 = colors.firstOrNull() ?: Solar.Amber
            val c1 = colors.lastOrNull() ?: c0
            val full = (animated * n).toInt()
            for (i in 0 until min(full, n)) {
                val t = i.toFloat() / n
                drawArc(
                    color = lerp(c0, c1, t),
                    startAngle = startA + i * step,
                    sweepAngle = seg,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(sw, cap = StrokeCap.Round)
                )
            }
            val rem = animated * n - full
            if (full < n && rem > 0.02f) {
                val t = full.toFloat() / n
                drawArc(
                    color = lerp(c0, c1, t),
                    startAngle = startA + full * step,
                    sweepAngle = seg * rem,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(sw, cap = StrokeCap.Round)
                )
            }
        }
        center?.invoke()
    }
}

@Composable
fun FwBars(
    values: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = Solar.Amber,
    trackColor: Color = Solar.Track,
    height: Dp = 110.dp,
    highlightMax: Boolean = true,
    maxHighlightColor: Color = Solar.Orange
) {
    if (values.isEmpty()) return
    val max = values.maxOrNull()?.takeIf { it > 0f } ?: 1f
    val barW = 12.dp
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
fun FwStackedBar(
    segments: List<Pair<Float, Color>>,
    height: Dp = 12.dp,
    modifier: Modifier = Modifier,
    trackColor: Color = Solar.Track
) {
    var acc = 0f
    segments.forEach { acc += it.first }
    val sum = acc.coerceAtLeast(0.0001f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(trackColor)
    ) {
        segments.forEach { (f, c) ->
            if (f > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((f / sum).coerceIn(0f, 1f))
                        .height(height)
                        .background(c)
                )
            }
        }
    }
}

@Composable
fun FwSegmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(4.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEachIndexed { i, label ->
                val sel = i == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (sel) Solar.Ink else Color.Transparent)
                        .clickable { onSelect(i) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) Color.White else Solar.InkSoft
                    )
                }
            }
        }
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
            .background(Solar.Track)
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