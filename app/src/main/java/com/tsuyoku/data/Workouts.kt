package com.tsuyoku.data

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Every workout the app knows. The first three are counted by the camera; the rest are logged
 * by hand. Saved as the enum name, so older files (which only have the first three) still load.
 */
@Serializable
enum class ExerciseType(
    val label: String,
    val singular: String,
    /** Short name for the Workout tab's chips. */
    val chip: String,
    /** Name on the setup grid and the change-workout sheet. */
    val pickerLabel: String,
    /** True when the camera counts it; false when it's logged by hand. */
    val camera: Boolean,
    /** Daily goal until the user sets one (or the trainer plans one). */
    val defaultGoal: Int,
    /** Measured in seconds rather than reps (plank). */
    val seconds: Boolean = false,
) {
    PUSH_UP("Push-ups", "push-up", "Push-ups", "Push-ups", camera = true, defaultGoal = 50),
    PULL_UP("Pull-ups", "pull-up", "Pull-ups", "Pull-ups", camera = true, defaultGoal = 15),
    MUSCLE_UP("Muscle-ups", "muscle-up", "Muscle β", "Muscle-ups (beta)", camera = true, defaultGoal = 5),
    SQUAT("Squats", "squat", "Squats", "Squats", camera = false, defaultGoal = 60),
    SIT_UP("Sit-ups", "sit-up", "Sit-ups", "Sit-ups", camera = false, defaultGoal = 40),
    DIP("Dips", "dip", "Dips", "Dips", camera = false, defaultGoal = 30),
    LUNGE("Lunges", "lunge", "Lunges", "Lunges", camera = false, defaultGoal = 40),
    PLANK("Plank", "second of plank", "Plank", "Plank", camera = false, defaultGoal = 90, seconds = true);

    /** How an amount reads in a caption: "push-ups", "seconds of plank". */
    val unitPlural: String get() = if (seconds) "seconds of plank" else label.lowercase()

    fun amount(n: Int): String = if (n == 1) singular else unitPlural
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
    /** Logged by hand rather than counted by the camera. Absent in older files, so false. */
    val byHand: Boolean = false,
)

@Serializable
data class WorkoutLog(val sessions: List<WorkoutSession> = emptyList())

class WorkoutRepository(private val store: JsonStore<WorkoutLog>) {
    val log: StateFlow<WorkoutLog> = store.data

    suspend fun add(session: WorkoutSession) {
        if (session.reps <= 0 && session.recording == null) return
        store.update { it.copy(sessions = it.sessions + session) }
    }

    /** Saves a hand-logged set (reps, or seconds for plank) as finished now. */
    suspend fun logByHand(type: ExerciseType, amount: Int, atMs: Long = System.currentTimeMillis()) {
        if (amount <= 0) return
        add(WorkoutSession(type = type, startedAtMs = atMs, endedAtMs = atMs, reps = amount, byHand = true))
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
