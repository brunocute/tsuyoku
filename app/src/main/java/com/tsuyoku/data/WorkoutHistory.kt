package com.tsuyoku.data

import kotlin.math.abs
import kotlin.math.roundToInt

/** A past workout of one exercise: its sets grouped (sets less than [WorkoutHistory.GAP_MS] apart). */
data class PastWorkout(val startMs: Long, val endMs: Long, val reps: Int, val sets: Int, val bestSet: Int, val verifiedReps: Int = reps) {
    val durationMs: Long get() = endMs - startMs
}

/** Time and improvement against your earlier workouts, from the sets saved on this phone. */
object WorkoutHistory {
    const val GAP_MS = 20 * 60_000L

    /** [depthKey]: only sets counted at that depth (Part 1e), so comparisons stay fair. */
    fun workouts(sessions: List<WorkoutSession>, type: ExerciseType, depthKey: String? = null): List<PastWorkout> {
        val out = ArrayList<PastWorkout>()
        var group = ArrayList<WorkoutSession>()
        fun close() {
            if (group.isNotEmpty()) out += PastWorkout(group.first().startedAtMs, group.maxOf { it.endedAtMs }, group.sumOf { it.reps }, group.size, group.maxOf { it.verifiedReps }, group.sumOf { it.verifiedReps })
            group = ArrayList()
        }
        for (s in sessions.filter { it.type == type && it.reps > 0 && (depthKey == null || RepDepths.key(it) == depthKey) }.sortedBy { it.startedAtMs }) {
            if (group.isNotEmpty() && s.startedAtMs - group.maxOf { it.endedAtMs } > GAP_MS) close()
            group += s
        }
        close()
        return out
    }

    /** Workouts that finished before [startMs] (so today's sets don't compare with themselves). */
    fun before(sessions: List<WorkoutSession>, type: ExerciseType, startMs: Long, depthKey: String? = null): List<PastWorkout> =
        workouts(sessions.filter { it.endedAtMs < startMs }, type, depthKey)

    /**
     * Lines for the summary: last time, the change in reps (or seconds), the change in time per
     * rep, and a new best. Empty for a first workout.
     */
    fun compare(
        reps: Int, durationMs: Long, past: List<PastWorkout>, seconds: Boolean,
        against: PastWorkout? = past.lastOrNull(), whenText: String = "last time",
        /** This workout's reps without added or estimated ones (Part 1d): only these can set a best. */
        verified: Int = reps,
    ): List<String> {
        val last = against ?: return listOf("Your first one: next time you'll see how you improved.")
        val unit = if (seconds) "s" else " reps"
        val lines = ArrayList<String>()
        val d = reps - last.reps
        lines += when {
            d > 0 -> "+$d$unit on $whenText (${last.reps}$unit)"
            d < 0 -> "${-d}$unit fewer than $whenText (${last.reps}$unit)"
            else -> "Same as $whenText (${last.reps}$unit)"
        }
        if (!seconds && reps > 0 && last.reps > 0 && durationMs > 0 && last.durationMs > 0) {
            val now = durationMs / 1000.0 / reps
            val then = last.durationMs / 1000.0 / last.reps
            val diff = ((then - now) * 10).roundToInt() / 10.0
            lines += when {
                abs(diff) < 0.1 -> "Same pace: ${fmt(now)} s per rep"
                diff > 0 -> "${fmt(now)} s per rep, ${fmt(diff)} s quicker"
                else -> "${fmt(now)} s per rep, ${fmt(-diff)} s slower"
            }
        }
        if (past.size >= 2 && verified > past.maxOf { it.verifiedReps }) lines += "Your best ever (was ${past.maxOf { it.verifiedReps }}$unit)"
        return lines
    }

    private fun fmt(v: Double) = if (v >= 10) v.roundToInt().toString() else ((v * 10).roundToInt() / 10.0).toString()
}
