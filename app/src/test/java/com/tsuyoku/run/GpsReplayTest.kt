package com.tsuyoku.run

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Replays raw GPS logs (synthetic fixtures from tools/make_gps_fixtures.py, same format as
 * "Export raw GPS log") through the real tracker. Drop an exported log from the phone into
 * src/test/resources/gps to add a real-world case.
 */
class GpsReplayTest {
    private val M_PER_DEG = 6_371_008.8 * Math.PI / 180

    private fun load(name: String): List<GpsFix> =
        GpsLog.parse(javaClass.classLoader!!.getResource("gps/$name.csv")!!.readText())

    private fun withoutDoppler(fixes: List<GpsFix>) = fixes.map { it.copy(speedMps = null, speedAccMps = null, bearingDeg = null) }

    private fun assertNear(expected: Double, actual: Double, fraction: Double, what: String) =
        assertTrue("$what: ${"%.1f".format(actual)} m, expected ${"%.0f".format(expected)} ±${(fraction * 100).toInt()}%",
            actual in expected * (1 - fraction)..expected * (1 + fraction))

    @Test
    fun logRoundTrips() {
        val fixes = load("straight_1km")
        assertEquals(fixes, GpsLog.parse(GpsLog.HEADER + "\n" + fixes.joinToString("\n") { GpsLog.line(it, provider = "gps") }))
    }

    @Test
    fun straightLine() {
        val t = GpsLog.replay(load("straight_1km"))
        assertNear(1000.0, t.distanceM, 0.03, "straight 1 km")
        assertEquals(1, t.segments.count { it.size >= 2 })
        val t2 = GpsLog.replay(withoutDoppler(load("straight_1km")))
        assertNear(1000.0, t2.distanceM, 0.05, "straight 1 km without Doppler speed")
    }

    /** Found on the emulator: it reports speed 0.00 (±0.5) while the position moves at 3 m/s. */
    @Test
    fun wrongZeroDopplerSpeedIsIgnoredWhenThePositionMoves() {
        val lying = load("straight_1km").map { it.copy(speedMps = 0f, speedAccMps = 0.5f, bearingDeg = 0f) }
        assertNear(1000.0, GpsLog.replay(lying).distanceM, 0.06, "straight 1 km with a stuck zero speed")
        // ...while real standing still (speed ~0, position wobbling) still adds nothing.
        assertTrue(GpsLog.replay(load("standing_5min")).distanceM < 3.0)
    }

    @Test
    fun loop() {
        val fixes = load("loop_2laps")
        val t = GpsLog.replay(fixes)
        assertNear(1005.0, t.distanceM, 0.04, "two 80 m laps")
        // The line closes: it ends near where it started.
        val route = t.segments.flatten()
        val gap = RunMath.haversineM(route.first().lat, route.first().lon, route.last().lat, route.last().lon)
        // Start is the lock point ~6 m in; both ends carry ~4 m of GPS error.
        assertTrue("loop ends $gap m from its start", gap < 30.0)
        // Position only: slowly drifting GPS error on a tight 80 m loop adds a few percent.
        assertNear(1005.0, GpsLog.replay(withoutDoppler(fixes)).distanceM, 0.08, "loop without Doppler speed")
    }

    @Test
    fun standingStillFiveMinutes() {
        val t = GpsLog.replay(load("standing_5min"))
        assertTrue("standing added ${t.distanceM} m", t.distanceM < 3.0)
        assertTrue("route grew to ${t.segments.sumOf { it.size }} points", t.segments.sumOf { it.size } <= 3)
        assertNull(t.currentPaceSecPerKm(300_000))
        // Without Doppler speed only the drifting position is left, which can't fully separate
        // drift from slow walking. Real GPS chips report Doppler speed (the debug view shows it);
        // this bounds the fallback (it added 250 m before the 20 s window).
        val t2 = GpsLog.replay(withoutDoppler(load("standing_5min")))
        assertTrue("standing without Doppler added ${t2.distanceM} m", t2.distanceM < 75.0)
    }

    @Test
    fun tunnelGap() {
        val t = GpsLog.replay(load("tunnel_gap"))
        // 400 m + 180 m in the tunnel (bridged in a straight line) + 400 m.
        assertNear(980.0, t.distanceM, 0.04, "tunnel")
        assertEquals("no false re-anchor at the exit", 1, t.segments.count { it.size >= 2 })
    }

    private fun gapCase(name: String, metres: Double, estimated: ClosedFloatingPointRange<Double>, segments: Int): RunTracker {
        val t = GpsLog.replay(load(name))
        assertNear(metres, t.distanceM, 0.03, name)
        assertTrue("$name: estimated ${t.estimatedM} m", t.estimatedM in estimated)
        assertEquals("$name: segments", segments, t.segments.count { it.isNotEmpty() })
        assertEquals("$name: dashed lines", if (estimated.endInclusive > 0) 1 else 0, estimatedLines(t.segments).size)
        return t
    }

    @Test
    fun aStraightGapIsCountedAsAStraightLine() {
        gapCase("gap_straight", 870.0, 260.0..300.0, segments = 1)
        // The same 3 m/s is too fast to have been walked.
        val walk = RunTracker().also { it.maxGapSpeedMps = RunTracker.WALK_GAP_MPS }
        val fixes = load("gap_straight")
        walk.start(fixes.first().timeMs)
        fixes.forEach { walk.onFix(it) }
        assertEquals(0.0, walk.estimatedM, 0.0)
        assertEquals(2, walk.segments.count { it.isNotEmpty() })
    }

    /** True distance 600 m; the straight line cuts 50 m off the corner. */
    @Test
    fun aGapRoundACornerCountsTheStraightLine() { gapCase("gap_corner", 534.0, 115.0..150.0, segments = 1) }

    /** True distance 700 m: the steps put back what the straight line cuts off the corner. */
    @Test
    fun stepsFillInAGapRoundACorner() {
        gapCase("gap_corner_steps", 695.0, 165.0..195.0, segments = 1)
        val t = RunTracker()
        val fixes = load("gap_corner_steps").map { it.copy(steps = null) }
        t.start(fixes.first().timeMs)
        fixes.forEach { t.onFix(it) }
        assertTrue("without a step counter it is the line: ${t.estimatedM}", t.estimatedM < 145)
    }

    @Test
    fun onAStraightTheLineWinsOverTheSteps() {
        // A wildly wrong counter: three steps a second.
        val fixes = load("gap_straight").map { it.copy(steps = it.timeMs * 3 / 1000) }
        val t = RunTracker()
        t.start(fixes.first().timeMs)
        fixes.forEach { t.onFix(it) }
        assertTrue("estimated ${t.estimatedM}", t.estimatedM in 260.0..300.0)
    }

    @Test
    fun aPhoneThatOnlySendsEverySevenSecondsIsNotOneLongGap() {
        val t = RunTracker()
        val fixes = load("straight_1km").filterIndexed { i, _ -> i % 7 == 0 }
        t.start(fixes.first().timeMs)
        fixes.forEach { t.onFix(it) }
        // As good as with no gap rule at all (locking alone costs the first 40 m at this rate).
        val noRule = RunTracker(GpsSmoother(SmootherConfig(gapMs = 3_600_000))).also { it.start(fixes.first().timeMs) }
        fixes.forEach { noRule.onFix(it) }
        assertNear(noRule.distanceM, t.distanceM, 0.02, "sparse")
        assertTrue("estimated ${t.estimatedM}", t.estimatedM < 80)
        assertEquals(1, t.segments.count { it.isNotEmpty() })
    }

    @Test
    fun aBusRideAddsNothing() { gapCase("gap_vehicle", 600.0, 0.0..0.0, segments = 2) }

    @Test
    fun aStillPhoneAddsNothing() { gapCase("gap_still", 402.0, 0.0..0.0, segments = 2) }

    @Test
    fun aGapWhilePausedAddsNothing() {
        val fixes = load("gap_straight")
        val t = RunTracker()
        t.start(fixes.first().timeMs)
        fixes.forEach { f ->
            if (f.timeMs > fixes.first().timeMs + 150_000 && t.state == RunState.RUNNING && t.estimatedM == 0.0 && t.activeSpans.size == 1) {
                t.pause(f.timeMs); t.resume(f.timeMs)
            }
            t.onFix(f)
        }
        assertEquals(0.0, t.estimatedM, 0.0)
        assertNear(600.0, t.distanceM, 0.04, "paused gap")
    }

    /** The app is killed 100 s in and back [awayS] later; the checkpoint was running. */
    private fun restarted(awayS: Long): Pair<RunTracker, Long> {
        val fixes = load("straight_1km")
        val before = RunTracker()
        before.start(fixes.first().timeMs)
        fixes.take(100).forEach { before.onFix(it) }
        val cp = before.checkpoint("r", 0, fixes[99].wallTimeMs, fixes[99].timeMs, null)
        val back = fixes[99].timeMs + awayS * 1000
        val after = RunTracker.carryOn(cp, back, fixes[99].wallTimeMs + awayS * 1000)
        assertEquals(RunState.RUNNING, after.state)
        val shift = if (awayS > 600) (awayS - 60) * 1000 else 0L // the same fixes, later
        fixes.filter { it.timeMs + shift >= back }.forEach { after.onFix(it.copy(timeMs = it.timeMs + shift, wallTimeMs = it.wallTimeMs + shift)) }
        return after to after.activeDurationMs(fixes.last().timeMs + shift)
    }

    @Test
    fun aRestartIsAGapLikeAnyOther() {
        val (t, activeMs) = restarted(awayS = 60)
        assertNear(1000.0, t.distanceM, 0.03, "restart")
        assertTrue("estimated ${t.estimatedM}", t.estimatedM in 180.0..220.0)
        assertEquals(1, t.segments.count { it.isNotEmpty() })
        assertEquals(1, t.activeSpans.size)
        val fixes = load("straight_1km")
        assertEquals((fixes.last().timeMs - fixes.first().timeMs).toDouble(), activeMs.toDouble(), 1500.0)
        assertNotNull(RouteSmoother.smooth(fixes.filter { it.timeMs <= fixes[99].timeMs || it.timeMs >= fixes[99].timeMs + 60_000 }, t.activeSpans, t.distanceM))
    }

    @Test
    fun longAwayStartsAfresh() {
        val (t, _) = restarted(awayS = 3600)
        assertEquals(0.0, t.estimatedM, 0.0)
        assertEquals(2, t.segments.count { it.isNotEmpty() })
    }

    @Test
    fun aPausedCheckpointStaysPaused() {
        val t = RunTracker().also { it.start(0) }
        t.pause(1000)
        assertEquals(RunState.PAUSED, RunTracker.carryOn(t.checkpoint("r", 0, 1000, 1000, null), 5000, 5000).state)
    }

    @Test
    fun aMockedRunIsMarkedAndWinsNothing() {
        val fixes = load("straight_1km")
        val clean = GpsLog.replay(fixes)
        assertTrue(!clean.mockLocation)
        val mocked = GpsLog.replay(fixes.mapIndexed { i, f -> f.copy(mock = i == 50) })
        assertTrue(mocked.mockLocation)
        assertTrue(RunTracker.restore(mocked.checkpoint("r", 0, 0, fixes.last().timeMs, null)).mockLocation)
        val saved = com.tsuyoku.data.SavedRun(
            startedAtMs = 0, endedAtMs = 400_000, activeDurationMs = 320_000, distanceM = mocked.distanceM,
            segments = mocked.segments, mockLocation = true,
        )
        assertTrue(!com.tsuyoku.data.RunBests.reliable(saved, allowMock = false))
        assertTrue(com.tsuyoku.data.RunBests.reliable(saved, allowMock = true))
        assertTrue(com.tsuyoku.data.RunBests.reliable(saved.copy(mockLocation = false), allowMock = false))
    }

    /** Walks track the whole distance (slow walking too) and the minute standing at the end adds ~nothing. */
    private fun walkCase(name: String, metres: Double, speed: Double): RunTracker {
        val fixes = load(name)
        val walking = fixes.dropLast(60)
        val t = RunTracker()
        t.start(fixes.first().timeMs)
        walking.forEach { t.onFix(it) }
        val walked = t.distanceM
        assertNear(metres, walked, 0.05, name)
        fixes.takeLast(60).forEach { t.onFix(it) }
        assertTrue("$name: standing added ${t.distanceM - walked} m", t.distanceM - walked < 3.0)
        val v = t.recentSpeedMps()!!
        assertEquals("$name recent speed", speed, v, 0.15)
        return t
    }

    @Test
    fun slowWalk() {
        val t = walkCase("walk_slow_500m", 500.0, 0.8)
        // Without Doppler speed the slow walk must still be kept (not mistaken for standing jitter).
        assertTrue(GpsLog.replay(withoutDoppler(load("walk_slow_500m"))).distanceM > 400.0)
        assertNull(com.tsuyoku.data.ActivitySuggest.suggest(com.tsuyoku.data.ActivityKind.WALK, t.recentSpeedMps(), t.movingMs))
    }

    @Test
    fun walk() {
        val t = walkCase("walk_1km", 1000.0, 1.3)
        assertNull(com.tsuyoku.data.ActivitySuggest.suggest(com.tsuyoku.data.ActivityKind.WALK, t.recentSpeedMps(), t.movingMs))
        // Recorded as a run by mistake: offered as a walk.
        assertEquals(com.tsuyoku.data.ActivityKind.WALK, com.tsuyoku.data.ActivitySuggest.suggest(com.tsuyoku.data.ActivityKind.RUN, t.recentSpeedMps(), t.movingMs))
    }

    @Test
    fun briskWalk() {
        val t = walkCase("brisk_walk_1km", 1000.0, 1.7)
        assertNull(com.tsuyoku.data.ActivitySuggest.suggest(com.tsuyoku.data.ActivityKind.BRISK_WALK, t.recentSpeedMps(), t.movingMs))
        assertEquals(com.tsuyoku.data.ActivityKind.BRISK_WALK, com.tsuyoku.data.ActivitySuggest.suggest(com.tsuyoku.data.ActivityKind.WALK, t.recentSpeedMps(), t.movingMs))
        // A brisk walk's calories come from the walking rows (17200, 4.8 MET at 3.5-3.9 mph).
        val man = com.tsuyoku.data.Profile(ageYears = 30, heightCm = 175, weightKg = 70.0, sex = com.tsuyoku.data.Sex.MALE, asked = true)
        val kcal = RunCalories.forRun(t.speedBuckets, man, com.tsuyoku.data.ActivityKind.BRISK_WALK)!!
        assertTrue("brisk 1 km kcal $kcal", kcal in 35.0..60.0)
    }

    @Test
    fun suggestionsNeedTimeAndAClearDifference() {
        val s = com.tsuyoku.data.ActivitySuggest
        assertNull(s.suggest(com.tsuyoku.data.ActivityKind.WALK, 1.8, 2 * 60_000L)) // too early
        assertNull(s.suggest(com.tsuyoku.data.ActivityKind.WALK, null, 10 * 60_000L)) // not enough samples
        assertEquals(com.tsuyoku.data.ActivityKind.RUN, s.suggest(com.tsuyoku.data.ActivityKind.WALK, 2.6, 5 * 60_000L))
        assertNull(s.suggest(com.tsuyoku.data.ActivityKind.BRISK_WALK, 1.45, 5 * 60_000L)) // between the bands: keep
        assertEquals(com.tsuyoku.data.ActivityKind.WALK, s.suggest(com.tsuyoku.data.ActivityKind.BRISK_WALK, 1.2, 5 * 60_000L))
        assertNull(s.suggest(com.tsuyoku.data.ActivityKind.RUN, 2.0, 5 * 60_000L)) // slow run, still a run
    }

    @Test
    fun badFirstFix() {
        val t = GpsLog.replay(load("bad_first_fix"))
        // 600 m run; the stale start ~160 m away must not add a jump.
        assertNear(600.0, t.distanceM, 0.04, "bad first fix")
        val route = t.segments.filter { it.size >= 2 }.flatten()
        val start = route.first()
        // The drawn route starts at the real start (within 20 m), not at the stale fix.
        assertTrue(RunMath.haversineM(start.lat, start.lon, 51.5, -0.1) < 20.0)
    }

    @Test
    fun treeCover() {
        val t = GpsLog.replay(load("tree_cover"))
        // 333 m north, 334 m east, 333 m north; 90 s of 28-45 m accuracy over the first bend.
        assertNear(999.0, t.distanceM, 0.04, "tree cover")
        val route = t.segments.flatten()
        val corner = route.minOf { RunMath.haversineM(it.lat, it.lon, 51.5 + 333.0 / M_PER_DEG, -0.1) }
        assertTrue("route passes $corner m from the bend", corner <= 15.0)
    }

    @Test
    fun weakFixesNeedDopplerAndALock() {
        fun weak(i: Int, speed: Float?) = GpsFix(51.5 + i * 3.0 / M_PER_DEG, -0.1, 35f, i * 1000L, speedMps = speed, speedAccMps = speed?.let { 0.5f }, bearingDeg = speed?.let { 0f })
        // They can't lock...
        val cold = GpsLog.replay((0..30).map { weak(it, 3f) })
        assertEquals(0.0, cold.distanceM, 0.0)
        assertEquals(0, cold.segments.sumOf { it.size })
        // ...and after a lock, ones without Doppler speed are still ignored.
        val good = (0..9).map { weak(it, 3f).copy(accuracyM = 5f) }
        val before = GpsLog.replay(good)
        val after = GpsLog.replay(good + (10..40).map { weak(it, null) })
        assertEquals(before.distanceM, after.distanceM, 0.0)
        assertEquals(31, after.rejectedFixes - before.rejectedFixes)
        assertEquals("Doppler present: used", 120.0, GpsLog.replay(good + (10..40).map { weak(it, 3f) }).distanceM, 6.0)
    }

    @Test
    fun urbanCanyon() {
        val t = GpsLog.replay(load("urban_canyon"))
        // A straight 798 m north, with 25 s of fixes reflected 25-40 m to the east.
        assertNear(798.0, t.distanceM, 0.04, "urban canyon")
        assertEquals(1, t.segments.count { it.isNotEmpty() })
        val worst = t.segments.flatten().maxOf { RunMath.haversineM(it.lat, it.lon, it.lat, -0.1) }
        assertTrue("route strays $worst m off the street", worst <= 20.0)
    }

    @Test
    fun aRealJumpWithoutDopplerStillReanchorsAfterFour() {
        fun at(i: Int, east: Double, speed: Float?) = GpsFix(
            51.5 + i * 3.0 / M_PER_DEG, -0.1 + east / (M_PER_DEG * kotlin.math.cos(Math.toRadians(51.5))), 5f, i * 1000L,
            speedMps = speed, speedAccMps = speed?.let { 0.4f }, bearingDeg = speed?.let { 0f },
        )
        val smoother = GpsSmoother()
        (0..29).forEach { smoother.offer(at(it, 0.0, 3f)) }
        val after = (30..33).map { smoother.offer(at(it, 200.0, null)) }
        assertTrue(after.take(3).all { it is GpsSmoother.Result.Rejected })
        assertTrue((after.last() as GpsSmoother.Result.Accepted).newSegment)
    }

    @Test
    fun outAndBack() {
        // 500 m out, back, then a 20 m zigzag with six turns.
        assertNear(1119.0, GpsLog.replay(load("out_and_back")).distanceM, 0.03, "out and back")
    }

    @Test
    fun intervals() {
        val fixes = load("intervals")
        val t = RunTracker()
        t.start(fixes.first().timeMs)
        var stoppedAt = 0.0
        fixes.forEach { f ->
            t.onFix(f)
            // 5 s standing, then 4 x (40 s at 5 m/s, 60 s standing).
            val s = (f.timeMs / 1000).toInt() - 5
            if (s < 0) return@forEach
            val rep = s / 100 + 1
            when (s % 100) {
                5 -> {
                    val pace = t.currentPaceSecPerKm(f.timeMs)
                    assertTrue("rep $rep: pace $pace s/km 5 s in", pace != null && pace in 150.0..260.0)
                }
                39 -> stoppedAt = t.distanceM
                99 -> assertTrue("stop $rep added ${t.distanceM - stoppedAt} m", t.distanceM - stoppedAt < 3.0)
            }
        }
        assertNear(800.0, t.distanceM, 0.03, "intervals")
    }

    @Test
    fun coldStart() {
        // 25 s standing while GPS settles from 60 m accuracy, then 600 m north.
        val t = GpsLog.replay(load("cold_start"))
        assertNear(600.0, t.distanceM, 0.04, "cold start")
        val worst = t.segments.flatten().maxOf { p ->
            val onStreet = p.lat.coerceIn(51.5, 51.5 + 600 / M_PER_DEG)
            RunMath.haversineM(p.lat, p.lon, onStreet, -0.1)
        }
        // The bad early fixes are 40 m or more off.
        assertTrue("a route point is $worst m off, from the bad early fixes", worst <= 20.0)
    }

    @Test
    fun batchedWithTheScreenOff() {
        val fixes = load("batched_screen_off")
        val t = GpsLog.replay(fixes)
        assertNear(999.0, t.distanceM, 0.03, "batched")
        // The three fixes delivered twice change nothing.
        val once = fixes.distinctBy { it.timeMs }
        assertEquals(3, fixes.size - once.size)
        assertEquals(GpsLog.replay(once).distanceM, t.distanceM, 0.0)
        // Ten at once every ten seconds is not a stall.
        assertTrue((0L..10_000).none { GpsQuality.stalled(running = true, gpsOn = true, fixAgeMs = it, activeMs = 150_000) })
        assertTrue(GpsQuality.stalled(running = true, gpsOn = true, fixAgeMs = 31_000, activeMs = 150_000))
    }

    @Test
    fun pausedRunRestoresFromCheckpoint() {
        val fixes = load("straight_1km")
        val t = RunTracker()
        t.start(fixes.first().timeMs)
        fixes.take(150).forEach { t.onFix(it) }
        val cp = t.checkpoint("run1", 1_000L, 2_000L, fixes[149].timeMs, "run1.csv")
        val restored = RunTracker.restore(cp)
        assertEquals(RunState.PAUSED, restored.state)
        assertEquals(t.distanceM, restored.distanceM, 1e-9)
        assertEquals(t.activeDurationMs(fixes[149].timeMs), restored.activeDurationMs(0))
        restored.resume(fixes[150].timeMs)
        fixes.drop(150).forEach { restored.onFix(it) }
        // Resuming loses only the ~2 s lock, and no jump is added across the gap.
        assertNear(1000.0, restored.distanceM, 0.04, "restored run")
    }
}
