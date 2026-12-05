package com.tsuyoku.trainer

import com.tsuyoku.data.Ability
import com.tsuyoku.data.AppSettings
import com.tsuyoku.data.ExerciseGoal
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.GoalResult
import com.tsuyoku.data.Measure
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.data.WorkoutStats
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The next step for one exercise, with the reason shown under it. */
data class GoalStep(val type: ExerciseType, val sets: Int, val perSet: Int, val why: String, val change: Change, val last: Int?, val reached: Boolean = false)

/**
 * Goals and the trainer share one plan (item 31 + item 22). It learns on the phone from your
 * results: finishing every set, or using +2, raises the next target a little (at most about 10%,
 * at least one rep or five seconds); stopping early lowers it to what you managed. With no result
 * yet it falls back to the trainer's rules from your last sets, else a bit under what you can do
 * now. Under-18 caps still apply, and it never plans past your goal.
 */
object GoalCoach {
    fun step(type: ExerciseType): Int = if (type.measure == Measure.SECONDS) 5 else 1

    fun cap(type: ExerciseType, teen: Boolean): Int = when {
        !teen -> Int.MAX_VALUE
        type.measure == Measure.SECONDS -> Coach.TEEN_MAX_SECONDS
        else -> Coach.TEEN_MAX_REPS
    }

    /** A little more: at most about 10%, at least one step. */
    fun raise(type: ExerciseType, target: Int): Int = target + max(step(type), (target * 0.1).toInt())

    private fun unit(type: ExerciseType, n: Int) = if (type.measure == Measure.SECONDS) "$n s" else "$n"

    /** What you can do now, to start a goal: your best set in the last 30 days, else a gentle default. */
    fun initialCanDo(type: ExerciseType, s: AppSettings, sessions: List<WorkoutSession>, today: LocalDate, teen: Boolean): Int {
        if (s.abilities[type] == Ability.CANT_YET) return 0
        val recent = sessions.filter { it.type == type && it.reps > 0 && !WorkoutStats.localDate(it.startedAtMs).isBefore(today.minusDays(30)) }
        recent.maxOfOrNull { it.reps }?.let { return it }
        return if (type.measure == Measure.SECONDS) 20 else if (teen) 6 else 8
    }

    /** A first goal: about twice what you can do now (at least a few more), within teen caps. */
    fun initialGoal(type: ExerciseType, canDo: Int, teen: Boolean): Int {
        val g = max(canDo + 4 * step(type), canDo * 2)
        return min(g, if (teen) cap(type, true) * Coach.SETS else Int.MAX_VALUE)
    }

    fun plan(
        type: ExerciseType,
        goal: ExerciseGoal?,
        latest: GoalResult?,
        lastSets: List<Int>,
        feel: Feel,
        teen: Boolean,
    ): GoalStep {
        val c = cap(type, teen)
        val st = step(type)
        var why: String
        var v: Int
        var change: Change
        val last: Int? = latest?.targets?.firstOrNull() ?: lastSets.firstOrNull()
        when {
            latest != null && latest.stoppedEarly -> {
                val managed = latest.done.indices.filter { latest.done[it] < latest.targets.getOrElse(it) { 0 } }.minOf { latest.done[it] }
                v = max(st, managed)
                change = Change.DOWN_AFTER_HARD_SET
                why = if (managed <= 0) "Last time didn't get going, so this starts small."
                else "You stopped at ${unit(type, managed)} last time, so this starts there."
            }
            latest != null && (latest.allHit || latest.plusUsed) -> {
                val base = latest.targets.firstOrNull() ?: st
                v = raise(type, base)
                change = Change.UP
                why = if (latest.plusUsed) "You asked for more last time, so a little more: ${unit(type, base)} to ${unit(type, v)}."
                else "You finished every set last time, so a little more: ${unit(type, base)} to ${unit(type, v)}."
            }
            latest != null -> {
                v = max(st, latest.targets.firstOrNull() ?: st)
                change = Change.SAME
                why = "Same as last time. Make every rep clean."
            }
            lastSets.isNotEmpty() -> {
                val item = Coach.item(type, lastSets, Feel.NORMAL, teen)
                v = item.perSet
                change = item.change
                why = when (item.change) {
                    Change.UP -> "You hit all your sets last time, so a little more."
                    Change.DOWN_AFTER_HARD_SET -> "Your last set was hard, so a bit less."
                    else -> "Based on your last sets."
                }
            }
            goal != null && goal.canDo > 0 -> {
                v = max(st, (goal.canDo * 0.75).roundToInt())
                change = Change.FIRST
                why = "A bit under your ${unit(type, goal.canDo)}, so every rep stays clean."
            }
            else -> {
                v = if (type.measure == Measure.SECONDS) 20 else if (teen) 6 else 8
                change = Change.FIRST
                why = "A comfortable start. Clean form first."
            }
        }
        if (feel == Feel.TIRED) { v = max(st, (v * 0.7).roundToInt()); change = Change.EASIER_TIRED; why = "Easy one today: fewer, cleaner reps." }
        var reached = false
        if (goal != null && goal.goal > 0 && v >= goal.goal) { v = goal.goal; reached = true; why = "This is your goal. Do it with clean form and set a new one." }
        if (v > c) { v = c; change = Change.CAPPED; why = "Holding here for now: steady is good." }
        return GoalStep(type, Coach.SETS, v, why, change, last, reached)
    }

    /** [Coach.afterBreak] for a goal step, so the Goals tab and the trainer show one plan. */
    fun afterBreak(s: GoalStep, daysOff: Long?): GoalStep {
        val i = Coach.afterBreak(CoachItem(s.type, s.sets, s.perSet, s.change, s.last), daysOff)
        if (i.change != Change.BACK_AFTER_BREAK) return s
        return s.copy(perSet = i.perSet, change = i.change, reached = false, why = "Welcome back after $daysOff days off: easing in under last time.")
    }

    /**
     * What you can do now, learned from a finished workout: a set done in full with good form
     * that beats it raises it (never from a set you stopped early or a test to failure).
     */
    fun learnCanDo(goal: ExerciseGoal?, r: GoalResult, dateText: String): ExerciseGoal? {
        val g = goal ?: return null
        val best = r.done.indices.filter { r.done[it] >= r.targets.getOrElse(it) { Int.MAX_VALUE } }.maxOfOrNull { r.done[it] } ?: return null
        if (best <= g.canDo) return null
        return g.copy(canDo = best, canDoWhy = "From your full sets on $dateText.")
    }

    /** Progress toward the goal, 0..1. */
    fun progress(g: ExerciseGoal): Float = if (g.goal <= 0) 0f else (g.canDo.toFloat() / g.goal).coerceIn(0f, 1f)
}
