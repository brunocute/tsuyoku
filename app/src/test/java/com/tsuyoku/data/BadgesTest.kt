package com.tsuyoku.data

import com.tsuyoku.run.RunPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class BadgesTest {
    private val z: ZoneId = ZoneId.of("UTC")
    private val d0 = LocalDate.of(2026, 11, 2) // a Monday
    private fun ms(day: LocalDate, hour: Int = 10, min: Int = 0) = day.atTime(hour, min).atZone(z).toInstant().toEpochMilli()
    private fun set(day: LocalDate, type: ExerciseType, reps: Int, byHand: Boolean = false, hour: Int = 10) =
        WorkoutSession(type = type, startedAtMs = ms(day, hour), endedAtMs = ms(day, hour) + 60_000, reps = reps, byHand = byHand)
    /** A straight-line run north at [mps] for [metres], one fix a second. */
    private fun run(day: LocalDate, metres: Double, mps: Double = 3.0, kind: ActivityKind = ActivityKind.RUN, hour: Int = 9): SavedRun {
        val start = ms(day, hour)
        val n = (metres / mps).toInt()
        val pts = (0..n).map { i -> RunPoint(51.0 + i * mps / 111_195.0, 0.0, start + i * 1000L) }
        return SavedRun(startedAtMs = start, endedAtMs = start + n * 1000L, activeDurationMs = n * 1000L, distanceM = metres, segments = listOf(pts), kind = kind)
    }
    private fun eval(s: List<WorkoutSession> = emptyList(), r: List<SavedRun> = emptyList(), w: WaterLog = WaterLog(), rest: (LocalDate) -> Boolean = { false }) =
        Badges.evaluate(BadgeInput(s, r, w, rest, z)).associateBy { it.def.id }

    @Test
    fun idsAreUniqueAndSecretsAreMarked() {
        assertEquals(Badges.all.size, Badges.all.map { it.id }.toSet().size)
        assertTrue(Badges.all.count { it.secret } >= 4)
        assertTrue(Badges.all.filter { it.beta }.all { it.name.endsWith("(beta)") })
        // Nothing about calories or weight.
        assertTrue(Badges.all.none { "calor" in it.about.lowercase() || "weight" in it.about.lowercase() || "kcal" in it.about.lowercase() })
    }

    @Test
    fun repTotalsFromPastHistoryWithTheDayReached() {
        val s = listOf(set(d0, ExerciseType.PUSH_UP, 60), set(d0.plusDays(3), ExerciseType.PUSH_UP, 50), set(d0.plusDays(4), ExerciseType.SQUAT, 20))
        val b = eval(s)
        assertEquals(d0.plusDays(3), b.getValue("reps_push_up_100").earnedOn)
        assertEquals(110, b.getValue("reps_push_up_500").progress)
        assertFalse(b.getValue("reps_push_up_500").earned)
        assertEquals(d0, b.getValue("first_set").earnedOn)
        // Deleting the set takes the badge with it (recomputed from what's left).
        assertNull(eval(s.drop(1)).getValue("reps_push_up_100").earnedOn)
    }

    @Test
    fun betaCameraCountsOnlyTowardMarkedBadges() {
        val s = listOf(set(d0, ExerciseType.DIP, 60))
        val b = eval(s)
        assertTrue(b.getValue("reps_dip_50").earned)
        assertTrue(b.getValue("reps_dip_50").def.beta)
        assertFalse(b.getValue("first_set").earned)
        // Logged by hand, it counts for everything.
        assertTrue(eval(listOf(set(d0, ExerciseType.DIP, 60, byHand = true))).getValue("first_set").earned)
    }

    @Test
    fun streaksRespectRestDays() {
        val days = listOf(0L, 1L, 3L).map { d0.plusDays(it) } // day 2 empty
        val s = days.map { set(it, ExerciseType.SQUAT, 10) }
        assertFalse(eval(s).getValue("streak_3").earned)
        val b = eval(s, rest = { it == d0.plusDays(2) })
        assertEquals(d0.plusDays(3), b.getValue("streak_3").earnedOn)
    }

    @Test
    fun waterGoalRuns() {
        val e = (0L..6L).map { WaterEntry(atMs = ms(d0.plusDays(it)), ml = 2_600) }
        val b = eval(w = WaterLog(goalMl = 2_500, entries = e))
        assertEquals(d0, b.getValue("first_water").earnedOn)
        assertEquals(d0.plusDays(2), b.getValue("water_3").earnedOn)
        assertEquals(d0.plusDays(6), b.getValue("water_7").earnedOn)
    }

    @Test
    fun runsDistanceAndSecrets() {
        val r = listOf(run(d0, 5_200.0), run(d0.plusDays(1), 7_770.0, kind = ActivityKind.WALK, hour = 6))
        val b = eval(r = r)
        assertTrue(b.getValue("first_run").earned)
        assertTrue(b.getValue("run_5k").earned)
        assertTrue(b.getValue("km_total_10").earned)
        assertTrue(b.getValue("secret_777").earned)
        assertTrue(b.getValue("early_bird").earned)
        assertFalse(b.getValue("first_brisk").earned)
    }

    @Test
    fun gpsJumpsNeverCount() {
        val ok = run(d0, 5_200.0)
        val pts = ok.segments[0].toMutableList()
        pts[10] = pts[10].copy(lat = pts[10].lat + 0.01) // ~1.1 km jump in a second
        val bad = ok.copy(segments = listOf(pts))
        assertFalse(RunBests.reliable(bad))
        assertFalse(eval(r = listOf(bad)).getValue("first_run").earned)
    }

    @Test
    fun personalBestsAfterARun() {
        val first = run(d0, 3_000.0, mps = 3.0)
        val second = run(d0.plusDays(7), 5_000.0, mps = 3.3)
        val bests = RunBests.bests(second, listOf(first, second), setOf(d0), { false }, z)
        assertTrue(bests.any { it.title == "Longest run" && it.reason.contains("further") })
        assertTrue(bests.any { it.title == "Fastest 1 km" })
        assertTrue(bests.any { it.title == "Best week" })
        // Fastest 1 km at 3.3 m/s is about 303 s.
        assertEquals(303.0, RunBests.fastestMs(second, 1_000.0)!! / 1000.0, 2.0)
        // A first run has nothing to beat.
        assertTrue(RunBests.bests(first, listOf(first), emptySet(), { false }, z).isEmpty())
    }

    @Test
    fun longestStreakOnlyWhenItGrows() {
        val r = run(d0.plusDays(2), 2_000.0)
        val bests = RunBests.bests(r, listOf(r), setOf(d0, d0.plusDays(1)), { false }, z)
        assertTrue(bests.any { it.title == "Longest streak" && it.reason.startsWith("3 days") })
        // Second activity the same day: no repeat.
        assertTrue(RunBests.bests(r, listOf(r), setOf(d0, d0.plusDays(1), d0.plusDays(2)), { false }, z).none { it.title == "Longest streak" })
    }
}
