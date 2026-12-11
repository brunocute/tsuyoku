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
    /** What one unit is: a rep, a second (plank) or a minute (running, brisk walking). */
    val measure: Measure = Measure.REPS,
    /** How an amount reads in a caption when it isn't one: "push-ups", "minutes of running". */
    private val plural: String = label.lowercase(),
) {
    PUSH_UP("Push-ups", "push-up", "Push-ups", "Push-ups", camera = true, defaultGoal = 50),
    PULL_UP("Pull-ups", "pull-up", "Pull-ups", "Pull-ups", camera = true, defaultGoal = 15),
    MUSCLE_UP("Muscle-ups", "muscle-up", "Muscle β", "Muscle-ups (beta)", camera = true, defaultGoal = 5),
    // Camera counting is beta until confirmed on a phone (see CONFIRMED); logging by hand stays available.
    SQUAT("Squats", "squat", "Squats", "Squats", camera = true, defaultGoal = 60),
    SIT_UP("Sit-ups", "sit-up", "Sit-ups", "Sit-ups", camera = true, defaultGoal = 40),
    DIP("Dips", "dip", "Dips", "Dips (beta)", camera = true, defaultGoal = 30),
    LUNGE("Lunges", "lunge", "Lunges", "Lunges (beta)", camera = true, defaultGoal = 40),
    PLANK("Plank", "second of plank", "Plank", "Plank", camera = true, defaultGoal = 90, measure = Measure.SECONDS, plural = "seconds of plank"),
    JUMPING_JACK("Jumping jacks", "jumping jack", "Jacks", "Jumping jacks", camera = true, defaultGoal = 50),
    GLUTE_BRIDGE("Glute bridges", "glute bridge", "Bridges", "Glute bridges (beta)", camera = true, defaultGoal = 30),
    WALL_SIT("Wall sit", "second of wall sit", "Wall sit", "Wall sit", camera = true, defaultGoal = 60, measure = Measure.SECONDS, plural = "seconds of wall sit"),
    HIGH_KNEES("High knees", "high knee", "High knees", "High knees", camera = true, defaultGoal = 60),
    /** A timed hang from a bar: step 1 of the pull-up ladder (UX.md A12). Camera timed (beta) or logged by hand. */
    DEAD_HANG("Dead hang", "second of dead hang", "Hang", "Dead hang (beta)", camera = true, defaultGoal = 60, measure = Measure.SECONDS, plural = "seconds of dead hang"),
    RUNNING("Running", "minute of running", "Running", "Running", camera = false, defaultGoal = 30, measure = Measure.MINUTES, plural = "minutes of running"),
    BRISK_WALK("Brisk walk", "minute of brisk walking", "Brisk walk", "Brisk walk", camera = false, defaultGoal = 30, measure = Measure.MINUTES, plural = "minutes of brisk walking");

    /** Measured in seconds rather than reps (plank). */
    val seconds: Boolean get() = measure == Measure.SECONDS

    val unitPlural: String get() = plural

    /** How it's tracked, said plainly on every list it's picked from (UX.md A8): never claims more than the app does. */
    val trackLabel: String get() = when {
        !camera -> "Manual"
        seconds -> if (this in CONFIRMED) "Camera timed" else "Camera timed (beta)"
        else -> if (this in CONFIRMED) "Camera counted" else "Camera counted (beta)"
    }

    fun amount(n: Int): String = if (n == 1) singular else unitPlural

    companion object {
        /** Camera counters confirmed on a phone: no beta label. */
        val CONFIRMED = setOf(SQUAT, SIT_UP, PLANK, JUMPING_JACK, WALL_SIT, HIGH_KNEES)
    }
}

/** The unit a workout is counted in, with the steps and limits its pickers use. */
enum class Measure(
    /** Short unit beside a number: "reps", "s", "min". */
    val short: String,
    /** Largest amount for one set or a daily goal. */
    val max: Int,
    /** Step for the goal picker. */
    val goalStep: Int,
    /** Step for the log picker's − and +. */
    val logStep: Int,
    /** First amount the log picker shows. */
    val logStart: Int,
    /** The quick-add buttons in the log picker. */
    val quickAdds: List<Int>,
) {
    REPS("reps", 1_000, 5, 1, 10, listOf(5, 10, 20)),
    SECONDS("s", 3_600, 15, 5, 30, listOf(15, 30, 60)),
    MINUTES("min", 600, 5, 1, 20, listOf(5, 10, 15)),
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
    /** Strictness the camera counted this set at; null for hand-logged and older sets. */
    val strictness: Strictness? = null,
    /** Counted against your personal range (item 15) rather than the standard depth. */
    val personalRange: Boolean = false,
    /** Reps added after the set from "possible missed reps" you accepted (Part 1c). Not camera-verified. */
    val estimated: Int = 0,
    /** Reps you added (+) or took away (−) after the set (Part 1d). */
    val edited: Int = 0,
    /** A custom rep depth ("95/160": target/start degrees); null = the [strictness] level. */
    val customDepth: String? = null,
) {
    /**
     * The reps the camera actually counted and you didn't add to: what badges and bests use.
     * Taking reps away still lowers it (the set was smaller than counted).
     */
    val verifiedReps: Int get() = (reps - estimated - maxOf(0, edited)).coerceAtLeast(0)

    /** Changed after the camera counted it. */
    val adjusted: Boolean get() = estimated != 0 || edited != 0
}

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

    /** Replaces a saved set (after the missed-rep review or an edit), keeping its place. */
    suspend fun replace(session: WorkoutSession) {
        store.update { log -> log.copy(sessions = log.sessions.map { if (it.id == session.id) session else it }) }
    }

    suspend fun delete(id: String) {
        store.update { log -> log.copy(sessions = log.sessions.filterNot { it.id == id }) }
    }

    /** Puts back a deleted set (Undo), in time order, unless it's already there. */
    suspend fun restore(session: WorkoutSession) {
        store.update { log -> if (log.sessions.any { it.id == session.id }) log else log.copy(sessions = (log.sessions + session).sortedBy { it.startedAtMs }) }
    }
}

/** Pure summaries over the workout log, shared by home, history and the trainer. */
object WorkoutStats {
    fun localDate(ms: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun repsOn(sessions: List<WorkoutSession>, type: ExerciseType, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()) =
        sessions.filter { it.type == type && localDate(it.startedAtMs, zone) == day }.sumOf { it.reps }

    /**
     * Best set of [type] from verified reps only (Part 1d), and when [depthKey] is given, only
     * among sets counted at that same depth (Part 1e), so an easier depth never sets the bar.
     */
    fun bestSet(sessions: List<WorkoutSession>, type: ExerciseType, depthKey: String? = null): Int =
        sessions.filter { it.type == type && (depthKey == null || RepDepths.key(it) == depthKey) }.maxOfOrNull { it.verifiedReps } ?: 0

    fun totalReps(sessions: List<WorkoutSession>, type: ExerciseType): Int =
        sessions.filter { it.type == type }.sumOf { it.reps }

    /** One missed day is forgiven if no other was forgiven in the six days before it. */
    const val FREEZE_EVERY_DAYS = 7L

    /**
     * Walks every day from the first active one through [last], calling [onDay] with the streak
     * length after it and the latest day a freeze covered (null if none in this streak). Rest days
     * ([isRest]) are skipped; a missed day uses the freeze, or ends the streak.
     */
    fun walkStreak(
        activeDays: Set<LocalDate>,
        last: LocalDate,
        isRest: (LocalDate) -> Boolean = { false },
        onDay: (day: LocalDate, streak: Int, frozen: LocalDate?) -> Unit,
    ) {
        var day = activeDays.minOrNull() ?: return
        var streak = 0
        var frozen: LocalDate? = null
        while (!day.isAfter(last)) {
            val used = frozen
            when {
                day in activeDays -> streak++
                isRest(day) -> Unit
                streak > 0 && (used == null || !day.isBefore(used.plusDays(FREEZE_EVERY_DAYS))) -> frozen = day
                else -> { streak = 0; frozen = null }
            }
            onDay(day, streak, frozen)
            day = day.plusDays(1)
        }
    }

    /** The streak now and the latest day its freeze covered. Today doesn't count against you until it's over. */
    data class Streak(val days: Int, val frozen: LocalDate?)

    fun streak(activeDays: Set<LocalDate>, today: LocalDate, isRest: (LocalDate) -> Boolean = { false }): Streak {
        var out = Streak(0, null)
        walkStreak(activeDays, if (today in activeDays) today else today.minusDays(1), isRest) { _, n, f -> out = Streak(n, f) }
        return out
    }

    /**
     * Consecutive days with at least one activity, ending today (or yesterday, if today is
     * empty). Rest days and one frozen day a week don't break it; activity on a rest day counts.
     */
    fun streakDays(activeDays: Set<LocalDate>, today: LocalDate, isRest: (LocalDate) -> Boolean = { false }): Int =
        streak(activeDays, today, isRest).days

    /** Sessions grouped by local day, newest day first, newest session first within a day. */
    fun byDay(sessions: List<WorkoutSession>, zone: ZoneId = ZoneId.systemDefault()): List<Pair<LocalDate, List<WorkoutSession>>> =
        sessions.sortedByDescending { it.startedAtMs }
            .groupBy { localDate(it.startedAtMs, zone) }
            .toList()
}
