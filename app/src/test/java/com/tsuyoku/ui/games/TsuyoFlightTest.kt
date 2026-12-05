package com.tsuyoku.ui.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Part 2: Tsuyo Flight's physics and scoring. */
class TsuyoFlightTest {
    /** Taps whenever Tsuyo is below the next gap's centre and falling: a fair, simple player. */
    private fun bot(g: TsuyoFlight, seconds: Float, hz: Int): Int {
        g.tap()
        var t = 0f
        while (t < seconds && !g.over) {
            val next = g.gates.first { it.x + TsuyoFlight.PILLAR_W / 2 > g.x - TsuyoFlight.RADIUS }
            if (g.y > next.gapY + 0.02f && g.vy > 0) g.tap()
            g.step(1f / hz); t += 1f / hz
        }
        return g.score
    }

    @Test fun withoutTapsTsuyoFallsAndTheRunEnds() {
        val g = TsuyoFlight(TsuyoFlight.Mode.TAP, height = 1.6f, seed = 1)
        repeat(240) { g.step(1 / 120f) }
        assertFalse("waits for the first tap", g.over)
        g.tap()
        var t = 0f
        while (!g.over && t < 5f) { g.step(1 / 120f); t += 1 / 120f }
        assertTrue(g.over)
        assertTrue("fell in $t s", t in 0.6f..2.5f)
        assertEquals(0, g.score)
    }

    @Test fun aSteadyPlayerPassesGatesOnePointEach() {
        val g = TsuyoFlight(TsuyoFlight.Mode.TAP, height = 1.6f, seed = 4)
        val score = bot(g, 40f, 120)
        assertTrue("score $score", score >= 12)
    }

    @Test fun sameGameAt60And120Hz() {
        val a = TsuyoFlight(TsuyoFlight.Mode.TAP, 1.6f, seed = 9)
        val b = TsuyoFlight(TsuyoFlight.Mode.TAP, 1.6f, seed = 9)
        a.tap(); b.tap()
        for (i in 0 until 240) {
            if (i % 40 == 0) { a.tap(); b.tap() }
            a.step(1 / 60f); b.step(1 / 120f); b.step(1 / 120f)
        }
        assertEquals(a.y, b.y, 0.002f)
        assertEquals(a.gates.first().x, b.gates.first().x, 0.002f)
    }

    @Test fun hittingAPillarEndsATapRunAndRestartWaitsAMoment() {
        val g = TsuyoFlight(TsuyoFlight.Mode.TAP, 1.6f, seed = 2)
        g.tap()
        // Keep flapping to the ceiling: the first pillar's top half is hit.
        var t = 0f
        while (!g.over && t < 10f) { if (g.vy > -0.2f) g.tap(); g.step(1 / 120f); t += 1 / 120f }
        assertTrue(g.over)
        assertFalse("too soon to restart", g.tap())
        repeat(80) { g.step(1 / 120f) }
        assertTrue(g.tap())
        assertFalse(g.over)
        assertEquals(0, g.score)
    }

    /** Rep mode: [repSeconds] per full rep, depth [depth] of your range (1 = full). */
    private fun reps(g: TsuyoFlight, seconds: Float, repSeconds: Float, depth: Float = 1f): Int {
        var t = 0f
        while (t < seconds) {
            // Follow the gates calmly: aim at the next gap (that's how a person plays).
            val next = g.gates.first { it.x + TsuyoFlight.PILLAR_W / 2 > g.x - TsuyoFlight.RADIUS }
            val want = ((TsuyoFlight.REP_LOW * g.height - next.gapY) / ((TsuyoFlight.REP_LOW - TsuyoFlight.REP_HIGH) * g.height)).coerceIn(0f, 1f)
            val rushing = repSeconds < 1.5f
            g.repHeight = if (rushing) (((1 - kotlin.math.cos(2 * PI * t / repSeconds)) / 2).toFloat() * depth) else minOf(want * depth, depth)
            g.step(1 / 120f); t += 1 / 120f
        }
        assertFalse("rep mode never ends mid-set", g.over)
        return g.score
    }

    @Test fun calmRepsPassTheGentleGates() {
        val g = TsuyoFlight(TsuyoFlight.Mode.REP, 1.6f, seed = 3)
        val score = reps(g, 60f, repSeconds = 4f)
        assertTrue("score $score", score >= 12)
        assertTrue(g.gapSize > TsuyoFlight.TAP_GAP * g.height) // wider than tap mode
    }

    @Test fun rushingRepsNeverScoreMore() {
        val calm = reps(TsuyoFlight(TsuyoFlight.Mode.REP, 1.6f, seed = 3), 60f, repSeconds = 4f)
        val rushed = reps(TsuyoFlight(TsuyoFlight.Mode.REP, 1.6f, seed = 3), 60f, repSeconds = 0.8f)
        assertTrue("calm $calm, rushed $rushed", rushed <= calm)
        // The scroll is fixed: gates per minute can't go up with faster reps.
        assertTrue(calm <= (60 * TsuyoFlight.REP_SPEED / TsuyoFlight.REP_SPACING).toInt() + 1)
    }

    @Test fun deeperThanYourRangeCountsTheSame() {
        assertEquals(1f, TsuyoFlight.repHeight(60.0, start = 165.0, full = 95.0), 0f)
        assertEquals(1f, TsuyoFlight.repHeight(95.0, start = 165.0, full = 95.0), 0f)
        assertEquals(0f, TsuyoFlight.repHeight(175.0, start = 165.0, full = 95.0), 0f)
        assertEquals(0.5f, TsuyoFlight.repHeight(130.0, start = 165.0, full = 95.0), 0.01f)
        // Bigger-is-deeper (sit-ups, bridges) works the same way round.
        assertEquals(1f, TsuyoFlight.repHeight(80.0, start = 25.0, full = 65.0), 0f)
        val g = TsuyoFlight(TsuyoFlight.Mode.REP)
        g.repHeight = 3f
        assertEquals(1f, g.repHeight, 0f)
    }

    @Test fun climbSpeedIsCappedInRepMode() {
        val g = TsuyoFlight(TsuyoFlight.Mode.REP, 1.6f, seed = 1)
        g.repHeight = 0f
        repeat(240) { g.step(1 / 120f) }
        g.repHeight = 1f
        g.step(0.05f)
        assertTrue(abs(g.vy) <= TsuyoFlight.REP_MAX_SPEED * g.height + 1e-4f)
    }

    @Test fun bumpsInRepModeCostTheGateOnly() {
        val g = TsuyoFlight(TsuyoFlight.Mode.REP, 1.6f, seed = 5)
        g.repHeight = 0f // never moves: will bump the high gates
        var bumps = 0
        repeat(120 * 40) { if (g.step(1 / 120f) == TsuyoFlight.Event.BUMPED) bumps++ }
        assertFalse(g.over)
        assertTrue("bumps $bumps", bumps > 0)
        assertTrue("low gates still pass", g.score > 0)
        val passedClean = g.score
        assertTrue(passedClean < 10)
    }

    @Test fun teensGetShorterSessions() {
        assertTrue(FlightLimits.maxSeconds(true) < FlightLimits.maxSeconds(false))
        assertTrue(FlightLimits.maxReps(true) <= 15)
    }

}
