package com.tsuyoku.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Item 28: a blur only for numbers driven by a slider, only while it's dragged or tapped. The
 * strength follows how fast the value changes: slow drags stay sharp, it ramps up smoothly, never
 * past [MAX_DP], and eases back to sharp over [SETTLE_MS] once the finger slows or lifts.
 */
object DragBlurMath {
    const val MAX_DP = 4f
    const val SETTLE_MS = 200
    /** Up to this many value steps a second stays sharp. */
    const val SHARP_UNTIL = 6f
    /** Full (subtle) blur from this many steps a second. */
    const val FULL_AT = 24f
    /** No new value for this long means the finger has slowed or stopped. */
    const val QUIET_MS = 90L

    /** Blur fraction 0..1 for a value changing [stepsPerSecond] times a second. */
    fun strength(stepsPerSecond: Float): Float = ((stepsPerSecond - SHARP_UNTIL) / (FULL_AT - SHARP_UNTIL)).coerceIn(0f, 1f)

    /** Smoothed rate: one fast pair of steps doesn't jump straight to full blur. */
    fun smoothRate(previous: Float, intervalMs: Long): Float {
        val instant = 1000f / intervalMs.coerceAtLeast(1L)
        return previous * 0.6f + instant * 0.4f
    }
}

fun Modifier.dragBlur(value: Any, dragging: Boolean): Modifier = composed {
    val reduce = rememberReduceMotion()
    val amount = remember { Animatable(0f) }
    val last = remember { longArrayOf(0L) }
    val rate = remember { floatArrayOf(0f) }
    LaunchedEffect(value) {
        val now = SystemClock.uptimeMillis()
        val interval = if (last[0] == 0L) Long.MAX_VALUE / 2 else now - last[0]
        last[0] = now
        rate[0] = DragBlurMath.smoothRate(rate[0], interval)
        if (reduce || !dragging) return@LaunchedEffect
        amount.animateTo(DragBlurMath.strength(rate[0]), tween(120, easing = LinearOutSlowInEasing))
        delay(DragBlurMath.QUIET_MS)
        rate[0] = 0f
        amount.animateTo(0f, tween(DragBlurMath.SETTLE_MS, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(dragging) {
        if (!dragging) { rate[0] = 0f; amount.animateTo(0f, tween(DragBlurMath.SETTLE_MS, easing = FastOutSlowInEasing)) }
    }
    val r = amount.value * DragBlurMath.MAX_DP
    if (r > 0.05f) this.blur(r.dp, BlurredEdgeTreatment.Unbounded) else this
}
