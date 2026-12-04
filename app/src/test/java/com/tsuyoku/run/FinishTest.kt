package com.tsuyoku.run

import com.tsuyoku.data.ActivityKind
import com.tsuyoku.data.SavedRun
import com.tsuyoku.ui.finish.FinishShow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** FIXES.md item 3: the finish animation plays once per activity, with a line that is true. */
class FinishTest {
    private val zone = ZoneId.systemDefault()
    private fun at(day: LocalDate, hour: Int) = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private val wed = LocalDate.of(2026, 12, 2)

    private fun run(id: String, start: Long, km: Double, minutes: Int, kind: ActivityKind = ActivityKind.RUN) =
        SavedRun(id = id, startedAtMs = start, endedAtMs = start + minutes * 60_000L, activeDurationMs = minutes * 60_000L,
            distanceM = km * 1000, movingMs = minutes * 60_000L, kind = kind)

    @Test
    fun playsOncePerActivityAndNotForStaleOnes() {
        val r = run("a", at(wed, 8), 5.0, 30)
        assertEquals(r, FinishShow.due(listOf(r), null, r.endedAtMs + 60_000))
        assertNull(FinishShow.due(listOf(r), "a", r.endedAtMs + 60_000))
        assertNull(FinishShow.due(listOf(r), null, r.endedAtMs + 13 * 3_600_000L))
        val newer = run("b", at(wed, 18), 2.0, 20, ActivityKind.WALK)
        assertEquals(newer, FinishShow.due(listOf(r, newer), "a", newer.endedAtMs + 1_000))
        assertNull(FinishShow.due(emptyList(), null, 0))
    }

    @Test
    fun linesAreTrue() {
        val first = run("1", at(wed, 8), 3.0, 18)
        assertEquals("Your first run with Tsuyoku. Here's to many more.", FinishLines.pick(first, listOf(first)))
        val walk = run("w", at(wed, 9), 2.0, 25, ActivityKind.WALK)
        assertTrue(FinishLines.pick(walk, listOf(first, walk)).contains("first walk"))

        val r2 = run("2", at(wed.minusDays(5), 8), 4.0, 24)
        val longer = run("3", at(wed, 18), 6.0, 36)
        assertEquals("Your longest run yet: 6.00 km.", FinishLines.pick(longer, listOf(first, r2, longer)))

        // 3 km in 15 min (5'00" /km) beats 6'00" /km twice: fastest pace, not longest.
        val fast = run("4", at(wed, 19), 3.0, 15)
        assertEquals("Your fastest run pace yet: 5'00\" /km.", FinishLines.pick(fast, listOf(first, r2, longer, fast)))

        // A tiny recording isn't praised as a record.
        val tiny = run("5", at(wed, 20), 0.05, 1)
        assertEquals("Short and saved. It still counts.", FinishLines.pick(tiny, listOf(first, tiny)))

        // An ordinary one: one of the true lines, the same on replay.
        val ordinary = run("6", at(wed, 21), 2.5, 16)
        val all = listOf(first, r2, longer, fast, ordinary)
        val line = FinishLines.pick(ordinary, all)
        assertEquals(line, FinishLines.pick(ordinary, all))
        val weekKm = (3.0 + 6.0 + 3.0 + 2.5) // Wednesday's four (r2 was last week, Friday)
        val allowed = setOf(
            "${"%.1f".format(weekKm)} km walked and run this week.", "4 runs this week. Keep the rhythm.",
            "${"%.1f".format(weekKm)} km on foot today.", "16 minutes on the move, done.",
            "2.50 km further than staying in.", "Another run in the bag: 2.50 km.",
        )
        assertTrue(line, line in allowed)
    }
}
