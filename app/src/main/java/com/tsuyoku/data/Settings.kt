package com.tsuyoku.data

import com.tsuyoku.trainer.DayPlan
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** Where step counts come from. */
@Serializable
enum class StepSource { HEALTH_CONNECT, PHONE }

/** The four activities that have a "next slot" on Home, and how long each slot is. */
@Serializable
enum class SlotActivity(val word: String, val minutes: Int, val label: String) {
    WALK("walking", 45, "Walk"),
    RUN("running", 25, "Run"),
    PUSH_UPS("push-up", 10, "Push-ups"),
    PULL_UPS("pull-up", 12, "Pull-ups"),
}

/**
 * Choices made in the app: first-launch setup, favourite workouts, goals, step source and slot
 * times. Stored in settings.json. Missing (older installs) means setup runs once.
 */
@Serializable
data class AppSettings(
    val setupDone: Boolean = false,
    /** The three workouts on the Workout tab's chips, in order. */
    val favourites: List<ExerciseType> = listOf(ExerciseType.PUSH_UP, ExerciseType.PULL_UP, ExerciseType.MUSCLE_UP),
    val stepSource: StepSource? = null,
    /** Daily goals the user changed; others use [ExerciseType.defaultGoal]. */
    val goals: Map<ExerciseType, Int> = emptyMap(),
    val stepGoal: Int = DEFAULT_STEP_GOAL,
    /** Start of each activity's daily slot, in minutes after midnight. */
    val slotMinutes: Map<SlotActivity, Int> = emptyMap(),
    /** Home has asked for location for the weather once (so it doesn't ask again). */
    val weatherEnabled: Boolean = false,
    /** Weather shown on Home. Turning it off stops all weather requests. */
    val weatherOn: Boolean = true,
    /** Camera rep counting strictness. Missing in older files, so they get Standard. */
    val strictness: Strictness = Strictness.STANDARD,
    /** Notice walks and runs (Activity Recognition) and offer to track them. Off until turned on. */
    val autoDetect: Boolean = false,
    /** Removed (NEXT2 1: nothing ever starts a run or walk by itself). Kept so older files load; never read. */
    val autoRecord: Boolean = false,
    /** Reminders and summaries. All off until turned on in Settings. */
    val reminders: ReminderSettings = ReminderSettings(),
    /** Epoch day the full Daybreak last played (once a day when all goals are met). Absent in older files. */
    val daybreakDay: Long? = null,
    /** The kind picked last on the map screen (walk, brisk walk or run); used for widgets too. */
    val lastActivityKind: ActivityKind = ActivityKind.RUN,
    /** The walk or run whose finish animation has played (each plays once). */
    val finishShownFor: String? = null,
    /**
     * Blocks, modes and repeats (FIXES.md item 5). Null in older files: [plan] then migrates
     * [slotMinutes], which is kept as it was.
     */
    val timetable: Timetable? = null,
    /** Weather for this place, picked by hand; null means the phone's current location. */
    val weatherPlace: WeatherPlace? = null,
    /**
     * Step goal changes by the epoch day they took effect (item 18), so old days keep the goal
     * they had. Empty in older files: the current [stepGoal] then applies to every day.
     */
    val stepGoalSince: Map<Long, Int> = emptyMap(),
    /** Personal ranges per exercise (item 15); missing means the standard depth. */
    val ranges: Map<ExerciseType, PersonalRange> = emptyMap(),
    /** Rep depth per exercise (Part 1e); missing means [strictness] as a level. */
    val depths: Map<ExerciseType, RepDepth> = emptyMap(),
    /** Show the small live angle and target figure during a set (Part 1e). */
    val liveAngle: Boolean = true,
    /** Ability check results (item 21); missing means not tested. */
    val abilities: Map<ExerciseType, Ability> = emptyMap(),
    /** Exercises whose ability check was offered and skipped (item 21): never asked again by itself. */
    val abilityAsked: Set<ExerciseType> = emptySet(),
    /** Metric or imperial, for display only (item 25). */
    val units: UnitSystem = UnitSystem.METRIC,
    /** Item 23: the safety note version accepted (0 = not yet). */
    val safetyAccepted: Int = 0,
    /** Item 23: under the minimum age. Only this is kept, so the app stays locked. */
    val ageLocked: Boolean = false,
    /** AI-written coach messages when the phone can run a model (rules decide the plan either way). */
    val aiCoach: Boolean = true,
    /** The Trainer's one-time "Download the AI coach" offer was answered. */
    val aiOfferSeen: Boolean = false,
    /** Item 29: show Tsuyo, the little character, in workouts. */
    val tsuyo: Boolean = true,
    /** Item 27: the one-time sign-in offer after setup was answered (signed in or skipped). */
    val accountOfferSeen: Boolean = false,
    /** Item 27: also back up runs (routes and location). Off by default. */
    val backupRoutes: Boolean = false,
    /** Water tracking was removed (5 Dec); kept so older settings files load unchanged. Unused. */
    val waterAmountMl: Int = 250,
    /** The camera's voice counts and cues are muted (the mute button on the camera screen). */
    val voiceMuted: Boolean = false,
    /** Vibrations for taps, ticks and success (FIXES.md item 8). The phone's own setting still applies. */
    val haptics: Boolean = true,
    /** Item 11: how a lead change in a ghost race is told (the screen always shows it). */
    val ghostAlert: GhostAlert = GhostAlert.BUZZ,
    /** NEXT2 4: when the on-phone AI runs. Off also hides the coach and AI analysis. */
    val aiMode: AiMode = AiMode.AFTER_SETS,
    /** NEXT2 4: run the AI only while charging. */
    val aiOnlyCharging: Boolean = false,
    /** NEXT2 4: run the AI only when the phone is cool (not even slightly warm). */
    val aiOnlyCool: Boolean = false,
    /** NEXT2 1: what outdoor nudges are about; null = not asked yet. */
    val outdoor: OutdoorPref? = null,
    /** NEXT2 7: share anonymous usage. Null = never asked; false = No thanks. Nothing is sent in this version. */
    val usageShare: Boolean? = null,
    /** NEXT2 8: offline voice commands on rest screens. Off until turned on. */
    val voiceCommands: Boolean = false,
    /** NEXT2 5: the user's rest change per exercise, in seconds on top of the auto rest. */
    val restAdjust: Map<ExerciseType, Int> = emptyMap(),
    /** The last streak milestone the fire animation played for. */
    val streakCelebrated: Int = 0,
) {
    companion object {
        const val DEFAULT_STEP_GOAL = 10_000
    }
}

/** NEXT2 4: Off, after each set (default), or only when asked. */
@Serializable
enum class AiMode(val label: String) { OFF("Off"), AFTER_SETS("On-phone AI after sets"), ASK("Ask me each time") }

/** NEXT2 1: which outdoor activity the user likes. Neither = no outdoor nudges. */
@Serializable
enum class OutdoorPref(val label: String) { RUN("Run"), WALK("Walk"), EITHER("Either"), NEITHER("Neither") }

/** Item 11: off, a short buzz, or a spoken line when you or the ghost take the lead. */
@Serializable
enum class GhostAlert(val label: String) { OFF("Off"), BUZZ("Buzz"), VOICE("Voice") }

class SettingsRepository(private val store: JsonStore<AppSettings>) {
    val state: StateFlow<AppSettings> = store.data
    val value: AppSettings get() = store.value

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.update(transform)
    }

    suspend fun completeSetup(favourites: List<ExerciseType>, source: StepSource, strictness: Strictness = Strictness.STANDARD) = update {
        it.copy(setupDone = true, favourites = favourites, stepSource = source, strictness = strictness)
    }

    /** Opens setup again on the next composition; nothing else (data, goals, history) changes. */
    suspend fun runSetupAgain() = update { it.copy(setupDone = false) }

    /** Item 21: forget the range and result so the next open runs the check again. History is untouched. */
    suspend fun retestAbility(type: ExerciseType) = update { it.copy(ranges = it.ranges - type, abilities = it.abilities - type, abilityAsked = it.abilityAsked - type) }

    /** "Delete my goal data" (item 31): what you can and can't do, and every range check. */
    suspend fun clearAbilities() = update { it.copy(ranges = emptyMap(), abilities = emptyMap(), abilityAsked = emptySet()) }
    suspend fun skipAbilityCheck(type: ExerciseType) = update { it.copy(abilityAsked = it.abilityAsked + type) }

    suspend fun acceptSafety() = update { it.copy(safetyAccepted = AgeGate.SAFETY_VERSION) }

    /** Under 13: lock (the profile is cleared separately). Settings are kept so a wrong age can be undone. */
    suspend fun lockForAge() = update { it.copy(ageLocked = true) }

    /** "Back" on the lock screen: entered the wrong age, ask again. */
    suspend fun unlockToAskAge() = update { it.copy(ageLocked = false) }

    suspend fun setAiCoach(on: Boolean) = update { it.copy(aiCoach = on) }
    suspend fun setAiMode(m: AiMode) = update { it.copy(aiMode = m, aiCoach = m != AiMode.OFF) }
    suspend fun setOutdoor(p: OutdoorPref) = update { it.copy(outdoor = p) }
    suspend fun setUsageShare(on: Boolean) = update { it.copy(usageShare = on) }
    suspend fun setVoiceCommands(on: Boolean) = update { it.copy(voiceCommands = on) }
    suspend fun setRestAdjust(type: ExerciseType, sec: Int) = update { it.copy(restAdjust = if (sec == 0) it.restAdjust - type else it.restAdjust + (type to sec)) }

    suspend fun dismissAiOffer() = update { it.copy(aiOfferSeen = true) }

    suspend fun dismissAccountOffer() = update { it.copy(accountOfferSeen = true) }

    suspend fun setBackupRoutes(on: Boolean) = update { it.copy(backupRoutes = on) }

    suspend fun setGhostAlert(a: GhostAlert) = update { it.copy(ghostAlert = a) }

    suspend fun setUnits(u: UnitSystem) = update { it.copy(units = u) }

    suspend fun setStrictness(level: Strictness) = update { it.copy(strictness = level) }
    suspend fun setDepth(type: ExerciseType, depth: RepDepth?) = update { it.copy(depths = if (depth == null) it.depths - type else it.depths + (type to depth)) }
    suspend fun setLiveAngle(on: Boolean) = update { it.copy(liveAngle = on) }

    suspend fun setWeatherOn(on: Boolean) = update { it.copy(weatherOn = on) }

    suspend fun clearSlot(activity: SlotActivity) = update { it.copy(slotMinutes = it.slotMinutes - activity) }

    suspend fun replaceFavourite(slot: Int, type: ExerciseType) = update {
        it.copy(favourites = Favourites.replace(it.favourites, slot, type))
    }

    suspend fun setGoal(type: ExerciseType, goal: Int) = update {
        it.copy(goals = it.goals + (type to Goals.clamp(type, goal)))
    }

    suspend fun setStepGoal(goal: Int, today: java.time.LocalDate = java.time.LocalDate.now()) = update {
        val g = goal.coerceIn(1_000, 50_000)
        it.copy(stepGoal = g, stepGoalSince = StepGoals.record(it.stepGoalSince, it.stepGoal, g, today.toEpochDay()))
    }

    suspend fun setStepSource(source: StepSource) = update { it.copy(stepSource = source) }

    suspend fun setTimetable(transform: (Timetable) -> Timetable) = update { it.copy(timetable = transform(it.plan)) }

    suspend fun setSlot(activity: SlotActivity, minuteOfDay: Int) = update {
        it.copy(slotMinutes = it.slotMinutes + (activity to Math.floorMod(minuteOfDay, 24 * 60)))
    }
}

object Favourites {
    /**
     * Puts [type] in [slot]. If it was already in another slot, the two swap, so the three
     * favourites stay different.
     */
    fun replace(picks: List<ExerciseType>, slot: Int, type: ExerciseType): List<ExerciseType> {
        if (slot !in picks.indices) return picks
        val out = picks.toMutableList()
        val other = out.indexOf(type)
        if (other >= 0) out[other] = out[slot]
        out[slot] = type
        return out
    }
}

/** The step goal that applied on a given day (FIXES.md item 18). */
object StepGoals {
    /**
     * Adds a change to [since]. The first change also pins the old goal to every earlier day,
     * so editing the goal never rewrites the past.
     */
    fun record(since: Map<Long, Int>, oldGoal: Int, newGoal: Int, today: Long): Map<Long, Int> =
        (if (since.isEmpty()) mapOf(Long.MIN_VALUE to oldGoal) else since) + (today to newGoal)

    /** A timetable steps target that day, else the goal in force that day, else the current goal. */
    fun on(settings: AppSettings, day: java.time.LocalDate): Int {
        settings.plan.blocksOn(day).flatMap { it.items }.filter { it.kind == ItemKind.STEPS }.mapNotNull { it.target }
            .takeIf { it.isNotEmpty() }?.let { return it.sum() }
        val d = day.toEpochDay()
        return settings.stepGoalSince.filterKeys { it <= d }.maxByOrNull { it.key }?.value ?: settings.stepGoal
    }
}

object Goals {
    /**
     * Today's goal for [type]: the trainer's plan when it covers this workout, then a target set
     * in [day]'s timetable blocks, then the user's own goal, then the default.
     */
    fun daily(type: ExerciseType, settings: AppSettings, plan: DayPlan?, day: java.time.LocalDate? = null): Int =
        plannedReps(plan, type) ?: day?.let { TimetableProgress.targetFor(type, settings.plan, it) } ?: settings.goals[type] ?: type.defaultGoal

    /** Reps of [type] in today's trainer plan, or null when it isn't planned today. */
    fun plannedReps(plan: DayPlan?, type: ExerciseType): Int? =
        plan?.takeIf { !it.isRest }?.items?.filter { it.exercise == type }?.sumOf { it.sets * it.reps }?.takeIf { it > 0 }

    fun clamp(type: ExerciseType, goal: Int): Int = goal.coerceIn(1, type.measure.max)

    /** Step size for the goal stepper. */
    fun step(type: ExerciseType): Int = type.measure.goalStep
}

/** Which notifications are on and when. Times are minutes after midnight. */
@Serializable
data class ReminderSettings(
    /** Water reminders were removed (5 Dec); these three stay so older settings load. Unused. */
    val water: Boolean = false,
    val waterFrom: Int = 9 * 60,
    val waterUntil: Int = 21 * 60,
    val workouts: Boolean = false,
    val stepGoal: Boolean = false,
    val streak: Boolean = false,
    val streakAt: Int = 20 * 60,
    val weekly: Boolean = false,
    /** 1 = Monday .. 7 = Sunday. */
    val weeklyDay: Int = 7,
    val weeklyAt: Int = 19 * 60,
    val quietFrom: Int = 22 * 60,
    val quietUntil: Int = 7 * 60 + 30,
    /** NEXT2 1: walk/run nudges (only asks; never starts anything). */
    val outdoor: Boolean = false,
    /** NEXT2 1: from when the walk/run nudge may come (minutes after midnight). */
    val outdoorAt: Int = 17 * 60 + 30,
    /** NEXT2 1: at most this many nudges a day (weekly summary and step goal don't count). */
    val maxPerDay: Int = 2,
    /** NEXT2 1: no nudges until this time (epoch ms). */
    val snoozeUntil: Long = 0L,
    /** NEXT2 1: nudges ignored in a row; at 3 they go quiet until one is tapped or turned on again. */
    val ignoredInRow: Int = 0,
) {
    /** Any reminder that still exists is on. */
    val anyOn: Boolean get() = workouts || stepGoal || streak || weekly || outdoor
}
