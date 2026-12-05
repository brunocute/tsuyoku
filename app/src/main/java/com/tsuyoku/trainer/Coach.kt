package com.tsuyoku.trainer

import com.tsuyoku.data.Ability
import com.tsuyoku.data.AppSettings
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.GoalLog
import com.tsuyoku.data.Measure
import com.tsuyoku.data.Profile
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.data.plan
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How you feel today (Trainer.dc.html). */
enum class Feel(val label: String) { TIRED("Tired"), NORMAL("Normal"), STRONG("Strong") }

/** Why an item's amount moved from last time, for the coach message. */
enum class Change { FIRST, UP, SAME, DOWN_AFTER_HARD_SET, EASIER_TIRED, CAPPED, BACK_AFTER_BREAK }

data class CoachItem(val type: ExerciseType, val sets: Int, val perSet: Int, val change: Change, val last: Int?)

data class CoachDay(val items: List<CoachItem>, val restDay: Boolean, val restReason: String? = null) {
    /** Rough session length: 3 s a rep (or the hold itself) plus breaks. */
    fun minutes(restSec: Int): Int = max(1, items.sumOf { i ->
        val work = if (i.type.measure == Measure.SECONDS) i.perSet else i.perSet * 3
        i.sets * work + (i.sets - 1) * restSec
    } / 60)
}

/**
 * The on-phone trainer (FIXES.md item 22): plain, tested rules, no cloud. It plans from your
 * favourites (leaving out what you can't do yet), your real set history and how you feel.
 * Small steps up (one rep or five seconds), never up after a hard set, rest days stay rest days,
 * gentler caps for under-18s.
 */
object Coach {
    const val SETS = 3
    const val TEEN_MAX_REPS = 15
    const val TEEN_MAX_SECONDS = 45
    /** Days off before the plan eases back in, and how much it keeps of last time. */
    const val BREAK_DAYS = 14
    const val LONG_BREAK_DAYS = 28

    /** The last day before [today] you trained [type] (sets or a goal workout), or null. */
    fun lastTrained(sessions: List<WorkoutSession>, goals: GoalLog, type: ExerciseType, today: LocalDate): LocalDate? =
        (sessions.filter { it.type == type && it.reps > 0 }.map { WorkoutStats.localDate(it.startedAtMs) } +
            goals.results.filter { it.type == type }.map { LocalDate.ofEpochDay(it.epochDay) })
            .filter { it < today }.maxOrNull()

    /**
     * After two weeks or more off, start under last time (80%, or 60% after four weeks) instead of
     * adding to it: strength fades and a break is the worst time to push.
     */
    fun afterBreak(i: CoachItem, daysOff: Long?): CoachItem {
        val last = i.last ?: return i
        if (daysOff == null || daysOff < BREAK_DAYS) return i
        val step = if (i.type.measure == Measure.SECONDS) 5 else 1
        val keep = if (daysOff >= LONG_BREAK_DAYS) 0.6 else 0.8
        val v = max(step, min(i.perSet, (last * keep).roundToInt()))
        return i.copy(perSet = v, change = Change.BACK_AFTER_BREAK)
    }

    /** Exercises with a goal come first (item 31), then favourites the camera can count. */
    fun candidates(s: AppSettings, goals: GoalLog = GoalLog()): List<ExerciseType> =
        (goals.goals.map { it.type } + s.favourites).distinct().filter { it.camera && s.abilities[it] != Ability.CANT_YET }.take(3)

    /** The sets of the most recent day before [today] with any, oldest first. */
    fun lastDaySets(sessions: List<WorkoutSession>, type: ExerciseType, today: LocalDate): List<Int> {
        // A set of 0 on a day with real sets counts (8, 8, 0 is a hard day); a day of only zeros doesn't.
        val byDay = sessions.filter { it.type == type }.groupBy { WorkoutStats.localDate(it.startedAtMs) }.filterValues { d -> d.any { it.reps > 0 } }
        val day = byDay.keys.filter { it < today }.maxOrNull() ?: return emptyList()
        return byDay.getValue(day).sortedBy { it.startedAtMs }.map { it.reps }
    }

    /** A hard set: the last set fell under 70% of the first. */
    fun hardSet(sets: List<Int>) = sets.size >= 2 && sets.last() < sets.first() * 0.7

    fun item(type: ExerciseType, last: List<Int>, feel: Feel, teen: Boolean): CoachItem {
        val seconds = type.measure == Measure.SECONDS
        val step = if (seconds) 5 else 1
        val start = if (seconds) 20 else if (teen) 6 else 8
        val cap = if (!teen) Int.MAX_VALUE else if (seconds) TEEN_MAX_SECONDS else TEEN_MAX_REPS
        if (last.isEmpty()) {
            val v = if (feel == Feel.TIRED) max(step, (start * 0.7).roundToInt()) else start
            return CoachItem(type, SETS, min(v, cap), Change.FIRST, null)
        }
        val base = last.first()
        val hard = hardSet(last)
        val allHit = last.all { it >= base }
        var change: Change
        var v = when {
            feel == Feel.TIRED -> { change = Change.EASIER_TIRED; (base * 0.7).roundToInt() }
            hard -> { change = Change.DOWN_AFTER_HARD_SET; base - step }
            allHit -> { change = Change.UP; base + step + if (feel == Feel.STRONG) step else 0 }
            else -> { change = Change.SAME; base }
        }
        // Never more than 10% (at least one step) over last time.
        v = min(v, base + max(step, (base * 0.1).roundToInt()))
        v = max(step, v)
        if (v > cap) { v = cap; change = Change.CAPPED }
        return CoachItem(type, SETS, v, change, base)
    }

    /**
     * Today's plan. An exercise with a goal or a learned result follows [GoalCoach] (one plan for
     * the Goals tab and the trainer); the rest follow [item].
     */
    fun day(s: AppSettings, profile: Profile, sessions: List<WorkoutSession>, today: LocalDate, feel: Feel, goals: GoalLog = GoalLog()): CoachDay {
        val teen = profile.isMinor(today)
        if (s.plan.isRest(today)) return CoachDay(emptyList(), true, "Rest day in your timetable.")
        if (teen) {
            // Fixed rest: never three training days in a row.
            val trained = (1..2).all { d -> sessions.any { it.reps > 0 && WorkoutStats.localDate(it.startedAtMs) == today.minusDays(d.toLong()) } }
            if (trained) return CoachDay(emptyList(), true, "Two training days in a row: today is for rest.")
        }
        return CoachDay(candidates(s, goals).map { t ->
            val last = lastDaySets(sessions, t, today)
            val planned = if (goals.goalFor(t) == null && goals.latest(t) == null) item(t, last, feel, teen)
            else GoalCoach.plan(t, goals.goalFor(t), goals.latest(t), last, feel, teen).let { CoachItem(t, it.sets, it.perSet, it.change, it.last) }
            afterBreak(planned, lastTrained(sessions, goals, t, today)?.let { today.toEpochDay() - it.toEpochDay() })
        }, false)
    }
}

/** Writes the coach's short messages. Rules for now; a model could stand behind this later. */
interface CoachWriter {
    fun intro(day: CoachDay, feel: Feel): String
    fun why(day: CoachDay): String
    fun struggle(cue: StruggleCue): String
}

object RuleWriter : CoachWriter {
    override fun intro(day: CoachDay, feel: Feel): String {
        if (day.restDay) return "${day.restReason} Rest is when you get stronger."
        if (day.items.isEmpty()) return "Pick favourites the camera can count, and I'll plan from them."
        val first = day.items.first()
        val name = first.type.label.lowercase()
        return when (first.change) {
            Change.FIRST -> "A first go at $name: comfortable reps, clean form."
            Change.UP -> "You hit all your $name last time, so I added a little."
            Change.SAME -> "Same $name as last time. Make every rep count."
            Change.DOWN_AFTER_HARD_SET -> "Your last $name set was hard, so a bit less today."
            Change.EASIER_TIRED -> "Easy one today. Fewer reps, clean form."
            Change.CAPPED -> "Holding $name here for now. Steady is good."
            Change.BACK_AFTER_BREAK -> "Welcome back. Easing in with less $name than last time."
        } + if (feel == Feel.STRONG && first.change == Change.UP) " Feeling strong, so one more." else ""
    }

    override fun why(day: CoachDay): String =
        "From your range check, your last sets and how you feel. Small steps up, never after a hard set, easier after a break, and rest days stay rest days. These are simple rules on your phone, not a person."

    override fun struggle(cue: StruggleCue): String = when (cue) {
        StruggleCue.SLOWING -> "Your reps are getting slower."
        StruggleCue.SHALLOWER -> "Your reps are getting shallower."
        StruggleCue.LONG_PAUSE -> "That was a long pause."
        StruggleCue.FAILING -> "A few reps in a row didn't count."
    } + " Rest, make it easier, or end here. Stop if anything hurts."
}
