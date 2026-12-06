package com.tsuyoku.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tsuyoku.ui.theme.V3
import kotlinx.coroutines.delay
import kotlin.math.sin

/**
 * The streak fire on milestone days (3, 7, 14, 30…): a flickering flame rises, the number pops,
 * then it fades by itself (or on a tap). Plays once per milestone.
 */
@Composable
fun FireStreak(days: Int, onDone: () -> Unit) {
    val view = LocalView.current
    val rise = remember { Animatable(0f) }
    val pop = remember { Animatable(0.4f) }
    val fade = remember { Animatable(1f) }
    val flicker = rememberInfiniteTransition(label = "fire")
    val t by flicker.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "flick")
    LaunchedEffect(Unit) {
        Haptics.success(view)
        rise.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
        pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 300f))
        delay(2_400)
        fade.animateTo(0f, tween(500))
        onDone()
    }
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().alpha(fade.value).background(Color.Black.copy(alpha = 0.75f))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDone)
                .semantics { contentDescription = "$days day streak" },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Canvas(Modifier.size(180.dp, 220.dp)) {
                    val w = size.width; val h = size.height
                    val r = rise.value
                    // Three layered flames, each swaying a little out of step.
                    listOf(
                        Triple(1.0f, listOf(Color(0xFFFF5A1F), Color(0xFFFFB020)), 0f),
                        Triple(0.72f, listOf(Color(0xFFFFB020), Color(0xFFFFE066)), 1.3f),
                        Triple(0.45f, listOf(V3.Lime, Color(0xFFFFFFE0)), 2.6f),
                    ).forEach { (k, colors, phase) ->
                        val sway = sin(t + phase) * w * 0.05f
                        val top = h - h * k * r * (0.92f + 0.08f * sin(t * 2 + phase))
                        val half = w * 0.42f * k
                        val cx = w / 2
                        val p = Path().apply {
                            moveTo(cx - half, h)
                            cubicTo(cx - half * 1.1f, h - (h - top) * 0.45f, cx - half * 0.2f + sway, top + (h - top) * 0.35f, cx + sway * 1.6f, top)
                            cubicTo(cx + half * 0.25f + sway, top + (h - top) * 0.4f, cx + half * 1.1f, h - (h - top) * 0.45f, cx + half, h)
                            close()
                        }
                        drawPath(p, Brush.verticalGradient(colors, startY = h, endY = top))
                    }
                    // Sparks drifting up.
                    repeat(6) { i ->
                        val y = h * (1 - ((t / (2 * Math.PI).toFloat() + i / 6f) % 1f)) * r
                        drawCircle(Color(0xFFFFE066).copy(alpha = 0.7f), radius = 3.dp.toPx(), center = Offset(w * (0.25f + 0.1f * i) + sin(t + i) * 8, y))
                    }
                }
                Text("$days", color = V3.Lime, fontSize = 88.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.scale(pop.value))
                Text("day streak!", color = V3.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Rest days count too. Keep it going.", color = V3.Muted, fontSize = 14.sp)
            }
        }
    }
}
