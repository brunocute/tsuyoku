package com.tsuyoku.data

import com.tsuyoku.run.GpsLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Hand-worked examples; the arithmetic is written out in each comment. */
class CaloriesTest {
    private val day = LocalDate.of(2026, 12, 3)
    private fun profile(age: Int, kg: Double, cm: Int?, sex: Sex) =
        Profile(ageYears = age, ageSetOnEpochDay = day.toEpochDay(), heightCm = cm, weightKg = kg, sex = sex, asked = true)

    private val man = profile(30, 70.0, 175, Sex.MALE)

    @Test
    fun mifflinStJeor() {
        // 10×70 + 6.25×175 − 5×30 + 5 = 700 + 1093.75 − 150 + 5 = 1648.75
        assertEquals(1648.75, Calories.restingKcalPerDay(man, day)!!, 1e-9)
        // 10×60 + 6.25×165 − 5×25 − 161 = 600 + 1031.25 − 125 − 161 = 1345.25
        assertEquals(1345.25, Calories.restingKcalPerDay(profile(25, 60.0, 165, Sex.FEMALE), day)!!, 1e-9)
    }

    @Test
    fun schofieldForUnder18() {
        // Boy 12, 40 kg: 17.686×40 + 658.2 = 707.44 + 658.2 = 1365.64 (height not needed)
        assertEquals(1365.64, Calories.restingKcalPerDay(profile(12, 40.0, null, Sex.MALE), day)!!, 1e-9)
        // Girl 8, 25 kg: 20.315×25 + 485.9 = 507.875 + 485.9 = 993.775
        assertEquals(993.775, Calories.restingKcalPerDay(profile(8, 25.0, null, Sex.FEMALE), day)!!, 1e-9)
        // Girl 15, 50 kg: 13.384×50 + 692.6 = 669.2 + 692.6 = 1361.8
        assertEquals(1361.8, Calories.restingKcalPerDay(profile(15, 50.0, 160, Sex.FEMALE), day)!!, 1e-9)
    }

    @Test
    fun missingDetailsGiveNoNumber() {
        assertNull(Calories.restingKcalPerDay(Profile(), day))
        assertNull(Calories.restingKcalPerDay(man.copy(heightCm = null), day)) // adults need height
        assertEquals(listOf("height"), man.copy(heightCm = null).missing(day))
        assertEquals(listOf("age", "sex", "weight", "height"), Profile().missing(day))
        assertTrue(profile(12, 40.0, null, Sex.MALE).missing(day).isEmpty()) // under 18: no height needed
        assertNull(Calories.forDay(day, Profile(), emptyList(), emptyList(), 10_000))
    }

    @Test
    fun ageCountsUpOverTime() {
        assertEquals(30, man.ageOn(day))
        assertEquals(31, man.ageOn(day.plusDays(366)))
        assertTrue(profile(17, 60.0, 170, Sex.MALE).isMinor(day))
        assertFalse(profile(17, 60.0, 170, Sex.MALE).isMinor(day.plusYears(1).plusDays(1)))
    }

    @Test
    fun metBySpeedFromTheCompendiums() {
        // 1.5 m/s = 3.36 mph: walking 2.8-3.4 mph (17190) = 3.8
        assertEquals(3.8, Calories.metForSpeed(1.5, 30), 1e-9)
        // 1.6 m/s = 3.58 mph: brisk 3.5-3.9 mph (17200) = 4.8
        assertEquals(4.8, Calories.metForSpeed(1.6, 30), 1e-9)
        // 4.0 mph = 1.78816 m/s switches to running 4-4.2 mph (12028) = 6.5
        assertEquals(6.5, Calories.metForSpeed(1.79, 30), 1e-9)
        // 3.0 m/s = 6.71 mph: running 6.7 mph (12060) = 10.5
        assertEquals(10.5, Calories.metForSpeed(3.0, 30), 1e-9)
        // 4.5 m/s = 10.07 mph: 9.3-10 mph rows (12115/12120) = 14.8
        assertEquals(14.8, Calories.metForSpeed(4.5, 30), 1e-9)
        // Youth, age 12 (10-12 group): run 5.0 mph = 2.2352 m/s → 8.0; walk 1.35 m/s = 3.02 mph → the 3.0 row, 4.1
        assertEquals(8.0, Calories.metForSpeed(2.2352, 12), 1e-9)
        assertEquals(4.1, Calories.metForSpeed(1.35, 12), 1e-9)
        // Youth, age 16 (16-18 group): run 8 mph+ capped at the 8.0 row = 13.2
        assertEquals(13.2, Calories.metForSpeed(5.0, 16), 1e-9)
    }

    @Test
    fun activeCaloriesForARun() {
        // 30 min at 3.0 m/s (6.71 mph, 10.5), man above: (10.5 − 1) × 1648.75 / 1440 × 30
        //   = 9.5 × 1.1449653 × 30 = 326.32
        assertEquals(326.32, Calories.activeKcal(10.5, 1648.75, 30.0), 0.01)
        // Speed bucket 29 holds 2.9-3.0 m/s; its midpoint 2.95 m/s = 6.60 mph is in the
        // 6.0-6.7 mph row (12050, 9.3): (9.3 − 1) × 1.1449653 × 30 = 285.09
        assertEquals(285.09, Calories.forSpeedBuckets(mapOf(29 to 30 * 60_000L), man, day)!!, 0.01)
        // Youth boy 12, 40 kg, 20 min at 5.0 mph: (8.0 − 1) × 1365.64 / 1440 × 20 = 7 × 0.948361 × 20 = 132.77
        assertEquals(132.77, Calories.activeKcal(Calories.metForSpeed(2.2352, 12), 1365.64, 20.0), 0.01)
    }

    @Test
    fun dayBreakdownCountsStepsOnce() {
        val zone = ZoneId.systemDefault()
        val noon = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        // A recorded run: 30 min in bucket 30 (3.0-3.1 m/s, midpoint 3.05 m/s = 6.82 mph → 10.5).
        val run = SavedRun(startedAtMs = noon, endedAtMs = noon + 1_800_000, activeDurationMs = 1_800_000, distanceM = 5_490.0,
            speedBuckets = mapOf(30 to 1_800_000L), movingMs = 1_800_000)
        // A camera set of push-ups lasting 2 min, and 20 min of running logged by hand.
        val pushUps = WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = noon, endedAtMs = noon + 120_000, reps = 40)
        val logged = WorkoutSession(type = ExerciseType.RUNNING, startedAtMs = noon, endedAtMs = noon, reps = 20, byHand = true)
        val b = Calories.forDay(day, man, listOf(run), listOf(pushUps, logged), steps = 10_000)!!
        val perMin = 1648.75 / 1440 // 1.1449653
        assertEquals(9.5 * perMin * 30, b.runs, 0.01)        // 326.32
        assertEquals(9.5 * perMin * 20, b.loggedCardio, 0.01) // 217.54 (12145 running, self-selected 10.5)
        assertEquals(2.8 * perMin * 2, b.strength, 0.01)      // 6.41 (02022 calisthenics moderate 3.8)
        // Steps: 10,000 − run (165/min × 30 = 4,950) − logged run (165 × 20 = 3,300) = 1,750
        // → 17.5 min at 100 steps/min, everyday walking 3.8: 2.8 × 1.1449653 × 17.5 = 56.10
        assertEquals(2.8 * perMin * 17.5, b.steps, 0.01)
        // Fewer steps than the run itself would produce: steps add nothing (never counted twice).
        assertEquals(0.0, Calories.forDay(day, man, listOf(run), emptyList(), steps = 3_000)!!.steps, 1e-9)
    }

    @Test
    fun walksUseTheWalkingRowsAtEverySpeed() {
        val perMin = 1648.75 / 1440
        // Bucket 17 (1.75 m/s = 3.91 mph): 17200 brisk 3.5-3.9 mph, 4.8, for every kind.
        val brisk = mapOf(17 to 30 * 60_000L)
        assertEquals(3.8 * perMin * 30, Calories.forSpeedBuckets(brisk, man, day, kind = ActivityKind.BRISK_WALK)!!, 0.01)
        assertEquals(3.8 * perMin * 30, Calories.forSpeedBuckets(brisk, man, day, kind = ActivityKind.WALK)!!, 0.01)
        // Bucket 18 (1.85 m/s = 4.14 mph): a walk is 17220 very brisk, 5.5; a run at that speed uses the running rows.
        val fast = mapOf(18 to 30 * 60_000L)
        assertEquals(4.5 * perMin * 30, Calories.forSpeedBuckets(fast, man, day, kind = ActivityKind.BRISK_WALK)!!, 0.01)
        assertEquals(Calories.activeKcal(Calories.metForSpeed(1.85, 30), 1648.75, 30.0), Calories.forSpeedBuckets(fast, man, day, kind = ActivityKind.RUN)!!, 0.01)
        // Bucket 20 (2.05 m/s = 4.59 mph): 17230 very, very brisk, 7.0.
        assertEquals(6.0 * perMin * 30, Calories.forSpeedBuckets(mapOf(20 to 30 * 60_000L), man, day, kind = ActivityKind.WALK)!!, 0.01)
        // Bucket 8 (0.85 m/s, 1.9 mph): 17152 slow 2.0 (well under 2 mph rows) — slow walking still counts.
        assertTrue(Calories.forSpeedBuckets(mapOf(8 to 30 * 60_000L), man, day, kind = ActivityKind.WALK)!! > 0)
        // Steps a walk replaces use the walking cadence even when fast.
        assertEquals(110.0 * 30, Calories.stepsDuring(mapOf(25 to 30 * 60_000L), ActivityKind.WALK), 1e-9)
        assertEquals(165.0 * 30, Calories.stepsDuring(mapOf(25 to 30 * 60_000L), ActivityKind.RUN), 1e-9)
    }

    @Test
    fun standingAndPausesAddNoRunningCalories() {
        val text = javaClass.classLoader!!.getResource("gps/standing_5min.csv")!!.readText()
        val t = GpsLog.replay(GpsLog.parse(text))
        assertTrue("standing filled buckets ${t.speedBuckets}", t.speedBuckets.values.sum() <= 3_000)
        assertEquals(0.0, Calories.forSpeedBuckets(t.speedBuckets, man, day)!!, 1.0)
        val straight = GpsLog.replay(GpsLog.parse(javaClass.classLoader!!.getResource("gps/straight_1km.csv")!!.readText()))
        // Moving time in buckets equals the tracker's moving time (pauses and standing excluded).
        assertEquals(straight.movingMs, straight.speedBuckets.values.sum())
    }

    @Test
    fun formattingIsAnEstimate() {
        assertEquals("about 220 kcal", Calories.format(218.4))
        assertEquals("about 56 kcal", Calories.format(56.1))
    }

    @Test
    fun stepsTabUsesTheSameEstimate() {
        // 10,000 steps = 100 min of everyday walking (3.8): 2.8 × 1648.75 / 1440 × 100 = 320.59
        assertEquals(320.59, Calories.forSteps(10_000, man, day)!!, 0.01)
        assertNull(Calories.forSteps(10_000, Profile(), day))
    }
}
