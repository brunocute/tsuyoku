@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.tsuyoku.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Oriented transitions (item 8): a screen grows out of the thing you tapped (the cog, a card, the
 * Start button) and shrinks back into it on Back, including the predictive back gesture, which
 * scrubs the same transition. Only the element actually tapped is matched ([SharedOrigin]), so a
 * card on a hidden tab never pulls a screen in from off screen. With "remove animations" on,
 * nothing grows: screens fade.
 */
object SharedKeys {
    const val SETTINGS = "settings"
    const val TIMETABLE = "timetable"
    const val CALORIES = "calories"
    const val CAMERA = "camera"
}

/** Which element opened the screen on top, set just before navigating (null: no growing). */
@Stable
class SharedOrigin {
    var key by mutableStateOf<String?>(null)
}

val LocalSharedScope = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalNavScope = compositionLocalOf<AnimatedVisibilityScope?> { null }
val LocalSharedOrigin = staticCompositionLocalOf { SharedOrigin() }

/** Spring for the bounds: quick, no overshoot, smooth at any refresh rate, interruptible. */
private val Bounds = BoundsTransform { _: Rect, _: Rect -> spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f, visibilityThreshold = Rect(0.5f, 0.5f, 0.5f, 0.5f)) }

/**
 * The element a screen grows from. Always tagged; it only animates when [SharedOrigin] says it
 * was the one tapped and the screen on top carries the same key.
 */
@Composable
fun Modifier.sharedSource(key: String, shape: Shape = RoundedCornerShape(24.dp)): Modifier = shared(key, shape, always = true)

/** The screen side: matched only when it was opened from [key]. */
@Composable
fun Modifier.sharedScreen(key: String): Modifier = shared(key, RoundedCornerShape(0.dp), always = false)

@Composable
private fun Modifier.shared(key: String, shape: Shape, always: Boolean): Modifier {
    val scope = LocalSharedScope.current ?: return this
    val nav = LocalNavScope.current ?: return this
    if (rememberReduceMotion()) return this
    if (!always && LocalSharedOrigin.current.key != key) return this
    return with(scope) {
        this@shared.sharedBounds(
            rememberSharedContentState(key),
            nav,
            boundsTransform = Bounds,
            resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(),
            clipInOverlayDuringTransition = OverlayClip(shape),
        )
    }
}
