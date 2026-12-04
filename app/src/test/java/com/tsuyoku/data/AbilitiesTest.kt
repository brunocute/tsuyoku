package com.tsuyoku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AbilitiesTest {
    /** Elbow angles for one push-up from 165 down to [bottom] and back, with ±[noise] jitter. */
    private fun rep(bottom: Double, noise: Double, rnd: Random): List<Double> {
        val down = (0..20).map { 165 - (165 - bottom) * it / 20.0 }
        return (down + down.reversed()).map { it + (rnd.nextDouble() * 2 - 1) * noise }
    }

    private fun record(bottoms: List<Double>, noise: Double = 4.0, deeperIsLower: Boolean = true): RangeRecorder {
        val r = RangeRecorder(deeperIsLower)
        val rnd = Random(7)
        repeat(10) { r.add(165 + (rnd.nextDouble() * 2 - 1) * noise) } // standing still: no reps
        bottoms.forEach { b -> rep(b, noise, rnd).forEach { r.add(it) } }
        return r
    }

    @Test
    fun noisyFramesStillGiveThreeReps() {
        val r = record(listOf(95.0, 100.0, 92.0))
        assertEquals(3, r.extremes.size)
        val best = PersonalRanges.median(r.extremes)!!
        assertTrue(best in 88.0..104.0)
    }

    @Test
    fun jitterAloneIsNotARep() {
        assertEquals(0, record(emptyList(), noise = 10.0).extremes.size)
    }

    @Test
    fun oneBadRepCantMoveTheMedian() {
        assertEquals(100.0, PersonalRanges.median(listOf(100.0, 40.0, 102.0))!!, 0.0)
        assertNull(PersonalRanges.median(listOf(100.0, 98.0)))
    }

    @Test
    fun tooSmallARangeIsCaught() {
        assertTrue(PersonalRanges.tooSmall(ExerciseType.PUSH_UP, 140.0))
        assertFalse(PersonalRanges.tooSmall(ExerciseType.PUSH_UP, 100.0))
        assertTrue(PersonalRanges.tooSmall(ExerciseType.SIT_UP, 25.0))
    }

    @Test
    fun eachStrictnessCountsInsideYourBest() {
        val r = PersonalRange(100.0, 0)
        assertEquals(115.0, PersonalRanges.threshold(ExerciseType.PUSH_UP, r, Strictness.RELAXED)!!, 0.0)
        assertEquals(108.0, PersonalRanges.threshold(ExerciseType.PUSH_UP, r, Strictness.STANDARD)!!, 0.0)
        assertEquals(103.0, PersonalRanges.threshold(ExerciseType.PUSH_UP, r, Strictness.STRICT)!!, 0.0)
        // Never easier than the safe limit, never deeper than the cap.
        assertEquals(125.0, PersonalRanges.threshold(ExerciseType.PUSH_UP, PersonalRange(122.0, 0), Strictness.RELAXED)!!, 0.0)
        assertEquals(60.0, PersonalRanges.threshold(ExerciseType.PUSH_UP, PersonalRange(40.0, 0), Strictness.STRICT)!!, 0.0)
        // Higher-is-deeper exercises go the other way.
        assertEquals(62.0, PersonalRanges.threshold(ExerciseType.SIT_UP, PersonalRange(70.0, 0), Strictness.STANDARD)!!, 0.0)
        assertNull(PersonalRanges.threshold(ExerciseType.PLANK, r, Strictness.STANDARD))
    }

    @Test
    fun oldSettingsLoadWithNoRanges() {
        val s = AppJson.decodeFromString(AppSettings.serializer(), "{}")
        assertTrue(s.ranges.isEmpty() && s.abilities.isEmpty())
        val withRange = s.copy(ranges = mapOf(ExerciseType.SQUAT to PersonalRange(95.0, 20_000)), abilities = mapOf(ExerciseType.DIP to Ability.CANT_YET))
        assertEquals(withRange, AppJson.decodeFromString(AppSettings.serializer(), AppJson.encodeToString(AppSettings.serializer(), withRange)))
    }
}
