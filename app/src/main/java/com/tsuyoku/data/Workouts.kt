package com.tsuyoku.data

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@Serializable
enum class ExerciseType(val label: String, val singular: String) {
    PUSH_UP("Push-ups", "push-up"),
    PULL_UP("Pull-ups", "pull-up"),
    MUSCLE_UP("Muscle-ups", "muscle-up"),
}

/** One set counted by the camera. */
@Serializable
data class WorkoutSession(
    val id: String = UUID.randomUUID().toString(),
    val type: ExerciseType,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val reps: Int,
    /** File name of a replayable recording of this set, if one was made. */
    val recording: String? = null,
)

@Serializable
data class WorkoutLog(val sessions: List<WorkoutSession> = emptyList())

class WorkoutRepository(private val store: JsonStore<WorkoutLog>) {
    val log: StateFlow<WorkoutLog> = store.data

    suspend fun add(session: WorkoutSession) {
        if (session.reps <= 0 && session.recording == null) return
        store.update { it.copy(sessions = it.sessions + session) }
    }

    suspend fun delete(id: String) {
        store.update { log -> log.copy(sessions = log.sessions.filterNot { it.id == id }) }
    }
}

/** Pure summaries over the workout log, shared by home, history and the trainer. */
object WorkoutStats {
    fun localDate(ms: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun repsOn(sessions: List<WorkoutSession>, type: ExerciseType, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()) =
        sessions.filter { it.type == type && localDate(it.startedAtMs, zone) == day }.sumOf { it.reps }

    fun bestSet(sessions: List<WorkoutSession>, type: ExerciseType): Int =
        sessions.filter { it.type == type }.maxOfOrNull { it.reps } ?: 0

    fun totalReps(sessions: List<WorkoutSession>, type: ExerciseType): Int =
        sessions.filter { it.type == type }.sumOf { it.reps }

    /** Consecutive days with at least one activity, ending today (or yesterday, if today is empty). */
    fun streakDays(activeDays: Set<LocalDate>, today: LocalDate): Int {
        var day = if (today in activeDays) today else today.minusDays(1)
        var streak = 0
        while (day in activeDays) {
            streak++
            day = day.minusDays(1)
        }
        return streak
    }

    /** Sessions grouped by local day, newest day first, newest session first within a day. */
    fun byDay(sessions: List<WorkoutSession>, zone: ZoneId = ZoneId.systemDefault()): List<Pair<LocalDate, List<WorkoutSession>>> =
        sessions.sortedByDescending { it.startedAtMs }
            .groupBy { localDate(it.startedAtMs, zone) }
            .toList()
}
