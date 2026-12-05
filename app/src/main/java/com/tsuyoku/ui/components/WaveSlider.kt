package com.tsuyoku.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlin.math.exp
import kotlin.math.roundToInt

/** Snaps [raw] to the nearest [step] from [min], inside [min]..[max] (item 25). */
internal fun waveSnap(raw: Float, min: Int, max: Int, step: Int): Int =
    (min + ((raw - min) / step).roundToInt() * step).coerceIn(min, max)

/**
 * The water wave slider (Water.dc.html): 33 rounded bars that swell into a wave around the
 * value, lime up to it with a glow at the peak. Drag or tap; each step ticks and shakes the row
 * about 1.5 dp. A screen reader gets the value and step actions. No motion with "remove animations".
 */
@Composable
fun WaveSlider(
    value: Int,
    onChange: (Int) -> Unit,
    min: Int,
    max: Int,
    step: Int,
    label: String,
    valueText: (Int) -> String,
    modifier: Modifier = Modifier,
    /** True while a finger is on the slider (for [dragBlur] on the number it drives). */
    onDragging: (Boolean) -> Unit = {},
) {
    val view = LocalView.current
    val reduce = rememberReduceMotion()
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val report by rememberUpdatedState(onDragging)
    // A press and a drag are separate gestures (a drag cancels the press), so track both.
    val touch = remember { booleanArrayOf(false, false) }
    fun touching(press: Boolean? = null, drag: Boolean? = null) {
        val before = touch[0] || touch[1]
        press?.let { touch[0] = it }; drag?.let { touch[1] = it }
        val now = touch[0] || touch[1]
        if (now != before) report(now)
    }
    val bars = 33
    val target = (value - min).toFloat() / (max - min) * (bars - 1)
    val pos by animateFloatAsState(target, if (reduce) spring(stiffness = 100_000f) else spring(dampingRatio = 0.8f, stiffness = 900f), label = "wave")
    val shake = remember { Animatable(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(value) {
        if (reduce) return@LaunchedEffect
        val dir = if (shake.value >= 0f) -1f else 1f
        shake.animateTo(0f, keyframes { durationMillis = 160; 1.5f * dir at 48 using FastOutSlowInEasing; -1.5f * dir at 112 using FastOutSlowInEasing })
    }
    fun pick(x: Float) {
        val v = waveSnap(min + (x / width).coerceIn(0f, 1f) * (max - min), min, max, step)
        if (v != current) { change(v); Haptics.tick(view) }
    }
    Canvas(
        modifier.tsuyoPerch().fillMaxWidth().height(72.dp)
            .graphicsLayer { translationX = shake.value * density }
            // Finger down / up, watched without consuming anything (taps and drags still work).
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    touching(press = true)
                    do { val e = awaitPointerEvent(PointerEventPass.Initial) } while (e.changes.any { it.pressed })
                    touching(press = false)
                }
            }
            .pointerInput(Unit) { detectTapGestures { pick(it.x) } }
            // Horizontal drags are consumed here, so a pager behind never swipes while dragging.
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { touching(drag = true) }, onDragEnd = { touching(drag = false) }, onDragCancel = { touching(drag = false) },
                ) { ch, _ -> ch.consume(); pick(ch.position.x) }
            }
            .semantics {
                contentDescription = label
                stateDescription = valueText(value)
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), min.toFloat()..max.toFloat(), (max - min) / step - 1)
                setProgress { t -> val v = waveSnap(t, min, max, step); if (v != current) change(v); true }
            },
    ) {
        width = size.width
        val gap = size.width / bars
        val barW = gap * 0.42f
        for (i in 0 until bars) {
            val d = i - pos
            val h = (16f + 44f * exp(-d * d / 7f)).dp.toPx().coerceAtMost(size.height)
            val lit = i <= pos + 0.5f
            val x = gap * i + (gap - barW) / 2
            val top = (size.height - h) / 2
            if (lit && kotlin.math.abs(d) < 0.9f) {
                drawRoundRect(TsuyokuColors.Lime.copy(alpha = 0.35f), Offset(x - 4.dp.toPx(), top - 4.dp.toPx()), Size(barW + 8.dp.toPx(), h + 8.dp.toPx()), CornerRadius(barW))
            }
            drawRoundRect(if (lit) TsuyokuColors.Lime else Color.White.copy(alpha = 0.28f), Offset(x, top), Size(barW, h), CornerRadius(barW / 2))
        }
    }
}
