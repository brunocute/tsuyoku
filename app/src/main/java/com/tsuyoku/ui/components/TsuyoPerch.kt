package com.tsuyoku.ui.components

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView

/** A place Tsuyo can sit: the top edge of a box, button, slider or chip, in root pixels. */
data class Perch(val bounds: Rect, /** Sit in the middle (the bottle's cap), not near an end. */ val center: Boolean = false)

/** The perches on the tab on screen. MainScreen provides one; nothing registers anywhere else. */
class PerchHost(val view: View) {
    val perches = mutableStateMapOf<Any, Perch>()
}

val LocalPerchHost = staticCompositionLocalOf<PerchHost?> { null }

/**
 * Marks this element as somewhere Tsuyo may rest (its top edge). Only on the main tabs, only on
 * the tab on screen, and never inside dialogs or sheets (another window). Clipped bounds, so a
 * box scrolled half out of view only offers the part that shows.
 */
@Composable
fun Modifier.tsuyoPerch(center: Boolean = false): Modifier {
    val host = LocalPerchHost.current ?: return this
    if (!com.tsuyoku.ui.main.LocalTabVisible.current || LocalView.current !== host.view) return this
    val key = remember { Any() }
    DisposableEffect(key) { onDispose { host.perches.remove(key) } }
    return this.onGloballyPositioned { c ->
        val b = c.boundsInRoot()
        if (b.width > 0f && b.height > 0f) host.perches[key] = Perch(b, center) else host.perches.remove(key)
    }
}

/** Picking perches: plain rules, tested. */
object Perches {
    /** Can Tsuyo ([w] x [h] px) sit on [p], fully on screen ([screen]) and clear of the tab bar (top at [barTop])? */
    fun fits(p: Perch, w: Float, h: Float, screen: Rect, barTop: Float, minTop: Float): Boolean {
        val b = p.bounds
        return b.width >= w * 1.2f && b.top - h >= minTop && b.top <= barTop - 4f && b.left >= screen.left - 1f && b.right <= screen.right + 1f
    }

    /** Where his top-left goes on [p]: feet on its top edge, near one end (or the middle). */
    fun seat(p: Perch, w: Float, h: Float, leftEnd: Boolean, margin: Float): androidx.compose.ui.geometry.Offset {
        val b = p.bounds
        val x = when {
            p.center -> b.center.x - w / 2
            leftEnd -> b.left + margin
            else -> b.right - margin - w
        }
        return androidx.compose.ui.geometry.Offset(x, b.top - h + h * 0.04f)
    }
}
