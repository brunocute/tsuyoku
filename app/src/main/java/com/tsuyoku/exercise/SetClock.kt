package com.tsuyoku.exercise

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Strictness
import com.tsuyoku.data.WorkoutSession

/**
 * When the set in progress began, and turning it into a [WorkoutSession] when it ends.
 *
 * A set starts when its first rep began (not when that rep was counted), or when a recording
 * started, whichever came first. Not thread-safe: used from the tracker thread only.
 */
class SetClock {
    private var startedAtMs: Long? = null

    fun onRep(nowMs: Long, repDurationMs: Long) {
        if (startedAtMs == null) startedAtMs = nowMs - repDurationMs.coerceAtLeast(0)
    }

    fun onRecordingStarted(nowMs: Long) {
        if (startedAtMs == null) startedAtMs = nowMs
    }

    /** Ends the set. Returns the session to save, or null when there is nothing worth saving. */
    fun finish(type: ExerciseType, reps: Int, recording: String?, nowMs: Long, strictness: Strictness? = null): WorkoutSession? {
        val start = startedAtMs
        startedAtMs = null
        if (reps <= 0 && recording == null) return null
        return WorkoutSession(type = type, startedAtMs = start ?: nowMs, endedAtMs = nowMs, reps = reps, recording = recording, strictness = strictness)
    }
}
