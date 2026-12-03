package com.tsuyoku.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuyoku.R

/** The palette from design/DESIGN.md. One look for the whole app, light or dark system theme. */
object TsuyokuColors {
    /** Screen background. */
    val Blue = Color(0xFF2457E6)
    /** Cards. */
    val Ink = Color(0xFF0E1220)
    /** Bottom nav, sheets, text on white buttons. */
    val Deep = Color(0xFF1A3FAE)
    val BarIdle = Color(0xFF86A6F7)
    val PillIdle = Color(0xFF5276DC)
    /** Segmented toggle track on ink cards. */
    val Track = Color(0xFF1C2236)
    val Muted = Color(0xFFAAB3CC)
    val White = Color.White

    /** Water in the bottle: just darker than the background, surface to bottom. */
    val WaterTop = Color(0xFF1D49C2)
    val WaterBottom = Color(0xFF173A9C)

    /** Route line and position dot on the run map, which draws outside Compose. */
    val Route = Blue
}

private val Scheme = darkColorScheme(
    primary = TsuyokuColors.White,
    onPrimary = TsuyokuColors.Deep,
    primaryContainer = TsuyokuColors.Deep,
    onPrimaryContainer = TsuyokuColors.White,
    secondary = TsuyokuColors.White,
    onSecondary = TsuyokuColors.Deep,
    secondaryContainer = TsuyokuColors.Deep,
    onSecondaryContainer = TsuyokuColors.White,
    tertiary = TsuyokuColors.BarIdle,
    onTertiary = TsuyokuColors.Ink,
    background = TsuyokuColors.Blue,
    onBackground = TsuyokuColors.White,
    surface = TsuyokuColors.Ink,
    onSurface = TsuyokuColors.White,
    surfaceVariant = TsuyokuColors.Track,
    onSurfaceVariant = TsuyokuColors.Muted,
    surfaceContainerLowest = TsuyokuColors.Ink,
    surfaceContainerLow = TsuyokuColors.Ink,
    surfaceContainer = TsuyokuColors.Ink,
    surfaceContainerHigh = TsuyokuColors.Ink,
    surfaceContainerHighest = TsuyokuColors.Track,
    outline = TsuyokuColors.PillIdle,
    outlineVariant = TsuyokuColors.Track,
    error = Color(0xFFFF8A80),
    onError = TsuyokuColors.Ink,
)

/** Space Grotesk, bundled (variable font), used at the two weights the design calls for. */
@OptIn(ExperimentalTextApi::class)
val SpaceGrotesk = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.space_grotesk, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.space_grotesk, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.space_grotesk, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

private fun style(size: Int, weight: FontWeight, line: Int = (size * 1.25f).toInt(), tracking: Float = 0f) = TextStyle(
    fontFamily = SpaceGrotesk,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
    fontFeatureSettings = "tnum",
)

private val AppTypography = Typography(
    // Big counts: reps on the camera card, water totals.
    displayLarge = style(76, FontWeight.Bold, line = 76),
    displayMedium = style(44, FontWeight.Bold, line = 48),
    displaySmall = style(40, FontWeight.Bold, line = 40),
    headlineLarge = style(30, FontWeight.Bold, line = 36),
    headlineMedium = style(24, FontWeight.Bold, line = 30),
    headlineSmall = style(20, FontWeight.Bold, line = 26),
    titleLarge = style(18, FontWeight.Bold, line = 24),
    titleMedium = style(16, FontWeight.Medium, line = 22),
    titleSmall = style(15, FontWeight.Bold, line = 20),
    bodyLarge = style(16, FontWeight.Medium, line = 23),
    bodyMedium = style(14, FontWeight.Medium, line = 20),
    bodySmall = style(13, FontWeight.Medium, line = 18),
    labelLarge = style(16, FontWeight.Bold, line = 20),
    labelMedium = style(13, FontWeight.Medium, line = 16),
    labelSmall = style(12, FontWeight.Medium, line = 15),
)

// Squarish corners: bars 9, buttons 14, cards and sheets 20.
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(9.dp),
    small = RoundedCornerShape(9.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun TsuyokuTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = AppTypography, shapes = AppShapes, content = content)
}
