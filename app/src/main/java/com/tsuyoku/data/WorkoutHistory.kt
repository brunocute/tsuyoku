package com.tsuyoku.data

import kotlin.math.abs
import kotlin.math.roundToInt

/** A past workout of one exercise: its sets grouped (sets less than [WorkoutHistory.GAP_MS] apart). */
data class PastWorkout(val startMs: Long, val endMs: Long, val reps: Int, val sets: Int, val bestSet: Int) {
    val durationMs: Long get() = endMs - startMs
}

/** Time and improvement against your earlier workouts, from the sets saved on this phone. */
object WorkoutHistory {
    const val GAP_MS = 20 * 60_000L

    fun workouts(sessions: List<WorkoutSession>, type: ExerciseType): List<PastWorkout> {
        val out = ArrayList<PastWorkout>()
        var group = ArrayList<WorkoutSession>()
        fun close() {
            if (group.isNotEmpty()) out += PastWorkout(group.first().startedAtMs, group.maxOf { it.endedAtMs }, group.sumOf { it.reps }, group.size, group.maxOf { it.reps })
            group = ArrayList()
        }
        for (s in sessions.filter { it.type == type && it.reps > 0 }.sortedBy { it.startedAtMs }) {
            if (group.isNotEmpty() && s.startedAtMs - group.maxOf { it.endedAtMs } > GAP_MS) close()
            group += s
        }
        close()
        return out
    }

    /** Workouts that finished before [startMs] (so today's sets don't compare with themselves). */
    fun before(sessions: List<WorkoutSession>, type: ExerciseType, startMs: Long): List<PastWorkout> =
        workouts(sessions.filter { it.endedAtMs < startMs }, type)

    /**
     * Lines for the summary: last time, the change in reps (or seconds), the change in time per
     * rep, and a new best. Empty for a first workout.
     */
    fun compare(
        reps: Int, durationMs: Long, past: List<PastWorkout>, seconds: Boolean,
        against: PastWorkout? = past.lastOrNull(), whenText: String = "last time",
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
        if (past.size >= 2 && reps > past.maxOf { it.reps }) lines += "Your best ever (was ${past.maxOf { it.reps }}$unit)"
        return lines
    }

    private fun fmt(v: Double) = if (v >= 10) v.roundToInt().toString() else ((v * 10).roundToInt() / 10.0).toString()
}
