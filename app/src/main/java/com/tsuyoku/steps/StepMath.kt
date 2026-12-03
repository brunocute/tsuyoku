package com.tsuyoku.steps

import com.tsuyoku.ui.components.ChartRange
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * What this phone's step sensor has told us. TYPE_STEP_COUNTER is a running total since the
 * last reboot, so we keep the last reading and when it was taken, and add each difference to
 * the local hours it happened in.
 */
@Serializable
data class PhoneStepLog(
    val lastCounter: Long? = null,
    val lastSampleMs: Long? = null,
    /** When the phone last booted (wall clock), to notice reboots that reset the counter. */
    val bootMs: Long? = null,
    /** Steps per local hour, keyed by the hour's start (epoch ms). */
    val hourly: Map<Long, Int> = emptyMap(),
)

/** Steps per day and, for today, per hour: what the Steps tab and Home need from either source. */
data class StepHistory(
    val daily: Map<LocalDate, Int>,
    /** Today's steps by hour of day (0-23). */
    val todayHours: Map<Int, Int>,
) {
    fun on(day: LocalDate): Int = daily[day] ?: 0
}

object StepMath {
    /** A reading spread over a longer gap than this only fills its last 12 hours. */
    private const val MAX_SPREAD_MS = 12L * 60 * 60 * 1000
    private const val KEEP_DAYS = 60L
    /** Boot times this far apart mean the phone restarted. */
    private const val REBOOT_SLACK_MS = 2L * 60 * 1000

    /**
     * Adds one sensor reading. The first reading only sets the baseline. A reading lower than
     * the last one, or a different boot time, means the phone restarted, so the whole reading
     * counts as new steps since boot. The difference is spread evenly over the time since the
     * last reading, split at local hour boundaries, so steps near midnight land on the right
     * day as closely as the sampling allows.
     */
    fun sample(log: PhoneStepLog, counter: Long, nowMs: Long, bootMs: Long, zone: ZoneId): PhoneStepLog {
        val last = log.lastCounter
        val rebooted = (log.bootMs != null && abs(bootMs - log.bootMs) > REBOOT_SLACK_MS) || (last != null && counter < last)
        val delta = when {
            last == null -> 0L
            rebooted -> counter
            else -> counter - last
        }
        var hourly = log.hourly
        if (delta > 0) {
            val previous = log.lastSampleMs ?: nowMs
            var from = if (rebooted) max(previous, bootMs) else previous
            from = max(from, nowMs - MAX_SPREAD_MS).coerceAtMost(nowMs)
            hourly = spread(hourly, delta.toInt(), from, nowMs, zone)
        }
        val keepFrom = nowMs - KEEP_DAYS * 24 * 60 * 60 * 1000
        return PhoneStepLog(
            lastCounter = counter,
            lastSampleMs = nowMs,
            bootMs = bootMs,
            hourly = hourly.filterKeys { it >= keepFrom },
        )
    }

    /** Splits [steps] over [fromMs, toMs] by local hour, keeping the total exact. */
    internal fun spread(hourly: Map<Long, Int>, steps: Int, fromMs: Long, toMs: Long, zone: ZoneId): Map<Long, Int> {
        val out = hourly.toMutableMap()
        if (toMs <= fromMs) {
            val h = hourStart(toMs, zone)
            out[h] = (out[h] ?: 0) + steps
            return out
        }
        val total = (toMs - fromMs).toDouble()
        var cursor = fromMs
        var given = 0
        var carried = 0.0
        while (cursor < toMs) {
            val h = hourStart(cursor, zone)
            val next = minOf(nextHour(h, zone), toMs)
            carried += steps * (next - cursor) / total
            val share = if (next >= toMs) steps - given else carried.roundToInt() - given
            if (share > 0) out[h] = (out[h] ?: 0) + share
            given += maxOf(share, 0)
            cursor = next
        }
        return out
    }

    fun hourStart(ms: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(ms).atZone(zone).truncatedTo(ChronoUnit.HOURS).toInstant().toEpochMilli()

    private fun nextHour(hourStartMs: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(hourStartMs).atZone(zone).plusHours(1).toInstant().toEpochMilli()

    /** Day totals and today's hours from the phone's hourly log. */
    fun history(log: PhoneStepLog, today: LocalDate, zone: ZoneId): StepHistory {
        val daily = mutableMapOf<LocalDate, Int>()
        val hours = mutableMapOf<Int, Int>()
        for ((start, steps) in log.hourly) {
            val t = Instant.ofEpochMilli(start).atZone(zone)
            daily[t.toLocalDate()] = (daily[t.toLocalDate()] ?: 0) + steps
            if (t.toLocalDate() == today) hours[t.hour] = (hours[t.hour] ?: 0) + steps
        }
        return StepHistory(daily, hours)
    }

    // Estimates, as the brief defines them.
    fun km(steps: Int): Double = steps * 0.00075
    fun kcal(steps: Int): Int = (steps * 0.04).roundToInt()
    fun activeMinutes(steps: Int): Int = (steps / 110.0).roundToInt()
}

/** One bar on the Steps chart. */
data class StepPeriod(val label: String, val description: String, val steps: Int)

/** D / W / M bars from a [StepHistory], with the same windows as the Workout tab. */
object StepChart {
    private val dayStarts = listOf(0, 9, 12, 15, 18, 21)
    private val dayLabels = listOf("6a", "9a", "12p", "3p", "6p", "9p")
    private val dayDescriptions = listOf("Before 9 am", "9 am to noon", "Noon to 3 pm", "3 to 6 pm", "6 to 9 pm", "After 9 pm")

    fun periods(history: StepHistory, range: ChartRange, today: LocalDate, locale: Locale = Locale.getDefault()): List<StepPeriod> = when (range) {
        ChartRange.DAY -> dayStarts.indices.map { i ->
            val end = dayStarts.getOrElse(i + 1) { 24 }
            StepPeriod(dayLabels[i], dayDescriptions[i], (dayStarts[i] until end).sumOf { history.todayHours[it] ?: 0 })
        }
        ChartRange.WEEK -> (6 downTo 0).map { back ->
            val day = today.minusDays(back.toLong())
            StepPeriod(
                day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
                if (back == 0) "Today" else day.dayOfWeek.getDisplayName(TextStyle.FULL, locale),
                history.on(day),
            )
        }
        ChartRange.MONTH -> (3 downTo 0).map { back ->
            val last = today.minusDays(7L * back)
            StepPeriod("W${4 - back}", if (back == 0) "This week" else "${back + 1} weeks ago", (0..6).sumOf { history.on(last.minusDays(it.toLong())) })
        }
    }

    fun defaultSelection(range: ChartRange): Int? = when (range) {
        ChartRange.DAY -> null
        ChartRange.WEEK -> 6
        ChartRange.MONTH -> 3
    }
}
