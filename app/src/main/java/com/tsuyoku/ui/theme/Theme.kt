package com.tsuyoku.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Vermilion accent (強く: "strongly") on a near-black, warm-grey base. One theme, app-wide. */
object TsuyokuColors {
    val Vermilion = Color(0xFFFF5A47)
    val VermilionDim = Color(0xFF5C1F17)
    val Water = Color(0xFF4FB3FF)
    val Run = Color(0xFF7BE07B)
    val Gold = Color(0xFFFFC94D)
    val Background = Color(0xFF0E0D0C)
    val Surface = Color(0xFF1A1817)
    val SurfaceHigh = Color(0xFF262321)
    val OnSurfaceMuted = Color(0xFFA8A29E)
}

private val Scheme = darkColorScheme(
    primary = TsuyokuColors.Vermilion,
    onPrimary = Color.Black,
    primaryContainer = TsuyokuColors.VermilionDim,
    onPrimaryContainer = Color(0xFFFFDAD4),
    secondary = TsuyokuColors.Gold,
    onSecondary = Color.Black,
    tertiary = TsuyokuColors.Water,
    onTertiary = Color.Black,
    background = TsuyokuColors.Background,
    onBackground = Color(0xFFF2EFEC),
    surface = TsuyokuColors.Surface,
    onSurface = Color(0xFFF2EFEC),
    surfaceVariant = TsuyokuColors.SurfaceHigh,
    onSurfaceVariant = TsuyokuColors.OnSurfaceMuted,
    surfaceContainer = TsuyokuColors.Surface,
    surfaceContainerHigh = TsuyokuColors.SurfaceHigh,
    outline = Color(0xFF4A4542),
)

private val AppTypography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontWeight = FontWeight.Black),
        displayMedium = displayMedium.copy(fontWeight = FontWeight.Black),
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.Bold),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
    )
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun TsuyokuTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = AppTypography, shapes = AppShapes, content = content)
}
