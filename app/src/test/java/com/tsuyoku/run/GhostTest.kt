package com.tsuyoku.run

import com.tsuyoku.data.ActivityKind
import com.tsuyoku.data.SavedRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Item 11: the ghost race, checked against the replay logs in src/test/resources/gps. */
class GhostTest {
    private fun load(name: String) = GpsLog.parse(javaClass.classLoader!!.getResource("gps/$name.csv")!!.readText())

    /** A saved activity made the way the app makes one: the real tracker over a log. */
    private fun saved(name: String, timeScale: Double = 1.0, id: String = name): Pair<SavedRun, List<GpsFix>> {
        val raw = load(name)
        val t0 = raw.first().timeMs; val w0 = raw.first().wallTimeMs
        val fixes = raw.map { it.copy(timeMs = t0 + ((it.timeMs - t0) * timeScale).toLong(), wallTimeMs = w0 + ((it.wallTimeMs - w0) * timeScale).toLong(),
            speedMps = it.speedMps?.let { s -> (s / timeScale).toFloat() }) }
        val t = GpsLog.replay(fixes)
        val end = fixes.last().timeMs
        return SavedRun(id = id, startedAtMs = w0, endedAtMs = w0 + (end - t0), activeDurationMs = t.activeDurationMs(end), distanceM = t.distanceM,
            segments = t.segments.filter { it.isNotEmpty() }, kind = ActivityKind.WALK) to fixes
    }

    /** Races [fixes] (replayed live) against [ghost]; returns every status, one per fix. */
    private fun race(ghost: SavedRun, fixes: List<GpsFix>): Pair<GhostRace, List<GhostStatus>> {
        val race = GhostRace(Ghost(ghost))
        val t = RunTracker()
        t.start(fixes.first().timeMs)
        val out = fixes.map { f ->
            t.onFix(f)
            race.update(t.activeDurationMs(f.timeMs), GhostRace.routeLength(t.segments), t.position?.let { RunPoint(it.lat, it.lon, 0) })
        }
        return race to out
    }

    @Test fun ghostReplaysItsOwnTimeline() {
        val (run, _) = saved("straight_1km")
        val g = Ghost(run)
        assertTrue(g.usable)
        assertEquals(GhostRace.routeLength(run.segments), g.totalM, 0.01)
        assertEquals(run.distanceM, g.totalM, run.distanceM * 0.03)
        assertEquals(0.0, g.distanceAt(0), 0.0)
        assertEquals(g.totalM, g.distanceAt(g.totalMs + 60_000), 0.0)
        // Monotonic both ways, and the two lookups agree.
        var last = -1.0
        for (ms in 0..g.totalMs step 5_000) { val d = g.distanceAt(ms); assertTrue(d >= last); last = d }
        val half = g.timeAtDistance(g.totalM / 2)!!
        assertEquals(g.totalM / 2, g.distanceAt(half), 3.0)
        assertNull(g.timeAtDistance(g.totalM + 1))
    }

    @Test fun racingYourselfIsLevel() {
        val (run, fixes) = saved("walk_1km")
        val (_, st) = race(run, fixes)
        // The same fixes, measured the same way: within a couple of metres all the way (the live
        // line ends at the latest fix while the ghost is interpolated), never enough to "lead".
        assertTrue(st.maxOf { abs(it.aheadM) }.toString(), st.all { abs(it.aheadM) < GhostRace.LEAD_M })
        assertTrue(st.all { it.leader == 0 })
        assertEquals(0L, abs(st.last().resultS ?: 99) / 2) // finished within a second or so
    }

    @Test fun fasterYouLeadsAndBeatsIt() {
        val (ghost, _) = saved("walk_1km", id = "ghost")
        val (_, fixes) = saved("walk_1km", timeScale = 0.85)
        val (_, st) = race(ghost, fixes)
        val mid = st[st.size / 2]
        assertTrue("ahead ${mid.aheadM}", mid.aheadM > 20)
        assertTrue(mid.aheadS!! > 0)
        assertEquals(1, mid.leader)
        assertTrue(mid.line(), mid.line().contains("ahead of the ghost"))
        val r = st.last().resultS ?: error("never finished: ${st.last().aheadM} m, line ${GhostRace(Ghost(ghost)).finishLine} of ${st.last().ghostTotalM}")
        assertTrue("beat by $r s", r > 30)
        assertTrue(st.last().line().startsWith("You beat the ghost by"))
    }

    @Test fun leadChangesOnceWhenOvertaken() {
        // You start slow then go fast: the ghost leads, then you take it, each reported once.
        val (ghost, gf) = saved("walk_1km", id = "ghost")
        val race = GhostRace(Ghost(ghost))
        val total = Ghost(ghost).totalM
        val changes = mutableListOf<Int>()
        for (s in 0..600) {
            val ms = s * 1000L
            val d = if (s < 200) s * 0.8 * total / 760 else (160 * total / 760) + (s - 200) * 1.6 * total / 760
            race.update(ms, d.coerceAtMost(total * 1.2), null)
            if (race.leadChange != 0) changes += race.leadChange
        }
        assertEquals(listOf(-1, 1), changes)
        assertTrue(gf.isNotEmpty())
    }

    @Test fun pausesTakeNoGhostTime() {
        // Two stretches with a 10 minute pause between: the ghost doesn't count the pause.
        val a = (0..60).map { RunPoint(51.5 + it * 0.00003, -0.1, 1_000_000L + it * 1000L) }
        val b = (0..60).map { RunPoint(51.5 + (61 + it) * 0.00003, -0.1, 1_000_000L + 660_000L + it * 1000L) }
        val run = SavedRun(id = "p", startedAtMs = 0, endedAtMs = 0, activeDurationMs = 120_000, distanceM = 400.0, segments = listOf(a, b))
        val g = Ghost(run)
        assertEquals(120_000L, g.totalMs)
        assertEquals(GhostRace.routeLength(run.segments), g.totalM, 0.01)
        // After the first minute it's about halfway, not frozen for ten minutes.
        assertEquals(200.0, g.distanceAt(61_000), 12.0)
    }

    @Test fun gpsGapsAreCrossedInAStraightLine() {
        val (run, _) = saved("tunnel_gap")
        val g = Ghost(run)
        assertTrue(g.usable)
        var last = 0.0
        for (ms in 0..g.totalMs step 1000) { val d = g.distanceAt(ms); assertTrue("goes backwards at $ms", d >= last - 1e-6); last = d; assertNotNull(g.positionAt(ms)) }
    }

    @Test fun offTheRouteWithHysteresis() {
        val (run, _) = saved("straight_1km")
        val race = GhostRace(Ghost(run))
        val on = run.segments.first()[run.segments.first().size / 2]
        fun east(m: Double) = RunPoint(on.lat, on.lon + m / (111_320.0 * kotlin.math.cos(Math.toRadians(on.lat))), 0)
        // The route runs diagonally, so a point this far east is about 0.75 x that from the line.
        val g = Ghost(run)
        assertEquals(41.0, g.distanceFromRoute(east(55.0)), 3.0)
        assertFalse(race.update(60_000, 300.0, east(10.0)).offRoute)
        assertTrue(race.update(61_000, 300.0, east(120.0)).offRoute)
        assertTrue("still off at 41 m", race.update(62_000, 300.0, east(55.0)).offRoute)
        assertFalse(race.update(63_000, 300.0, east(25.0)).offRoute)
    }

    @Test fun theGhostFinishingFirst() {
        val (ghost, _) = saved("walk_1km")
        val g = Ghost(ghost)
        val race = GhostRace(g)
        val st = race.update(g.totalMs + 30_000, g.totalM - 120, null)
        assertTrue(st.ghostFinished)
        assertNull(st.resultS)
        assertEquals("Ghost finished · 120 m to go", st.line())
        val done = race.update(g.totalMs + 90_000, g.totalM + 1, null)
        // Compared at the finish line, a little before the ghost's very end.
        val ghostAtLine = g.timeAtDistance(race.finishLine)!!
        assertEquals((ghostAtLine - (g.totalMs + 90_000)) / 1000, done.resultS)
        assertTrue(done.resultS!! < -90)
        assertEquals("The ghost was ${GhostRace.time(-done.resultS!!)} faster", done.line())
        assertEquals(0, race.leadChange)
    }

    @Test fun oldRunsWithoutTimestampsSpreadByDistance() {
        val pts = (0..100).map { RunPoint(51.5 + it * 0.00005, -0.1, 0L) }
        val g = Ghost(SavedRun(id = "o", startedAtMs = 0, endedAtMs = 0, activeDurationMs = 300_000, distanceM = 556.0, segments = listOf(pts)))
        assertTrue(g.usable)
        assertEquals(300_000L, g.totalMs)
        assertEquals(g.totalM / 2, g.distanceAt(150_000), 3.0)
    }

    @Test fun nearbyStartsComeFirst() {
        fun at(lat: Double, id: String, t: Long) = SavedRun(id = id, startedAtMs = t, endedAtMs = t, activeDurationMs = 60_000, distanceM = 200.0,
            segments = listOf((0..60).map { RunPoint(lat + it * 0.00003, 77.2, t + it * 1000L) }))
        val runs = listOf(at(28.70, "far-new", 3_000), at(28.6001, "near-old", 1_000), at(28.6002, "near-new", 2_000))
        val list = GhostRace.suggestions(runs, RunPoint(28.6, 77.2, 0))
        assertEquals(listOf("near-new", "near-old", "far-new"), list.map { it.first.id })
        assertTrue(list[0].second!! < 50)
        assertEquals(listOf("far-new", "near-new", "near-old"), GhostRace.suggestions(runs, null).map { it.first.id })
    }
}
