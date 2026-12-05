package com.tsuyoku.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The v2 palette from design/DESIGN.md: an indigo gradient, lime accent and ink sheets. */
object TsuyokuColors {
    val GradientTop = Color(0xFF2A1FC9)
    val GradientMid = Color(0xFF2F27E0)
    val GradientBottom = Color(0xFF4A45F5)

    /** Solid stand-in for the gradient, and the logo's T. */
    val Blue = GradientMid
    /** Accent: selected tab, primary buttons, lit blocks. */
    val Lime = Color(0xFFD4FF4F)
    /** Nav bar, sheets, dialogs, text on lime. */
    val Ink = Color(0xFF12103A)
    /** Kept for older call sites: sheets now use ink. */
    val Deep = Ink
    val Muted = Color(0xFFD5D6FF)
    val White = Color.White

    /** Glass surfaces: white at 12% with a 1 dp white 18% border. */
    val Glass = Color.White.copy(alpha = 0.12f)
    val GlassBorder = Color.White.copy(alpha = 0.18f)
    /** Chips and option cards before they're picked. */
    val GlassFaint = Color.White.copy(alpha = 0.10f)
    /** Unlit blocks and empty tracks. */
    val Unlit = Color.White.copy(alpha = 0.13f)

    // Older names, mapped onto the v2 palette.
    val BarIdle = Color.White.copy(alpha = 0.55f)
    val PillIdle = GlassFaint
    val Track = Glass

    /** Water in the bottle: only slightly darker than the background. */
    val WaterTop = Color(0xFF231BC4)
    val WaterBottom = Color(0xFF150F86)
    val WaterBackWave = Color(0xFF6F6CF7).copy(alpha = 0.55f)
    val WaterSurface = Color(0xFFC9C8FF)

    /** Run map route line and position dot (drawn outside Compose). */
    val Route = Lime
}

/** The background gradient: CSS `linear-gradient(170deg, #2A1FC9 0%, #2F27E0 45%, #4A45F5 100%)`. */
fun Modifier.appBackground(): Modifier = drawBehind {
    // CSS angles run clockwise from "to top"; the gradient line spans the box like CSS does.
    val a = Math.toRadians(170.0)
    val dx = sin(a).toFloat()
    val dy = -cos(a).toFloat()
    val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
    val c = Offset(size.width / 2f, size.height / 2f)
    // Item 18, Overdrive (tap the T logo 7 times): a neon night version of the same gradient.
    val neon = com.tsuyoku.ui.eggs.Eggs.overdrive
    drawRect(
        Brush.linearGradient(
            0f to if (neon) Color(0xFF0B0322) else TsuyokuColors.GradientTop,
            0.45f to if (neon) Color(0xFF3A0B7A) else TsuyokuColors.GradientMid,
            1f to if (neon) Color(0xFF00A6C8) else TsuyokuColors.GradientBottom,
            start = Offset(c.x - dx * half, c.y - dy * half),
            end = Offset(c.x + dx * half, c.y + dy * half),
        ),
    )
}

/** The mockups' `cubic-bezier(.3,1.45,.5,1)`: a quick spring with a small overshoot. */
fun <T> tsuSpring(): SpringSpec<T> = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)

private val Scheme = darkColorScheme(
    primary = TsuyokuColors.Lime,
    onPrimary = TsuyokuColors.Ink,
    primaryContainer = TsuyokuColors.Ink,
    onPrimaryContainer = TsuyokuColors.White,
    secondary = TsuyokuColors.White,
    onSecondary = TsuyokuColors.Ink,
    secondaryContainer = TsuyokuColors.Ink,
    onSecondaryContainer = TsuyokuColors.White,
    tertiary = TsuyokuColors.Lime,
    onTertiary = TsuyokuColors.Ink,
    background = TsuyokuColors.Blue,
    onBackground = TsuyokuColors.White,
    surface = TsuyokuColors.Ink,
    onSurface = TsuyokuColors.White,
    surfaceVariant = TsuyokuColors.Glass,
    onSurfaceVariant = TsuyokuColors.Muted,
    surfaceContainerLowest = TsuyokuColors.Ink,
    surfaceContainerLow = TsuyokuColors.Ink,
    surfaceContainer = TsuyokuColors.Ink,
    surfaceContainerHigh = TsuyokuColors.Ink,
    surfaceContainerHighest = TsuyokuColors.Ink,
    outline = TsuyokuColors.GlassBorder,
    outlineVariant = TsuyokuColors.GlassBorder,
    error = Color(0xFFFFB4A9),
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
    displayLarge = style(92, FontWeight.Bold, line = 92),
    displayMedium = style(76, FontWeight.Bold, line = 76),
    displaySmall = style(52, FontWeight.Bold, line = 52),
    headlineLarge = style(36, FontWeight.Bold, line = 40),
    headlineMedium = style(30, FontWeight.Bold, line = 35),
    headlineSmall = style(24, FontWeight.Bold, line = 30),
    titleLarge = style(19, FontWeight.Bold, line = 24),
    titleMedium = style(17, FontWeight.Bold, line = 22),
    titleSmall = style(15, FontWeight.Bold, line = 20),
    bodyLarge = style(15, FontWeight.Medium, line = 21),
    bodyMedium = style(14, FontWeight.Medium, line = 20),
    bodySmall = style(13, FontWeight.Medium, line = 18),
    labelLarge = style(17, FontWeight.Bold, line = 22),
    labelMedium = style(13, FontWeight.Bold, line = 16),
    labelSmall = style(12, FontWeight.Medium, line = 15),
)

// Corners: chips 14, cards 20-22, sheets 26.
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(5.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun TsuyokuTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = AppTypography, shapes = AppShapes, content = content)
}
