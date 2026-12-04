package com.tsuyoku.ui.components

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View

/** The app's whole haptic vocabulary (FIXES.md item 8). */
enum class HapticKind {
    /** Selection: tabs settling, wheel steps, chips, toggles. */
    TICK,
    /** Buttons, adding water. */
    TAP,
    /** Rep counted, goal met, activity saved. */
    SUCCESS,
    /** Rejected rep, destructive confirm, rest over. */
    WARNING,
    /** A medal landing. Used rarely. */
    HEAVY,
}

/**
 * Keeps haptics from doubling up or buzzing constantly: the same kind within its gap is
 * dropped, and anything within 25 ms of the last buzz is dropped too (two calls for one tap).
 */
class HapticGate(private val now: () -> Long = { SystemClock.uptimeMillis() }) {
    private val last = LongArray(HapticKind.entries.size) { Long.MIN_VALUE / 2 }
    private var lastAny = Long.MIN_VALUE / 2

    fun allow(kind: HapticKind): Boolean {
        val t = now()
        if (t - lastAny < 25) return false
        if (t - last[kind.ordinal] < gapMs(kind)) return false
        last[kind.ordinal] = t
        lastAny = t
        return true
    }

    companion object {
        fun gapMs(kind: HapticKind): Long = when (kind) {
            HapticKind.TICK -> 40
            HapticKind.TAP -> 60
            HapticKind.SUCCESS -> 120
            HapticKind.WARNING -> 250
            HapticKind.HEAVY -> 400
        }
    }
}

/**
 * Short predefined vibrations. [enabled] follows the Settings > Feel > Haptics switch; the
 * phone's overall vibration intensity still applies.
 */
object Haptics {
    @Volatile var enabled: Boolean = true
    private val gate = HapticGate()

    fun play(view: View, kind: HapticKind) {
        if (!enabled || !gate.allow(kind)) return
        // The vibrator directly, so the app's own switch decides. View haptics are silenced when
        // the phone's "touch vibration" is off (it was on the Nord 5), which made them seem broken.
        val vib = view.context.getSystemService(android.os.Vibrator::class.java)
        if (Build.VERSION.SDK_INT >= 29 && vib?.hasVibrator() == true) {
            runCatching { vib.vibrate(android.os.VibrationEffect.createPredefined(effect(kind))) }
                .onFailure { view.performHapticFeedback(constant(kind)) }
        } else {
            view.performHapticFeedback(constant(kind))
        }
    }

    private fun effect(kind: HapticKind): Int = when (kind) {
        HapticKind.TICK -> android.os.VibrationEffect.EFFECT_TICK
        HapticKind.TAP -> android.os.VibrationEffect.EFFECT_CLICK
        HapticKind.SUCCESS -> android.os.VibrationEffect.EFFECT_HEAVY_CLICK
        HapticKind.WARNING -> android.os.VibrationEffect.EFFECT_DOUBLE_CLICK
        HapticKind.HEAVY -> android.os.VibrationEffect.EFFECT_HEAVY_CLICK
    }

    fun constant(kind: HapticKind): Int = when (kind) {
        HapticKind.TICK -> HapticFeedbackConstants.CLOCK_TICK
        HapticKind.TAP -> HapticFeedbackConstants.KEYBOARD_TAP
        HapticKind.SUCCESS -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        HapticKind.WARNING -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        HapticKind.HEAVY -> HapticFeedbackConstants.LONG_PRESS
    }

    fun tick(view: View) = play(view, HapticKind.TICK)
    fun tap(view: View) = play(view, HapticKind.TAP)
    fun success(view: View) = play(view, HapticKind.SUCCESS)
    fun warning(view: View) = play(view, HapticKind.WARNING)
    fun heavy(view: View) = play(view, HapticKind.HEAVY)

    /** Older names, kept so call sites read the same. */
    fun confirm(view: View) = success(view)
    fun reject(view: View) = warning(view)
}
