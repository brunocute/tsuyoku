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

/**
 * The palette, mapped onto the v3 look (design/v3, UX.md C): black, flat dark sections and one
 * lime accent. Older names are kept so every screen picks up the new colours.
 */
object TsuyokuColors {
    val GradientTop = V3.Black
    val GradientMid = V3.Black
    val GradientBottom = V3.Black

    /** The logo's T and the background colour. */
    val Blue = V3.Black
    /** Accent: selected tab, primary buttons, lit blocks. */
    val Lime = V3.Lime
    /** Sheets and dialogs; also text on lime (near black). */
    val Ink = V3.Sheet
    /** Kept for older call sites: sheets now use ink. */
    val Deep = Ink
    val Muted = V3.Muted
    val White = V3.Text

    /** Flat sections (were glass). No border in v3. */
    val Glass = V3.Section
    val GlassBorder = Color.Transparent
    /** Chips and option cards before they're picked. */
    val GlassFaint = V3.Sheet
    /** Unlit blocks and empty tracks. */
    val Unlit = V3.Divider

    // Older names, mapped onto the same palette.
    val BarIdle = V3.Outline
    val PillIdle = GlassFaint
    val Track = V3.Divider

    /** The sea in the Daybreak celebration (kept: it's an animation, not chrome). */
    val SeaTop = Color(0xFF231BC4)
    val SeaBottom = Color(0xFF150F86)
    val SeaBackWave = Color(0xFF6F6CF7).copy(alpha = 0.55f)
    val SeaSurface = Color(0xFFC9C8FF)

    /** Run map route line and position dot (drawn outside Compose). */
    val Route = Lime
}

/** The app background: black. Overdrive (tap the T logo 7 times) keeps its neon night gradient. */
fun Modifier.appBackground(): Modifier = drawBehind {
    if (!com.tsuyoku.ui.eggs.Eggs.overdrive) {
        drawRect(V3.Black)
        return@drawBehind
    }
    // CSS angles run clockwise from "to top"; the gradient line spans the box like CSS does.
    val a = Math.toRadians(170.0)
    val dx = sin(a).toFloat()
    val dy = -cos(a).toFloat()
    val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
    val c = Offset(size.width / 2f, size.height / 2f)
    drawRect(
        Brush.linearGradient(
            0f to Color(0xFF0B0322),
            0.45f to Color(0xFF3A0B7A),
            1f to Color(0xFF00A6C8),
            start = Offset(c.x - dx * half, c.y - dy * half),
            end = Offset(c.x + dx * half, c.y + dy * half),
        ),
    )
}

/** The mockups' `cubic-bezier(.3,1.45,.5,1)`: a quick spring with a small overshoot. */
fun <T> tsuSpring(): SpringSpec<T> = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)

private val Scheme = darkColorScheme(
    primary = TsuyokuColors.Lime,
    onPrimary = V3.Black,
    primaryContainer = TsuyokuColors.Ink,
    onPrimaryContainer = TsuyokuColors.White,
    secondary = TsuyokuColors.White,
    onSecondary = TsuyokuColors.Ink,
    secondaryContainer = TsuyokuColors.Ink,
    onSecondaryContainer = TsuyokuColors.White,
    tertiary = TsuyokuColors.Lime,
    onTertiary = V3.Black,
    background = V3.Black,
    onBackground = TsuyokuColors.White,
    surface = TsuyokuColors.Ink,
    onSurface = TsuyokuColors.White,
    surfaceVariant = V3.Section,
    onSurfaceVariant = TsuyokuColors.Muted,
    surfaceContainerLowest = TsuyokuColors.Ink,
    surfaceContainerLow = TsuyokuColors.Ink,
    surfaceContainer = TsuyokuColors.Ink,
    surfaceContainerHigh = TsuyokuColors.Ink,
    surfaceContainerHighest = TsuyokuColors.Ink,
    outline = V3.Outline,
    outlineVariant = V3.Divider,
    error = Color(0xFFFFB4A9),
    onError = TsuyokuColors.Ink,
)

/** Space Grotesk, bundled (variable font). Still used by the share cards and the licence screen. */
@OptIn(ExperimentalTextApi::class)
val SpaceGrotesk = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.space_grotesk, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.space_grotesk, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.space_grotesk, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

/** Inter (SIL OFL 1.1), bundled at the four weights the v3 mockups use. */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

private fun style(size: Int, weight: FontWeight, line: Int = (size * 1.25f).toInt(), tracking: Float = 0f) = TextStyle(
    fontFamily = Inter,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
    fontFeatureSettings = "tnum",
)

private val AppTypography = Typography(
    displayLarge = style(92, FontWeight.ExtraBold, line = 92, tracking = -2f),
    displayMedium = style(76, FontWeight.ExtraBold, line = 76, tracking = -1.5f),
    displaySmall = style(52, FontWeight.ExtraBold, line = 54, tracking = -1f),
    headlineLarge = style(36, FontWeight.ExtraBold, line = 40, tracking = -0.5f),
    headlineMedium = style(30, FontWeight.ExtraBold, line = 35, tracking = -0.3f),
    headlineSmall = style(22, FontWeight.ExtraBold, line = 28),
    titleLarge = style(18, FontWeight.ExtraBold, line = 24),
    titleMedium = style(17, FontWeight.ExtraBold, line = 22),
    titleSmall = style(15, FontWeight.SemiBold, line = 20),
    bodyLarge = style(15, FontWeight.Normal, line = 21),
    bodyMedium = style(14, FontWeight.Normal, line = 20),
    bodySmall = style(12, FontWeight.Normal, line = 17),
    labelLarge = style(16, FontWeight.ExtraBold, line = 22),
    labelMedium = style(12, FontWeight.SemiBold, line = 16),
    labelSmall = style(11, FontWeight.Normal, line = 15),
)

// Corners (v3): small 8, cards 16, sheets 20.
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun TsuyokuTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = AppTypography, shapes = AppShapes, content = content)
}
