package com.tsuyoku.trainer

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.TrainerSettings
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.data.WorkoutStats
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.roundToInt

data class PlanItem(
    val label: String,
    val sets: Int,
    val reps: Int,
    val note: String = "",
    /** Exercise this item can be counted with, if any. */
    val exercise: ExerciseType? = null,
)

data class DayPlan(
    val date: LocalDate,
    val isRest: Boolean,
    val title: String,
    val items: List<PlanItem>,
    val isDone: Boolean,
)

/**
 * Rule-based training plan. Deliberately simple and predictable:
 *
 * - Training days are spread through the week; the rest are rest days.
 * - Training days alternate push focus (5 push sets, 3 pull sets) and pull focus (the reverse).
 * - Reps are a percentage of your max: weeks 1-3 ramp 50% → 55% → 60%, week 4 is a deload at
 *   40%, then the cycle repeats.
 * - Your max progresses automatically: the larger of what you entered and your best camera-
 *   counted set in the last 28 days.
 * - Pull-ups below 1 rep use slow negatives; below 4 reps add negatives to low-rep sets.
 * - With 8+ pull-ups, one pull day a week works on the next muscle-up progression step.
 */
object TrainerPlan {
    private val rampPercent = listOf(0.50, 0.55, 0.60, 0.40)

    /** Day-of-week indices (Mon = 0) used for each training frequency. */
    fun trainingDays(daysPerWeek: Int): Set<Int> = when (daysPerWeek.coerceIn(2, 5)) {
        2 -> setOf(0, 3)
        3 -> setOf(0, 2, 4)
        4 -> setOf(0, 1, 3, 4)
        else -> setOf(0, 1, 2, 4, 5)
    }

    fun effectiveMax(entered: Int, sessions: List<WorkoutSession>, type: ExerciseType, today: LocalDate, zone: ZoneId): Int {
        val since = today.minusDays(28)
        val recentBest = sessions
            .filter { it.type == type && !WorkoutStats.localDate(it.startedAtMs, zone).isBefore(since) }
            .maxOfOrNull { it.reps } ?: 0
        return max(entered, recentBest)
    }

    /** 0-based training week since the plan started. */
    fun weekIndex(settings: TrainerSettings, day: LocalDate): Int {
        val start = settings.startedOnEpochDay?.let(LocalDate::ofEpochDay) ?: day
        val startMonday = start.with(DayOfWeek.MONDAY)
        return (((day.toEpochDay() - startMonday.toEpochDay()) / 7).toInt()).coerceAtLeast(0)
    }

    fun isDeloadWeek(week: Int) = week % 4 == 3

    fun dayPlan(
        settings: TrainerSettings,
        day: LocalDate,
        sessions: List<WorkoutSession>,
        nextMuscleUpStep: String?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): DayPlan {
        val done = day.toEpochDay() in settings.completedDays
        val start = settings.startedOnEpochDay
        if (start != null && day.toEpochDay() < start) {
            return DayPlan(day, isRest = true, title = "Before your plan started", items = emptyList(), isDone = false)
        }
        val dow = day.dayOfWeek.value - 1
        val days = trainingDays(settings.daysPerWeek).sorted()
        if (dow !in days) {
            val runDay = dow == 5 || dow == 6 // weekend rest days suggest an easy run
            return DayPlan(
                date = day,
                isRest = true,
                title = "Rest day",
                items = buildList {
                    add(PlanItem("Mobility and stretching", 1, 10, "10 minutes, easy"))
                    if (runDay) add(PlanItem("Optional easy run", 1, 20, "20 minutes conversational pace"))
                },
                isDone = done,
            )
        }

        val week = weekIndex(settings, day)
        val pct = rampPercent[week % 4]
        val pushMax = effectiveMax(settings.pushUpMax, sessions, ExerciseType.PUSH_UP, day, zone)
        val pullMax = effectiveMax(settings.pullUpMax, sessions, ExerciseType.PULL_UP, day, zone)
        val pushFocus = days.indexOf(dow) % 2 == 0
        val deload = isDeloadWeek(week)

        fun reps(maxReps: Int) = max(1, (maxReps * pct).roundToInt())
        val pushItem = PlanItem(
            "Push-ups", if (pushFocus) 5 else 3, reps(max(pushMax, 1)),
            "Rest 90 s between sets", ExerciseType.PUSH_UP,
        )
        val pullItems = when {
            pullMax < 1 -> listOf(PlanItem("Pull-up negatives", if (pushFocus) 3 else 5, 3, "Jump up, lower for 5 s"))
            pullMax < 4 -> listOf(
                PlanItem("Pull-ups", if (pushFocus) 3 else 5, max(1, pullMax / 2), "Rest 2 min", ExerciseType.PULL_UP),
                PlanItem("Pull-up negatives", 2, 3, "Lower for 5 s"),
            )
            else -> listOf(PlanItem("Pull-ups", if (pushFocus) 3 else 5, reps(pullMax), "Rest 2 min", ExerciseType.PULL_UP))
        }
        val muscleUpItem = if (!pushFocus && pullMax >= 8 && nextMuscleUpStep != null && !deload) {
            PlanItem("Muscle-up progression", 3, 1, nextMuscleUpStep, ExerciseType.MUSCLE_UP)
        } else null

        val items = buildList {
            if (pushFocus) { add(pushItem); addAll(pullItems) } else { addAll(pullItems); add(pushItem) }
            muscleUpItem?.let(::add)
        }
        val title = buildString {
            append(if (pushFocus) "Push focus" else "Pull focus")
            append(" · week ${week + 1}")
            if (deload) append(" (deload)")
        }
        return DayPlan(day, isRest = false, title = title, items = items, isDone = done)
    }

    /** Monday-to-Sunday plan for the week containing [today]. */
    fun weekPlan(
        settings: TrainerSettings,
        today: LocalDate,
        sessions: List<WorkoutSession>,
        nextMuscleUpStep: String?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<DayPlan> {
        val monday = today.with(DayOfWeek.MONDAY)
        return (0..6).map { dayPlan(settings, monday.plusDays(it.toLong()), sessions, nextMuscleUpStep, zone) }
    }
}
