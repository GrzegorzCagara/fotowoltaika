package com.example.deyemonitor.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Kolory z makiecie (index.html). Ten sam zestaw na wszystkich ekranach,
 * żeby oznaczenia były spójne (słońce, bateria, sieć, dom...).
 */
object EnergyColors {
    val Solar = Color(0xFFC98500)      // słońce / PV
    val Batt = Color(0xFF199E70)       // bateria
    val Grid = Color(0xFF3987E5)       // sieć / T2
    val Home = Color(0xFFC3C2B7)       // dom
    val West = Color(0xFF9085E9)       // zachód (PV2)
    val T1 = Color(0xFFD95926)         // taryfa T1
    val T2 = Color(0xFF3987E5)         // taryfa T2
    val Neutral = Color(0xFF4B4F58)    // domyślny / szary słupek
    val Accent = Color(0xFFF5B301)     // akcent UI
    val Good = Color(0xFF0CA30C)       // OK / opłacalny eksport
    val Warn = Color(0xFFFAB219)       // uwaga
    val Serious = Color(0xFFEC835A)    // poważne
    val Crit = Color(0xFFD03B3B)       // krytyczne / cena ujemna
}

/**
 * Paleta ciemna z makiecie.
 * `Solar` to nazwa historyczna — wartości odpowiadają tokenom z index.html.
 */
object Solar {
    val Bg = Color(0xFF0B0C0E)         // --page
    val Card = Color(0xFF17191D)       // --card
    val Card2 = Color(0xFF1F2227)      // --card2
    val Card3 = Color(0xFF262A30)      // --card3
    val Ink = Color(0xFFF4F4F2)        // --ink
    val InkSoft = Color(0xFFC3C2B7)    // --ink2
    val Faint = Color(0xFF8A8B90)      // --muted
    val Line = Color(0x14FFFFFF)       // --hair (biały 8%)
    val GridLine = Color(0xFF2A2D33)   // --grid
    val Track = Color(0xFF3A3D44)      // --base
    val NavBar = Color(0xFF0F1013)

    val Accent = EnergyColors.Accent
    val Amber = EnergyColors.Solar
    val Orange = EnergyColors.Serious
    val Green = EnergyColors.Good
    val Red = EnergyColors.Crit
    val Teal = EnergyColors.Batt
    val Sky = EnergyColors.Grid
    val Purple = EnergyColors.West
    val Navy = Solar.Card3
}

private val SolarColors = darkColorScheme(
    primary = EnergyColors.Accent,
    onPrimary = Color(0xFF1A1300),
    primaryContainer = EnergyColors.Accent.copy(alpha = 0.14f),
    onPrimaryContainer = EnergyColors.Accent,
    secondary = EnergyColors.Batt,
    onSecondary = Color.White,
    secondaryContainer = EnergyColors.Batt.copy(alpha = 0.14f),
    onSecondaryContainer = EnergyColors.Batt,
    tertiary = EnergyColors.West,
    onTertiary = Color.White,
    tertiaryContainer = EnergyColors.West.copy(alpha = 0.14f),
    onTertiaryContainer = EnergyColors.West,
    background = Solar.Bg,
    onBackground = Solar.Ink,
    surface = Solar.Card,
    onSurface = Solar.Ink,
    surfaceVariant = Solar.Card2,
    onSurfaceVariant = Solar.InkSoft,
    outline = Solar.Line,
    outlineVariant = Solar.Line,
    error = EnergyColors.Crit,
    onError = Color.White,
    errorContainer = EnergyColors.Crit.copy(alpha = 0.16f),
    onErrorContainer = EnergyColors.Crit
)

private val SolarTypography = Typography(
    displayMedium = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.4).sp),
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold),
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
