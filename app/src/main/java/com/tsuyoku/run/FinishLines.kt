package com.tsuyoku.run

import com.tsuyoku.data.SavedRun
import com.tsuyoku.data.WorkoutStats
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.random.Random

/**
 * The line under the finish animation: always true for this activity and your history, and
 * varied (records first, then one of the other true lines, picked by the activity's id so a
 * replay shows the same line).
 */
object FinishLines {
    fun pick(run: SavedRun, history: List<SavedRun>, today: LocalDate = WorkoutStats.localDate(run.startedAtMs)): String {
        val noun = run.kind.noun
        val earlier = history.filter { it.id != run.id && it.startedAtMs < run.startedAtMs }
        val sameKind = earlier.filter { it.kind == run.kind }
        // "Longest" and "fastest" are bests: a mocked run neither claims nor sets them.
        val counted = com.tsuyoku.data.RunBests.genuine(run)
        val toBeat = sameKind.filter { com.tsuyoku.data.RunBests.genuine(it) }
        val km = RunMath.formatKm(run.distanceM)

        if (run.distanceM < 100 || run.activeDurationMs < 60_000) {
            return "Short and saved. It still counts."
        }
        if (sameKind.isEmpty()) return "Your first $noun with Tsuyoku. Here's to many more."
        if (counted && toBeat.size >= 2 && run.distanceM > toBeat.maxOf { it.distanceM } + 10) return "Your longest $noun yet: $km ${com.tsuyoku.data.Units.distUnit}."
        val pace = RunMath.paceSecPerKm(run.distanceM, run.activeDurationMs)
        val earlierPaces = toBeat.filter { it.distanceM >= 1_000 }.mapNotNull { RunMath.paceSecPerKm(it.distanceM, it.activeDurationMs) }
        if (counted && pace != null && run.distanceM >= 1_000 && earlierPaces.size >= 2 && pace < earlierPaces.min() - 1) {
            return "Your fastest $noun pace yet: ${RunMath.formatPace(pace)} ${com.tsuyoku.data.Units.paceUnit}."
        }

        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val thisWeek = (earlier + run).filter { !WorkoutStats.localDate(it.startedAtMs).isBefore(weekStart) && !WorkoutStats.localDate(it.startedAtMs).isAfter(today) }
        val weekKm = thisWeek.sumOf { it.distanceM } / 1000
        val sameWeek = thisWeek.count { it.kind == run.kind }
        val todayKm = (earlier + run).filter { WorkoutStats.localDate(it.startedAtMs) == today }.sumOf { it.distanceM } / 1000
        val minutes = (run.movingMs.takeIf { it > 0 } ?: run.activeDurationMs) / 60_000

        val lines = buildList {
            if (thisWeek.size >= 2) add("${com.tsuyoku.data.Units.distText(weekKm * 1000, 1)} ${com.tsuyoku.data.Units.distUnit} walked and run this week.")
            if (sameWeek >= 2) add("$sameWeek ${noun}s this week. Keep the rhythm.")
            if (todayKm * 1000 > run.distanceM + 10) add("${com.tsuyoku.data.Units.distText(todayKm * 1000, 1)} ${com.tsuyoku.data.Units.distUnit} on foot today.")
            if (minutes >= 5) add("$minutes minutes on the move, done.")
            add("$km ${com.tsuyoku.data.Units.distUnit} further than staying in.")
            add("Another ${noun} in the bag: $km ${com.tsuyoku.data.Units.distUnit}.")
            add("That's another one! $km ${com.tsuyoku.data.Units.distUnit}.")
        }
        return lines[Random(run.id.hashCode()).nextInt(lines.size)]
    }
}
