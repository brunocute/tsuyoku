package com.tsuyoku.pushup

import com.tsuyoku.data.Strictness
import kotlin.math.exp
import kotlin.math.min

data class PushUpConfig(
    /**
     * Smoothed elbow angle at or above this means the top of the rep. Measured lockout on a real
     * phone read 145-165 deg, and slightly soft elbows should still count, hence 140.
     */
    val upThresholdDeg: Double = 140.0,
    /** Smoothed elbow angle at or below this means the rep was deep enough (bottom of the rep). */
    val downThresholdDeg: Double = 90.0,
    /** Time constant of the exponential smoothing. Larger = smoother but laggier. */
    val smoothingTimeConstantMs: Double = 80.0,
    /** Consecutive smoothed frames past a threshold before a phase change is accepted. */
    val framesToConfirm: Int = 2,
    /** Without a usable angle for this long, the in-progress rep is discarded. */
    val maxTrackingGapMs: Long = 1_500,
    /** Top→bottom→top faster than this is treated as noise, not a rep. */
    val minRepDurationMs: Long = 300,
    /** Dipping this far below the up threshold without reaching the bottom reports a shallow rep. */
    val shallowRepDipDeg: Double = 30.0,
) {
    init {
        require(downThresholdDeg < upThresholdDeg) { "down threshold must be below up threshold" }
        require(framesToConfirm >= 1)
    }

    companion object {
        /** Lockout / depth per strictness (NEXT.md). Standard is the default config, unchanged. */
        fun forLevel(level: Strictness): PushUpConfig = when (level) {
            Strictness.RELAXED -> PushUpConfig(upThresholdDeg = 135.0, downThresholdDeg = 100.0)
            Strictness.STANDARD -> PushUpConfig()
            Strictness.STRICT -> PushUpConfig(upThresholdDeg = 150.0, downThresholdDeg = 85.0)
        }
    }
}

enum class RepPhase {
    /** Tracking just started or was lost; waiting for locked-out arms before counting. */
    WAITING_FOR_TOP,
    /** Arms locked out (or descending but not yet deep enough). */
    UP,
    /** Reached full depth; waiting for lockout to complete the rep. */
    DOWN,
}

sealed interface RepEvent {
    data class Counted(val count: Int, val bottomAngleDeg: Double, val durationMs: Long) : RepEvent
    data class TooShallow(val bottomAngleDeg: Double) : RepEvent
    data object TrackingLost : RepEvent
}

/**
 * Median-of-3 (removes single-frame landmark glitches) followed by a time-based exponential
 * moving average (so smoothing behaves the same at 12 fps and 30 fps).
 */
class AngleSmoother(private val timeConstantMs: Double) {
    private val window = ArrayDeque<Double>(3)
    private var value: Double? = null
    private var lastTimestampMs: Long? = null

    fun add(sample: Double, timestampMs: Long): Double {
        window.addLast(sample)
        if (window.size > 3) window.removeFirst()
        val filtered = when (window.size) {
            1 -> window[0]
            2 -> (window[0] + window[1]) / 2
            else -> window.sorted()[1]
        }

        val previous = value
        val last = lastTimestampMs
        val next = if (previous == null || last == null) {
            filtered
        } else {
            val dt = (timestampMs - last).coerceAtLeast(1L).toDouble()
            val alpha = 1.0 - exp(-dt / timeConstantMs)
            previous + alpha * (filtered - previous)
        }
        value = next
        lastTimestampMs = timestampMs
        return next
    }

    fun reset() {
        window.clear()
        value = null
        lastTimestampMs = null
    }
}

/**
 * Counts full push-ups from a stream of elbow angles.
 *
 * A rep is counted only for the sequence: locked out (>= up threshold) → deep (<= down
 * threshold) → locked out again. The gap between the two thresholds is the hysteresis band,
 * so jitter around either threshold can't produce extra counts. Half reps (not deep enough,
 * or not locked out) never count.
 *
 * Not thread-safe: call from a single thread.
 */
class PushUpCounter(val config: PushUpConfig = PushUpConfig()) {
    var count: Int = 0
        private set
    var phase: RepPhase = RepPhase.WAITING_FOR_TOP
        private set
    var smoothedAngleDeg: Double? = null
        private set

    /** Lowest smoothed angle since arms were last locked out, while a rep is in progress. */
    val currentRepBottomDeg: Double?
        get() = minSinceTop.takeIf { phase != RepPhase.WAITING_FOR_TOP && it < config.upThresholdDeg }

    private val smoother = AngleSmoother(config.smoothingTimeConstantMs)
    private var upStreak = 0
    private var downStreak = 0
    private var lastValidMs: Long? = null
    private var lastTopMs = 0L
    private var minSinceTop = Double.MAX_VALUE

    /**
     * Feed one frame. [angleDeg] is null when the pose isn't usable this frame (person not
     * visible, wrong posture, low confidence). Returns an event when something notable happened.
     */
    fun update(angleDeg: Double?, timestampMs: Long): RepEvent? {
        val last = lastValidMs
        val gapExpired = last != null && timestampMs - last > config.maxTrackingGapMs

        if (angleDeg == null || !angleDeg.isFinite()) {
            if (gapExpired) return loseTracking()
            return null
        }

        var event: RepEvent? = if (gapExpired) loseTracking() else null
        lastValidMs = timestampMs

        val angle = smoother.add(angleDeg, timestampMs)
        smoothedAngleDeg = angle
        upStreak = if (angle >= config.upThresholdDeg) upStreak + 1 else 0
        downStreak = if (angle <= config.downThresholdDeg) downStreak + 1 else 0
        val atTop = upStreak >= config.framesToConfirm
        val atBottom = downStreak >= config.framesToConfirm

        when (phase) {
            RepPhase.WAITING_FOR_TOP -> if (atTop) enterTop(timestampMs, angle)

            RepPhase.UP -> if (atTop) {
                if (minSinceTop < config.upThresholdDeg - config.shallowRepDipDeg) {
                    event = RepEvent.TooShallow(minSinceTop)
                }
                enterTop(timestampMs, angle)
            } else {
                minSinceTop = min(minSinceTop, angle)
                if (atBottom) phase = RepPhase.DOWN
            }

            RepPhase.DOWN -> {
                minSinceTop = min(minSinceTop, angle)
                if (atTop) {
                    val duration = timestampMs - lastTopMs
                    if (duration >= config.minRepDurationMs) {
                        count++
                        event = RepEvent.Counted(count, minSinceTop, duration)
                    }
                    enterTop(timestampMs, angle)
                }
            }
        }
        return event
    }

    /** Resets after a long gap; only reports it when a rep was actually under way. */
    private fun loseTracking(): RepEvent? {
        val repInProgress = phase == RepPhase.DOWN || (phase == RepPhase.UP && minSinceTop < config.upThresholdDeg)
        resetTracking()
        return if (repInProgress) RepEvent.TrackingLost else null
    }

    /** Clears the count and all tracking state. */
    fun reset() {
        resetTracking()
        count = 0
    }

    /** Discards any in-progress rep and smoothing history but keeps the count. */
    fun resetTracking() {
        phase = RepPhase.WAITING_FOR_TOP
        smoother.reset()
        smoothedAngleDeg = null
        upStreak = 0
        downStreak = 0
        lastValidMs = null
        minSinceTop = Double.MAX_VALUE
    }

    private fun enterTop(timestampMs: Long, angle: Double) {
        phase = RepPhase.UP
        lastTopMs = timestampMs
        minSinceTop = angle
    }
}
