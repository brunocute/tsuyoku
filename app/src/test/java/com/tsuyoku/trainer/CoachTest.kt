package com.tsuyoku.trainer

import com.tsuyoku.data.Ability
import com.tsuyoku.data.AppSettings
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Profile
import com.tsuyoku.data.WorkoutSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CoachTest {
    private val today = LocalDate.of(2026, 12, 4)
    private val adult = Profile(ageYears = 30, ageSetOnEpochDay = today.toEpochDay())
    private val teen = Profile(ageYears = 15, ageSetOnEpochDay = today.toEpochDay())
    private fun at(day: LocalDate, min: Int) = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + min * 60_000L
    private fun sets(day: LocalDate, type: ExerciseType, vararg reps: Int) = reps.mapIndexed { i, r -> WorkoutSession(type = type, startedAtMs = at(day, 600 + i * 3), endedAtMs = at(day, 601 + i * 3), reps = r) }

    @Test
    fun smallStepUpOnlyWhenEverySetWasHit() {
        assertEquals(11, Coach.item(ExerciseType.PUSH_UP, listOf(10, 10, 10), Feel.NORMAL, false).perSet)
        assertEquals(Change.SAME, Coach.item(ExerciseType.PUSH_UP, listOf(10, 9, 8), Feel.NORMAL, false).change)
        // Strong adds one more step, but never past 10% (at least one step) over last time.
        assertEquals(11, Coach.item(ExerciseType.PUSH_UP, listOf(10, 10, 10), Feel.STRONG, false).perSet)
        assertEquals(32, Coach.item(ExerciseType.PUSH_UP, listOf(30, 30, 30), Feel.STRONG, false).perSet)
        assertEquals(11, Coach.item(ExerciseType.PUSH_UP, listOf(10, 10, 10), Feel.NORMAL, false).perSet)
        assertEquals(35, Coach.item(ExerciseType.PLANK, listOf(30, 30, 30), Feel.NORMAL, false).perSet)
    }

    @Test
    fun neverPushesAfterAHardSet() {
        val i = Coach.item(ExerciseType.PUSH_UP, listOf(10, 8, 6), Feel.STRONG, false)
        assertEquals(Change.DOWN_AFTER_HARD_SET, i.change)
        assertEquals(9, i.perSet)
        assertEquals(7, Coach.item(ExerciseType.PUSH_UP, listOf(10, 10, 10), Feel.TIRED, false).perSet)
    }

    @Test
    fun teensAreCappedAndRest() {
        val i = Coach.item(ExerciseType.PUSH_UP, listOf(20, 20, 20), Feel.NORMAL, true)
        assertEquals(Coach.TEEN_MAX_REPS, i.perSet)
        assertEquals(Change.CAPPED, i.change)
        val s = AppSettings(favourites = listOf(ExerciseType.PUSH_UP, ExerciseType.SQUAT, ExerciseType.PLANK))
        val two = sets(today.minusDays(1), ExerciseType.PUSH_UP, 8) + sets(today.minusDays(2), ExerciseType.PUSH_UP, 8)
        assertTrue(Coach.day(s, teen, two, today, Feel.NORMAL).restDay)
        assertFalse(Coach.day(s, adult, two, today, Feel.NORMAL).restDay)
    }

    @Test
    fun leavesOutWhatYouCantDoYetAndUsesRealHistory() {
        val s = AppSettings(favourites = listOf(ExerciseType.PUSH_UP, ExerciseType.SQUAT, ExerciseType.PLANK), abilities = mapOf(ExerciseType.PUSH_UP to Ability.CANT_YET))
        val history = sets(today.minusDays(3), ExerciseType.SQUAT, 12, 12, 12) + sets(today.minusDays(9), ExerciseType.SQUAT, 5)
        val day = Coach.day(s, adult, history, today, Feel.NORMAL)
        assertEquals(listOf(ExerciseType.SQUAT, ExerciseType.PLANK), day.items.map { it.type })
        assertEquals(13, day.items[0].perSet)
        assertEquals(Change.FIRST, day.items[1].change)
        assertTrue(RuleWriter.intro(day, Feel.NORMAL).contains("squats"))
        assertTrue(day.minutes(45) >= 1)
    }

    /** Reps every [gaps] ms; returns the first cue. */
    private fun run(gaps: List<Long>, depths: List<Double>? = null): StruggleCue? {
        val d = StruggleDetector(deeperIsLower = true)
        var t = 0L
        d.start(t)
        gaps.forEachIndexed { i, g -> t += g; d.onRep(t, depths?.get(i))?.let { return it } }
        return null
    }

    @Test
    fun normalSetHasNoAlarm() = assertNull(run(List(12) { 2_000L + (it % 3) * 150 }, List(12) { 90.0 + it % 4 }))

    @Test
    fun slowOnPurposeIsNotAStruggle() = assertNull(run(List(10) { 5_000L + (it % 2) * 300 }))

    @Test
    fun slowingDownAtTheEndIsCaughtOnce() {
        assertEquals(StruggleCue.SLOWING, run(listOf(2_000L, 2_000, 2_100, 2_000, 2_100, 3_600, 3_900, 4_000)))
        // One slow rep alone is not enough.
        assertNull(run(listOf(2_000L, 2_000, 2_000, 2_000, 4_000, 2_000, 2_100)))
    }

    @Test
    fun shrinkingRangeFailedRepsAndPauses() {
        assertEquals(StruggleCue.SHALLOWER, run(List(7) { 2_000L }, listOf(90.0, 92.0, 88.0, 95.0, 110.0, 112.0, 115.0)))
        val d = StruggleDetector(true)
        d.start(0); d.onRep(2_000, null); d.onRep(4_000, null)
        assertNull(d.onTick(9_000))
        assertEquals(StruggleCue.LONG_PAUSE, d.onTick(12_500))
        assertNull(d.onTick(20_000)) // one cue per set
        val f = StruggleDetector(true)
        assertNull(f.onFailed(1)); assertNull(f.onFailed(2)); assertEquals(StruggleCue.FAILING, f.onFailed(3))
    }
}
