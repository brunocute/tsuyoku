package com.tsuyoku.exercise

import com.tsuyoku.data.ExerciseType

/** A 0..max bar in the debug panel: fill = smoothed value, tick = raw value, markers = thresholds. */
data class Gauge(
    val value: Double?,
    val raw: Double?,
    val max: Double,
    val markers: List<Double>,
    val tone: Tone,
)

sealed interface TrackerEvent {
    /** [repDurationMs] is how long the rep took, top to top (0 when the tracker doesn't know). */
    data class Counted(val count: Int, val message: String, val repDurationMs: Long = 0) : TrackerEvent
    /** [rejected] marks an attempt that was seen but didn't count, e.g. a rep that wasn't deep enough. */
    data class Feedback(val message: String, val rejected: Boolean = false, val ready: Boolean = false) : TrackerEvent

    companion object {
        /** The start position was held: counting is armed. Shown, spoken and chimed. */
        fun ready(message: String = "Ready") = Feedback(message, ready = true)
    }
}

/** What the camera screen shows after each frame. */
data class TrackerUpdate(
    val count: Int,
    val phaseLabel: String,
    val phaseTone: Tone,
    val status: String,
    val event: TrackerEvent? = null,
    val highlight: Highlight? = null,
    val gauge: Gauge? = null,
    val debugLines: List<String> = emptyList(),
    /**
     * While waiting for the start position: how far through the one-second hold (0..1). Null
     * once counting is armed. The screen shows the body outline and a hold ring while non-null.
     */
    val startProgress: Float? = null,
    /** One line for `adb logcat -s ExerciseTrace` when tuning. */
    val trace: String = "",
)

/**
 * Turns pose frames into rep counts for one exercise. Called only from the analysis thread,
 * so implementations don't need to be thread-safe.
 */
interface ExerciseTracker {
    val type: ExerciseType
    /** Shown before the first frame: where to put the phone. */
    val setupHint: String
    /** Shown on the screen when the tracker isn't fully reliable yet. */
    val betaNote: String? get() = null
    val count: Int

    fun onFrame(frame: PoseFrame): TrackerUpdate

    /** Clears the count and all tracking state. */
    fun reset()

    /** Arms counting without the one-second start hold (auto-detect already watched the person exercise). */
    fun skipStartHold() = Unit

    /** Drops any half-finished rep (e.g. after switching camera) but keeps the count. */
    fun resetTracking()
}
