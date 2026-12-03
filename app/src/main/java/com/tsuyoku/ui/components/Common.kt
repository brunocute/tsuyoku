package com.tsuyoku.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.width
import com.tsuyoku.ui.theme.TsuyokuColors

/** Side margin shared by every screen, so titles, numbers and rows line up on one edge. */
val Gutter = 20.dp

/** Content padding for a screen's scrolling list. */
val ScreenPadding = PaddingValues(start = Gutter, end = Gutter, top = 8.dp, bottom = 32.dp)

/**
 * Standard screen frame on the blue background: back arrow and the animated logo mark (never
 * text beside the mark), then the screen title on its own line.
 */
@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().height(60.dp).padding(start = if (onBack != null) 4.dp else Gutter, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    LogoMark()
                    Spacer(Modifier.weight(1f))
                    actions()
                }
                if (title.isNotEmpty()) {
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineLarge,
                        modifier = Modifier.padding(start = Gutter, end = Gutter, bottom = 12.dp),
                    )
                }
            }
        },
        content = content,
    )
}

/** A number with a small label under it, as in the stats row on the ink card. */
@Composable
fun Stat(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    quiet: Boolean = false,
    labelColor: Color = TsuyokuColors.Muted,
    rolling: Boolean = true,
) {
    Column(modifier) {
        val style = if (large) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium
        val color = if (quiet) TsuyokuColors.White.copy(alpha = 0.55f) else TsuyokuColors.White
        if (rolling) RollingNumber(value, style, color = color) else Text(value, style = style, color = color)
        Text(label, style = MaterialTheme.typography.bodySmall, color = labelColor)
    }
}

/** A squarish block for grouping: an ink card by default. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    color: Color = TsuyokuColors.Ink,
    padding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().background(color, Corners.Card).padding(padding),
        content = content,
    )
}

/** Muted heading that starts a group of rows. */
@Composable
fun GroupHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = TsuyokuColors.White.copy(alpha = 0.8f),
        modifier = modifier.padding(top = 20.dp, bottom = 6.dp),
    )
}

/** Thin progress line that eases towards [progress] (0..1). */
@Composable
fun ProgressLine(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    height: Dp = 4.dp,
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "line",
    )
    Box(modifier.fillMaxWidth().height(height).background(color.copy(alpha = 0.16f), CircleShape)) {
        if (animated > 0f) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(animated).background(color, CircleShape))
        }
    }
}

/**
 * Shrinks a control while it is held and springs it back on release, so a press feels
 * physical. Pass the same [interactionSource] the control itself uses.
 */
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.93f): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    // A springy overshoot, like the mockups' `cubic-bezier(.34,1.8,.64,1)` on :active.
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMediumLow),
        label = "press",
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * Short vibrations through the view, so they follow the phone's own touch-feedback setting
 * and need no VIBRATE permission.
 */
object Haptics {
    /** Something was saved or confirmed. */
    fun confirm(view: View) {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** Something was removed or refused. */
    fun reject(view: View) {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
    }

    /** A light tick for toggles. */
    fun tick(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
}

fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
