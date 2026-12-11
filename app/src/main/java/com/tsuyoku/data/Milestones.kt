package com.tsuyoku.data

import java.time.LocalDate
import java.time.ZoneId

/** The firsts worth remembering ("First pull-up"), read from the workout log; nothing is stored. */
object Milestones {
    data class Milestone(val title: String, val day: LocalDate)

    /** Single-set sizes that get a milestone after the first one. */
    private val steps = mapOf(
        ExerciseType.PUSH_UP to listOf(10, 25, 50),
        ExerciseType.PULL_UP to listOf(5, 10),
        ExerciseType.SQUAT to listOf(25, 50),
    )
    private val firsts = listOf(ExerciseType.PUSH_UP, ExerciseType.PULL_UP, ExerciseType.DIP, ExerciseType.MUSCLE_UP)

    /**
     * Reached milestones, newest first. Like badges, only reps that can be trusted count: not reps
     * added after a set, and not a beta counter's own camera count.
     */
    fun reached(sessions: List<WorkoutSession>, zone: ZoneId = ZoneId.systemDefault()): List<Milestone> {
        val trusted = sessions.filterNot { it.type in Badges.BETA_COUNTERS && !it.byHand }
            .sortedBy { it.startedAtMs }
        fun first(type: ExerciseType, reps: Int) = trusted.firstOrNull { it.type == type && it.verifiedReps >= reps }
            ?.let { WorkoutStats.localDate(it.startedAtMs, zone) }
        val out = mutableListOf<Milestone>()
        for (t in firsts) first(t, 1)?.let { out += Milestone("First ${t.singular}", it) }
        for ((t, sizes) in steps) for (n in sizes) first(t, n)?.let { out += Milestone("First set of $n ${t.unitPlural}", it) }
        return out.sortedByDescending { it.day }
    }
}
