package com.tsuyoku.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Chalk and indigo. A cool chalk-white base, graphite ink, and one accent: ai (藍), Japanese indigo.
 * Colour is spent only on progress and the main action; everything else is ink or pencil grey.
 */
object TsuyokuColors {
    // Light
    val Chalk = Color(0xFFF2F3F0)
    val Slate = Color(0xFFE6E8E4)
    val Ink = Color(0xFF171C26)
    val Pencil = Color(0xFF5E6572)
    val Rule = Color(0xFFD4D7D2)
    val Ai = Color(0xFF2D4BB3)
    val AiWash = Color(0xFFDCE2F5)

    // Dark
    val Night = Color(0xFF101318)
    val NightSlate = Color(0xFF1B1F27)
    val NightInk = Color(0xFFE9EBE7)
    val NightPencil = Color(0xFF959CA8)
    val NightRule = Color(0xFF2B303A)
    val AiBright = Color(0xFF93A6FF)
    val AiDeep = Color(0xFF26315C)

    /** Route line and position dot on maps, which draw outside the Compose theme. */
    val Route = Ai
}

private val LightScheme = lightColorScheme(
    primary = TsuyokuColors.Ai,
    onPrimary = Color.White,
    primaryContainer = TsuyokuColors.AiWash,
    onPrimaryContainer = Color(0xFF14245E),
    secondary = TsuyokuColors.Ink,
    onSecondary = TsuyokuColors.Chalk,
    secondaryContainer = TsuyokuColors.AiWash,
    onSecondaryContainer = Color(0xFF14245E),
    tertiary = TsuyokuColors.Ai,
    background = TsuyokuColors.Chalk,
    onBackground = TsuyokuColors.Ink,
    surface = TsuyokuColors.Chalk,
    onSurface = TsuyokuColors.Ink,
    surfaceVariant = TsuyokuColors.Slate,
    onSurfaceVariant = TsuyokuColors.Pencil,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEDEEEB),
    surfaceContainer = TsuyokuColors.Slate,
    surfaceContainerHigh = Color(0xFFDFE1DD),
    surfaceContainerHighest = Color(0xFFD8DBD6),
    outline = Color(0xFFA9AEB5),
    outlineVariant = TsuyokuColors.Rule,
    error = Color(0xFFB3261E),
)

private val DarkScheme = darkColorScheme(
    primary = TsuyokuColors.AiBright,
    onPrimary = Color(0xFF0E1A4A),
    primaryContainer = TsuyokuColors.AiDeep,
    onPrimaryContainer = Color(0xFFDCE2FF),
    secondary = TsuyokuColors.NightInk,
    onSecondary = TsuyokuColors.Night,
    secondaryContainer = TsuyokuColors.AiDeep,
    onSecondaryContainer = Color(0xFFDCE2FF),
    tertiary = TsuyokuColors.AiBright,
    background = TsuyokuColors.Night,
    onBackground = TsuyokuColors.NightInk,
    surface = TsuyokuColors.Night,
    onSurface = TsuyokuColors.NightInk,
    surfaceVariant = TsuyokuColors.NightSlate,
    onSurfaceVariant = TsuyokuColors.NightPencil,
    surfaceContainerLowest = Color(0xFF0B0D11),
    surfaceContainerLow = Color(0xFF15181E),
    surfaceContainer = TsuyokuColors.NightSlate,
    surfaceContainerHigh = Color(0xFF232832),
    surfaceContainerHighest = Color(0xFF2B303A),
    outline = Color(0xFF5A606B),
    outlineVariant = TsuyokuColors.NightRule,
)

/** Roboto Condensed ships with Android; used for every number and screen title. */
val Condensed = FontFamily(
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Normal),
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Medium),
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Bold),
)

private const val TabularFigures = "tnum"

private val AppTypography = Typography(
    // Big numbers: rep counts, run timer, water total.
    displayLarge = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 88.sp, lineHeight = 88.sp, letterSpacing = (-2).sp, fontFeatureSettings = TabularFigures),
    displayMedium = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 60.sp, lineHeight = 62.sp, letterSpacing = (-1.5).sp, fontFeatureSettings = TabularFigures),
    displaySmall = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 48.sp, letterSpacing = (-1).sp, fontFeatureSettings = TabularFigures),
    // Screen titles.
    headlineLarge = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.25).sp, fontFeatureSettings = TabularFigures),
    headlineSmall = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 30.sp, fontFeatureSettings = TabularFigures),
    titleLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.2.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.2.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.3.sp),
)

// Radius follows hierarchy: chips and small controls 8, panels 16, the one hero panel per screen 24.
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun TsuyokuTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkScheme else LightScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
