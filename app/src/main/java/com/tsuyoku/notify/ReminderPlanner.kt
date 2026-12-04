package com.tsuyoku.notify

import com.tsuyoku.data.ReminderSettings
import com.tsuyoku.data.SlotActivity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.IsoFields

/** What the planner needs to know right now (all real data, gathered by the worker). */
data class ReminderState(
    val settings: ReminderSettings,
    val waterMl: Int,
    val waterGoalMl: Int,
    /** Start of each activity's daily slot (minutes after midnight), only for slots that are set. */
    val slots: Map<SlotActivity, Int>,
    /** Activities already done today (reps logged, run recorded...). */
    val doneToday: Set<SlotActivity>,
    val steps: Int?,
    val stepGoal: Int,
    val streakDays: Int,
    val loggedToday: Boolean,
    /** The last 7 days, for the weekly summary (null when it isn't due). */
    val week: WeekSummary? = null,
)

data class WeekSummary(val workoutSets: Int, val reps: Int, val runKm: Double, val waterGoalDays: Int, val steps: Int?)

enum class ReminderKind { WATER, WORKOUT, STEP_GOAL, STREAK, WEEKLY }

/** One notification to post. [key] makes it unique: a key is never posted twice. */
data class Reminder(
    val key: String,
    val kind: ReminderKind,
    val title: String,
    val text: String,
    /** Screen to open on tap (a route understood by MainActivity). */
    val route: String,
    val activity: SlotActivity? = null,
)

/**
 * Decides which reminders are due at [now]. Pure, so the timing is unit-tested. The worker calls
 * this every ~15 minutes; [sent] holds keys already posted, so nothing repeats. Rules:
 * - Nothing in quiet hours (default 22:00-07:30).
 * - Water: within its hours, only when behind the even pace towards the goal by more than a
 *   glass, at most every 2 hours, and never once the goal is met.
 * - Workouts: at each set timetable slot (within 15 minutes after it), only if not done today.
 * - Step goal: once a day when reached.
 * - Streak: at the evening time, only if there's a streak and nothing is logged today.
 * - Weekly summary: on the chosen day and time, once a week.
 */
object ReminderPlanner {
    const val WINDOW_MIN = 15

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

        if (s.water && state.waterMl < state.waterGoalMl && minute in s.waterFrom until s.waterUntil) {
            val span = (s.waterUntil - s.waterFrom).coerceAtLeast(60)
            val expected = state.waterGoalMl * (minute - s.waterFrom).toDouble() / span
            val slot = (minute - s.waterFrom) / 120 // at most one reminder per 2 hours
            if (expected - state.waterMl > 250) {
                val left = state.waterGoalMl - state.waterMl
                add(Reminder("water-$day-$slot", ReminderKind.WATER, "Time for some water", "$left ml to go today. Tap +250 ml to log a glass.", "tab/WATER"))
            }
        }

        if (s.workouts) for ((activity, at) in state.slots) {
            if (activity in state.doneToday) continue
            if (minute in at until at + WINDOW_MIN) {
                val route = when (activity) {
                    SlotActivity.WALK -> "tab/STEPS"
                    SlotActivity.RUN -> "run"
                    SlotActivity.PUSH_UPS -> "pushups"
                    SlotActivity.PULL_UPS -> "pullups"
                }
                add(Reminder("slot-${activity.name}-$day", ReminderKind.WORKOUT, "Your ${activity.word} slot", "${activity.label} for ${activity.minutes} minutes. Tap Start when you're ready.", route, activity))
            }
        }

        if (s.stepGoal && state.steps != null && state.steps >= state.stepGoal) {
            add(Reminder("steps-$day", ReminderKind.STEP_GOAL, "Step goal reached", "%,d steps today. Nice work.".format(state.steps), "tab/STEPS"))
        }

        if (s.streak && state.streakDays > 0 && !state.loggedToday && minute in s.streakAt until s.quietFrom.let { if (it > s.streakAt) it else 24 * 60 }) {
            add(Reminder("streak-$day", ReminderKind.STREAK, "Keep your ${state.streakDays} day streak", "Nothing logged today yet. A quick set keeps it going.", "tab/WORKOUT"))
        }

        val w = state.week
        if (s.weekly && w != null && now.dayOfWeek == DayOfWeek.of(s.weeklyDay) && minute >= s.weeklyAt) {
            val week = "${day.get(IsoFields.WEEK_BASED_YEAR)}-${day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
            val text = buildString {
                append("${w.workoutSets} sets, ${w.reps} reps")
                if (w.runKm > 0) append(", ${"%.1f".format(w.runKm)} km walked and run")
                append(", water goal met on ${w.waterGoalDays} of 7 days")
                w.steps?.let { append(", %,d steps".format(it)) }
                append(".")
            }
            add(Reminder("weekly-$week", ReminderKind.WEEKLY, "Your week", text, "home"))
        }
        return out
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
