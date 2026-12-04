package com.tsuyoku.data

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/**
 * One exercise's goal (item 31, Goals tab). [canDo]: good-form reps (or seconds) you can do now,
 * never a test to failure. [goal]: what you're working toward. [canDoWhy]: why [canDo] last
 * changed, shown under it.
 */
@Serializable
data class ExerciseGoal(
    val type: ExerciseType,
    val canDo: Int,
    val goal: Int,
    val canDoWhy: String? = null,
)

/**
 * One finished camera workout, as the coach learns from it: each set's target and what you did,
 * whether "+2" was used and whether you stopped early. Stays on the phone.
 */
@Serializable
data class GoalResult(
    val type: ExerciseType,
    val epochDay: Long,
    val atMs: Long,
    val targets: List<Int>,
    val done: List<Int>,
    val plusUsed: Boolean = false,
) {
    /** A set ended under its target ("I'm done", Finish, or End). */
    val stoppedEarly: Boolean get() = done.indices.any { done[it] < (targets.getOrNull(it) ?: 0) }
    /** Every set reached its target. */
    val allHit: Boolean get() = done.isNotEmpty() && done.indices.all { done[it] >= (targets.getOrNull(it) ?: Int.MAX_VALUE) }
}

/**
 * Everything the Goals tab and coach save (item 31). Kept in goals.json, which is never in the
 * cloud backup, logs, analytics or any network request.
 */
@Serializable
data class GoalLog(
    val goals: List<ExerciseGoal> = emptyList(),
    val results: List<GoalResult> = emptyList(),
) {
    fun goalFor(type: ExerciseType): ExerciseGoal? = goals.firstOrNull { it.type == type }
    fun latest(type: ExerciseType): GoalResult? = results.filter { it.type == type }.maxByOrNull { it.atMs }
}

class GoalRepository(private val store: JsonStore<GoalLog>) {
    val log: StateFlow<GoalLog> = store.data
    val value: GoalLog get() = store.value

    suspend fun setGoal(g: ExerciseGoal) = store.update { l -> l.copy(goals = l.goals.filter { it.type != g.type } + g) }

    suspend fun removeGoal(type: ExerciseType) = store.update { l -> l.copy(goals = l.goals.filter { it.type != type }) }

    /** Records a finished workout and lets the goal learn from it (keeps the last 200). */
    suspend fun record(r: GoalResult, learnedCanDo: ExerciseGoal?) = store.update { l ->
        val goals = if (learnedCanDo == null) l.goals else l.goals.filter { it.type != learnedCanDo.type } + learnedCanDo
        l.copy(goals = goals, results = (l.results + r).sortedBy { it.atMs }.takeLast(200))
    }

    /** "Delete my goal data" in Settings. */
    suspend fun clear() = store.update { GoalLog() }
}
