package com.tsuyoku.data

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** Ticked progression steps (muscle-up checklist) and trainer settings, persisted together. */
@Serializable
data class ProgressState(
    val completedSteps: Set<String> = emptySet(),
    val trainer: TrainerSettings = TrainerSettings(),
)

@Serializable
data class TrainerSettings(
    /** Null until the user has set up a plan. */
    val startedOnEpochDay: Long? = null,
    val pushUpMax: Int = 10,
    val pullUpMax: Int = 3,
    val daysPerWeek: Int = 3,
    /** Epoch days on which the planned workout was marked done. */
    val completedDays: Set<Long> = emptySet(),
)

class ProgressRepository(private val store: JsonStore<ProgressState>) {
    val state: StateFlow<ProgressState> = store.data

    suspend fun setStep(id: String, done: Boolean) {
        store.update { it.copy(completedSteps = if (done) it.completedSteps + id else it.completedSteps - id) }
    }

    /** "Delete my goal data" (item 31): the old trainer's numbers and ticked days. */
    suspend fun clearTrainer() = store.update { it.copy(trainer = TrainerSettings()) }

    suspend fun updateTrainer(transform: (TrainerSettings) -> TrainerSettings) {
        store.update { it.copy(trainer = transform(it.trainer)) }
    }
}
