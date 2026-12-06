package com.tsuyoku.notify

import com.tsuyoku.data.ReminderSettings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.IsoFields

/** NEXT2 1: snooze and auto-quiet bookkeeping (pure). */
object NudgeLimits {
    const val QUIET_AFTER = 3
    fun quiet(s: ReminderSettings): Boolean = s.ignoredInRow >= QUIET_AFTER
    fun ignored(s: ReminderSettings): ReminderSettings = s.copy(ignoredInRow = s.ignoredInRow + 1)
    fun tapped(s: ReminderSettings): ReminderSettings = s.copy(ignoredInRow = 0)
    fun snooze(s: ReminderSettings, untilMs: Long): ReminderSettings = s.copy(snoozeUntil = untilMs)
}

/**
 * NEXT2 1: nothing from outside the app (notification, shortcut) may start a run or walk. A start
 * route is turned into its plain screen, where the user presses Start.
 */
object NoAutoStart {
    fun route(r: String?): String? = r?.let { x -> com.tsuyoku.data.ActivityKind.entries.firstOrNull { it.startRoute == x }?.route ?: x }
}

/** What the planner needs to know right now (all real data, gathered by the worker). */
data class ReminderState(
    val settings: ReminderSettings,
    /** Today's timetable blocks that have a time (none on a rest day). */
    val blocks: List<BlockDue>,
    val steps: Int?,
    val stepGoal: Int,
    val streakDays: Int,
    val loggedToday: Boolean,
    /** The last 7 days, for the weekly summary (null when it isn't due). */
    val week: WeekSummary? = null,
    /** Today is a timetable rest day: no workout or streak nudges. */
    val restToday: Boolean = false,
    /** NEXT2 1: run/walk preference; null (not asked) or Neither = no outdoor nudges. */
    val outdoorPref: com.tsuyoku.data.OutdoorPref? = null,
    /** A walk or run is already saved today. */
    val movedOutdoorToday: Boolean = false,
    /** Inside a busy block from the timetable or coach setup (school, tuition): no nudges. */
    val busyNow: Boolean = false,
    /** Nudges already posted today (they count against [ReminderSettings.maxPerDay]). */
    val nudgesToday: Int = 0,
    /** Now, for snooze. */
    val nowMs: Long = System.currentTimeMillis(),
)

/** A timed block today, as the planner sees it. */
data class BlockDue(
    val id: String,
    /** Minutes after midnight. */
    val minute: Int,
    val title: String,
    val minutes: Int,
    /** Screen for its first unfinished item. */
    val route: String,
    /** Every item in it is done today. */
    val done: Boolean,
)

data class WeekSummary(val workoutSets: Int, val reps: Int, val runKm: Double, val steps: Int?)

enum class ReminderKind { WORKOUT, STEP_GOAL, STREAK, WEEKLY, OUTDOOR }

/** One notification to post. [key] makes it unique: a key is never posted twice. */
data class Reminder(
    val key: String,
    val kind: ReminderKind,
    val title: String,
    val text: String,
    /** Screen to open on tap (a route understood by MainActivity). */
    val route: String,
    /** Request code offset for the Start action, so two blocks' actions don't collide. */
    val actionCode: Int = 0,
)

/**
 * Decides which reminders are due at [now]. Pure, so the timing is unit-tested. The worker calls
 * this every ~15 minutes; [sent] holds keys already posted, so nothing repeats. Rules:
 * - Nothing in quiet hours (default 22:00-07:30).
 * - Workouts: at each timed block in today's timetable (within 15 minutes after it), only if
 *   something in it isn't done yet. Rest days have no blocks, so no reminders.
 * - Step goal: once a day when reached.
 * - Streak: at the evening time, only if there's a streak, nothing is logged today and it isn't
 *   a rest day.
 * - Weekly summary: on the chosen day and time, once a week.
 */
object ReminderPlanner {
    const val WINDOW_MIN = 15
    /** Kinds that nudge (capped per day, snoozable, auto-quiet); the step goal and weekly summary are news. */
    val NUDGES = setOf(ReminderKind.WORKOUT, ReminderKind.STREAK, ReminderKind.OUTDOOR)

    /** Own lines, warm and a little playful (NEXT2 1). Picked by the day so they vary. */
    private val workoutLines = listOf("Camera's warmed up.", "Your muscles left a note: today?", "Quick one, then back to life.", "Tsuyo is stretching already.")
    private val streakLines = listOf("is peeking at you", "would love one more day", "is right here, don't leave it hanging")

    fun quiet(minute: Int, s: ReminderSettings): Boolean =
        if (s.quietFrom <= s.quietUntil) minute in s.quietFrom until s.quietUntil
        else minute >= s.quietFrom || minute < s.quietUntil

    fun plan(now: LocalDateTime, state: ReminderState, sent: Set<String>): List<Reminder> {
        val s = state.settings
        val minute = now.hour * 60 + now.minute
        if (quiet(minute, s)) return emptyList()
        val day = now.toLocalDate()
        val out = mutableListOf<Reminder>()
        fun add(r: Reminder) { if (r.key !in sent) out += r }

        val pick = day.dayOfYear
        if (s.workouts) state.blocks.forEachIndexed { i, b ->
            if (!b.done && minute in b.minute until b.minute + WINDOW_MIN) {
                add(Reminder("block-${b.id}-$day", ReminderKind.WORKOUT, b.title, "${workoutLines[pick % workoutLines.size]} ${b.minutes} min in your timetable. Tap to open it; counting starts when you're in position.", b.route, i))
            }
        }

        if (s.stepGoal && state.steps != null && state.steps >= state.stepGoal) {
            add(Reminder("steps-$day", ReminderKind.STEP_GOAL, "Step goal reached", "%,d steps today. Nice work. Tap to see your steps.".format(state.steps), "tab/STEPS"))
        }

        if (s.streak && state.streakDays > 0 && !state.loggedToday && !state.restToday && minute in s.streakAt until s.quietFrom.let { if (it > s.streakAt) it else 24 * 60 }) {
            add(Reminder("streak-$day", ReminderKind.STREAK, "Your ${state.streakDays} day streak ${streakLines[pick % streakLines.size]}", "One quick set keeps it going. Tap to open Train.", "tab/WORKOUT"))
        }

        val pref = state.outdoorPref
        if (s.outdoor && pref != null && pref != com.tsuyoku.data.OutdoorPref.NEITHER && !state.movedOutdoorToday &&
            minute >= s.outdoorAt && minute < s.quietFrom.let { if (it > s.outdoorAt) it else 24 * 60 }) {
            val (title, kind) = when (pref) {
                com.tsuyoku.data.OutdoorPref.RUN -> "Your sneakers called. Run? 10 easy min is plenty." to com.tsuyoku.data.ActivityKind.RUN
                com.tsuyoku.data.OutdoorPref.WALK -> "Your sneakers called. Walk? 10 min is plenty." to com.tsuyoku.data.ActivityKind.WALK
                else -> "Fresh air break? Walk or run, 10 min is plenty." to com.tsuyoku.data.ActivityKind.WALK
            }
            add(Reminder("outdoor-$day", ReminderKind.OUTDOOR, title, "Tap to open the ${kind.noun} screen. Nothing records until you press Start.", kind.route))
        }

        val w = state.week
        if (s.weekly && w != null && now.dayOfWeek == DayOfWeek.of(s.weeklyDay) && minute >= s.weeklyAt) {
            val week = "${day.get(IsoFields.WEEK_BASED_YEAR)}-${day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
            val text = buildString {
                append("${w.workoutSets} sets, ${w.reps} reps")
                if (w.runKm > 0) append(", ${com.tsuyoku.data.Units.distText(w.runKm * 1000, 1)} ${com.tsuyoku.data.Units.distUnit} walked and run")
                w.steps?.let { append(", %,d steps".format(it)) }
                append(".")
            }
            add(Reminder("weekly-$week", ReminderKind.WEEKLY, "Your week", "$text Tap to open Today.", "home"))
        }
        // Nudges: none while snoozed, after 3 ignored in a row or in a busy block, and at most maxPerDay a day.
        val blocked = state.nowMs < s.snoozeUntil || NudgeLimits.quiet(s) || state.busyNow
        var room = if (blocked) 0 else (s.maxPerDay - state.nudgesToday).coerceAtLeast(0)
        return out.filter { r -> r.kind !in NUDGES || room-- > 0 }
    }

    /** Whether the weekly summary could be due now (so the worker only gathers the week then). */
    fun weeklyDue(now: LocalDateTime, s: ReminderSettings): Boolean =
        s.weekly && now.dayOfWeek == DayOfWeek.of(s.weeklyDay) && now.hour * 60 + now.minute >= s.weeklyAt

    /** Keys older than a week can be forgotten. */
    fun prune(sent: Set<String>, today: LocalDate): Set<String> = sent.filterTo(mutableSetOf()) { key ->
        val date = Regex("""\d{4}-\d{2}-\d{2}""").find(key)?.value?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        date == null || !date.isBefore(today.minusDays(8))
    }
}
