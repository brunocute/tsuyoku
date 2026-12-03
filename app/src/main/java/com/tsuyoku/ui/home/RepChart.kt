package com.tsuyoku.ui.home

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.trainer.DayPlan
import com.tsuyoku.ui.components.ChartRange
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** One bar: a time window and the saved sets inside it. Purely a view of the workout log. */
data class RepPeriod(
    /** Short label under the bar. */
    val label: String,
    /** Spoken / longer name, e.g. "Monday" or "Before 9 am". */
    val description: String,
    val startMs: Long,
    val endMs: Long,
    val reps: Int,
    val sets: Int,
)

/**
 * Buckets saved sets (of one exercise, or all) into the bars of the D / W / M chart:
 * - Day: today in six windows (before 9 am, then every 3 hours), labelled 6a … 9p.
 * - Week: the last 7 days, today last.
 * - Month: the last 4 weeks of 7 days, this week (W4) last.
 */
object RepChart {
    private val dayStarts = listOf(0, 9, 12, 15, 18, 21)
    private val dayLabels = listOf("6a", "9a", "12p", "3p", "6p", "9p")
    private val dayDescriptions = listOf("Before 9 am", "9 am to noon", "Noon to 3 pm", "3 to 6 pm", "6 to 9 pm", "After 9 pm")

    fun periods(
        sessions: List<WorkoutSession>,
        /** One exercise, or null for every exercise together (History). */
        type: ExerciseType?,
        range: ChartRange,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): List<RepPeriod> {
        val sets = sessions.filter { type == null || it.type == type }
        fun period(label: String, description: String, startMs: Long, endMs: Long): RepPeriod {
            val inside = sets.filter { it.startedAtMs in startMs until endMs }
            return RepPeriod(label, description, startMs, endMs, inside.sumOf { it.reps }, inside.size)
        }
        fun ms(day: LocalDate, hour: Int = 0) = day.atStartOfDay(zone).plusHours(hour.toLong()).toInstant().toEpochMilli()

        return when (range) {
            ChartRange.DAY -> dayStarts.indices.map { i ->
                val end = if (i + 1 < dayStarts.size) ms(today, dayStarts[i + 1]) else ms(today.plusDays(1))
                period(dayLabels[i], dayDescriptions[i], ms(today, dayStarts[i]), end)
            }
            ChartRange.WEEK -> (6 downTo 0).map { back ->
                val day = today.minusDays(back.toLong())
                period(
                    day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
                    if (back == 0) "Today" else day.dayOfWeek.getDisplayName(TextStyle.FULL, locale),
                    ms(day),
                    ms(day.plusDays(1)),
                )
            }
            ChartRange.MONTH -> (3 downTo 0).map { back ->
                val last = today.minusDays(7L * back)
                val first = last.minusDays(6)
                period("W${4 - back}", if (back == 0) "This week" else "${back + 1} weeks ago", ms(first), ms(last.plusDays(1)))
            }
        }
    }

    /** The bar picked when a range is first shown: none for a day, today / this week otherwise. */
    fun defaultSelection(range: ChartRange): Int? = when (range) {
        ChartRange.DAY -> null
        ChartRange.WEEK -> 6
        ChartRange.MONTH -> 3
    }

    /** What the card is showing when no bar is picked. */
    fun rangeName(range: ChartRange): String = when (range) {
        ChartRange.DAY, ChartRange.WEEK -> "Today"
        ChartRange.MONTH -> "This week"
    }

    /** Today's planned reps of [type] from the trainer, or null when nothing is planned. */
    fun plannedReps(plan: DayPlan?, type: ExerciseType): Int? =
        plan?.takeIf { !it.isRest }?.items?.filter { it.exercise == type }?.sumOf { it.sets * it.reps }?.takeIf { it > 0 }
}
