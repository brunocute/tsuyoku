package com.tsuyoku.data

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@Serializable
data class WaterEntry(
    val id: String = UUID.randomUUID().toString(),
    val atMs: Long,
    val ml: Int,
)

@Serializable
data class WaterLog(
    val goalMl: Int = 2_500,
    val entries: List<WaterEntry> = emptyList(),
)

class WaterRepository(private val store: JsonStore<WaterLog>) {
    val log: StateFlow<WaterLog> = store.data

    suspend fun add(ml: Int, atMs: Long = System.currentTimeMillis()) {
        if (ml <= 0) return
        store.update { it.copy(entries = it.entries + WaterEntry(atMs = atMs, ml = ml)) }
    }

    /** Blocking variant for the home screen widget's broadcast receiver. */
    fun addBlocking(ml: Int, atMs: Long = System.currentTimeMillis()) {
        if (ml <= 0) return
        store.updateBlocking { it.copy(entries = it.entries + WaterEntry(atMs = atMs, ml = ml)) }
    }

    suspend fun delete(id: String) {
        store.update { log -> log.copy(entries = log.entries.filterNot { it.id == id }) }
    }

    suspend fun setGoal(ml: Int) {
        store.update { it.copy(goalMl = WaterStats.clampGoal(ml)) }
    }

    val value: WaterLog get() = store.value
}

object WaterStats {
    const val MIN_GOAL = 500
    const val MAX_GOAL = 6_000

    fun clampGoal(ml: Int) = ml.coerceIn(MIN_GOAL, MAX_GOAL)

    fun totalOn(log: WaterLog, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int =
        log.entries.filter { WorkoutStats.localDate(it.atMs, zone) == day }.sumOf { it.ml }

    fun entriesOn(log: WaterLog, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<WaterEntry> =
        log.entries.filter { WorkoutStats.localDate(it.atMs, zone) == day }.sortedByDescending { it.atMs }

    /** 0..1 (capped) progress towards the goal. */
    fun progress(totalMl: Int, goalMl: Int): Float = if (goalMl <= 0) 0f else (totalMl.toFloat() / goalMl).coerceIn(0f, 1f)

    /** Totals for the last [days] days, oldest first, including empty days. */
    fun dailyTotals(log: WaterLog, today: LocalDate, days: Int, zone: ZoneId = ZoneId.systemDefault()): List<Pair<LocalDate, Int>> {
        val byDay = log.entries.groupBy { WorkoutStats.localDate(it.atMs, zone) }.mapValues { (_, e) -> e.sumOf { it.ml } }
        return (days - 1 downTo 0).map { offset -> today.minusDays(offset.toLong()).let { it to (byDay[it] ?: 0) } }
    }

    /** Consecutive days the goal was met, ending today (or yesterday if today isn't met yet). */
    fun goalStreak(log: WaterLog, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int {
        val metDays = log.entries.groupBy { WorkoutStats.localDate(it.atMs, zone) }
            .filterValues { e -> e.sumOf { it.ml } >= log.goalMl }.keys
        return WorkoutStats.streakDays(metDays, today)
    }
}
