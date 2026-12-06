package com.tsuyoku.exercise

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Measure
import kotlin.math.roundToInt

/** How a set felt, if the user said. */
enum class SetEffort { EASY, NORMAL, HARD }

/**
 * NEXT2 5: the break between sets. A plain formula that works with AI off; the AI may only add a
 * suggestion on top, which the user accepts or not.
 * - Base: easy bodyweight 45 s, push 60, pull 75, legs 60 to 75, holds 50 (dead hang 60).
 * - +10 s per rep above 12. +15 s near failure (below target, reps slowing, or felt really hard). −10 s if easy.
 * - Clamp 30 to 120 s (150 s for pull-ups, dips and muscle-ups at max effort), round to 5 s.
 * - Then the user's own change for this exercise and the age minimum.
 */
object AutoRest {
    const val MIN = 30
    const val MAX = 120
    const val MAX_PULL = 150

    fun base(t: ExerciseType): Int = when (t) {
        ExerciseType.JUMPING_JACK, ExerciseType.HIGH_KNEES, ExerciseType.SIT_UP, ExerciseType.GLUTE_BRIDGE -> 45
        ExerciseType.PUSH_UP, ExerciseType.SQUAT -> 60
        ExerciseType.PULL_UP, ExerciseType.DIP, ExerciseType.MUSCLE_UP, ExerciseType.LUNGE -> 75
        ExerciseType.PLANK, ExerciseType.WALL_SIT -> 50
        ExerciseType.DEAD_HANG -> 60
        else -> 60
    }

    /** Below target, or the last rep took at least 1.5 times as long as the first ones. */
    fun nearFailure(reps: Int, target: Int, repMs: List<Long>): Boolean {
        if (reps < target) return true
        if (repMs.size < 4) return false
        val early = repMs.take(3).sorted()[1].coerceAtLeast(1)
        return repMs.last() >= early * 1.5
    }

    fun seconds(
        t: ExerciseType, reps: Int, target: Int, repMs: List<Long> = emptyList(),
        effort: SetEffort = SetEffort.NORMAL, adjust: Int = 0, minRest: Int = MIN,
    ): Int {
        val hold = t.measure == Measure.SECONDS
        var s = base(t)
        if (!hold && reps > 12) s += 10 * (reps - 12)
        val failing = effort == SetEffort.HARD || nearFailure(reps, target, if (hold) emptyList() else repMs)
        if (failing) s += 15
        if (effort == SetEffort.EASY) s -= 10
        val pull = t == ExerciseType.PULL_UP || t == ExerciseType.DIP || t == ExerciseType.MUSCLE_UP
        val top = if (pull && failing) MAX_PULL else MAX
        s = round5(s.coerceIn(MIN, top))
        s = round5((s + adjust).coerceIn(MIN, top))
        return maxOf(s, round5(minRest))
    }

    fun label(sec: Int) = "Rest $sec s (auto)"

    private fun round5(s: Int) = ((s / 5.0).roundToInt() * 5)
}
