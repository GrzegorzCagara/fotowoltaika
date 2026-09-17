package com.example.deyemonitor.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Solar {
    val Bg = Color(0xFFF2F5F9)
    val Ink = Color(0xFF101828)
    val InkSoft = Color(0xFF667085)
    val Faint = Color(0xFF98A2B3)
    val Line = Color(0xFFE4E7EC)
    val Track = Color(0xFFE9EDF3)

    val Amber = Color(0xFFF59E0B)
    val Orange = Color(0xFFF97316)
    val Green = Color(0xFF16A34A)
    val Red = Color(0xFFDC2626)
    val Teal = Color(0xFF0D9488)
    val Sky = Color(0xFF0284C7)
    val Purple = Color(0xFF7C3AED)
    val Navy = Color(0xFF0F172A)

    val Sun = Brush.linearGradient(listOf(Color(0xFFFBBF24), Color(0xFFF97316)))
    val TealGrad = Brush.linearGradient(listOf(Color(0xFF14B8A6), Color(0xFF06B6D4)))
    val PurpleGrad = Brush.linearGradient(listOf(Color(0xFF8B5CF6), Color(0xFF6366F1)))
    val GreenGrad = Brush.linearGradient(listOf(Color(0xFF4ADE80), Color(0xFF16A34A)))
    val RedGrad = Brush.linearGradient(listOf(Color(0xFFF87171), Color(0xFFDC2626)))
    val SkyGrad = Brush.linearGradient(listOf(Color(0xFF38BDF8), Color(0xFF0284C7)))
    val HeroGradient = Brush.linearGradient(
        listOf(Color(0xFF0B1220), Color(0xFF16283F), Color(0xFF0F1E33))
    )
}

private val SolarColors = lightColorScheme(
    primary = Solar.Amber,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFF3E0),
    onPrimaryContainer = Color(0xFF7A4D00),
    secondary = Solar.Teal,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5F5F1),
    onSecondaryContainer = Color(0xFF115E59),
    tertiary = Solar.Purple,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEDE9FE),
    onTertiaryContainer = Color(0xFF3B1C8A),
    background = Solar.Bg,
    onBackground = Solar.Ink,
    surface = Color.White,
    onSurface = Solar.Ink,
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Solar.InkSoft,
    outline = Solar.Line,
    outlineVariant = Solar.Line,
    error = Solar.Red,
    onError = Color.White,
    errorContainer = Color(0xFFFFEAE9),
    onErrorContainer = Color(0xFFB71C1C)
)

private val SolarTypography = Typography(
    displayMedium = TextStyle(fontSize = 42.sp, fontWeight = FontWeight.Bold),
    headlineLarge = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
)

private val SolarShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun DeyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SolarColors,
        typography = SolarTypography,
        shapes = SolarShapes,
        content = content
    )
}