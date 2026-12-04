package com.tsuyoku.exercise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CycleCounterTest {
    private enum class Pos { START, MID, TARGET, GONE }

    private class Harness(val counter: CycleCounter = CycleCounter()) {
        var t = 0L
        val events = mutableListOf<CycleEvent>()
        fun feed(pos: Pos, frames: Int, stepMs: Long = 33) = repeat(frames) {
            val (s, g) = when (pos) {
                Pos.START -> true to false
                Pos.MID -> false to false
                Pos.TARGET -> false to true
                Pos.GONE -> null to null
            }
            counter.update(s, g, t)?.let(events::add)
            t += stepMs
        }
        fun rep() {
            feed(Pos.MID, 12); feed(Pos.TARGET, 6); feed(Pos.MID, 12); feed(Pos.START, 8)
        }
    }

    @Test
    fun countsFullCycles() {
        val h = Harness()
        h.feed(Pos.START, 40)
        repeat(4) { h.rep() }
        assertEquals(4, h.counter.count)
    }

    @Test
    fun mustStartAtStartPosition() {
        val h = Harness()
        h.feed(Pos.TARGET, 10) // e.g. already at the top when tracking begins
        h.feed(Pos.MID, 10)
        h.feed(Pos.START, 40)
        assertEquals(0, h.counter.count)
        h.rep()
        assertEquals(1, h.counter.count)
    }

    @Test
    fun returningWithoutTargetIsIncomplete() {
        val h = Harness()
        h.feed(Pos.START, 40)
        h.feed(Pos.MID, 20)
        h.feed(Pos.START, 40)
        assertEquals(0, h.counter.count)
        assertTrue(h.events.contains(CycleEvent.Incomplete))
    }

    @Test
    fun targetWithoutReturnDoesNotCount() {
        val h = Harness()
        h.feed(Pos.START, 40)
        h.feed(Pos.TARGET, 10)
        h.feed(Pos.MID, 30) // never fully back to start
        assertEquals(0, h.counter.count)
        assertEquals(CyclePhase.TARGET_REACHED, h.counter.phase)
    }

    @Test
    fun singleFrameBlipsAreIgnored() {
        val h = Harness()
        h.feed(Pos.START, 40)
        h.feed(Pos.TARGET, 1)
        h.feed(Pos.START, 40)
        assertEquals(0, h.counter.count)
        assertEquals(CyclePhase.READY, h.counter.phase)
    }

    @Test
    fun longTrackingGapDiscardsRep() {
        val h = Harness()
        h.feed(Pos.START, 40)
        h.feed(Pos.TARGET, 6)
        h.feed(Pos.GONE, 60) // ~2 s
        assertTrue(h.events.contains(CycleEvent.TrackingLost))
        h.feed(Pos.START, 40)
        assertEquals(0, h.counter.count)
    }

    @Test
    fun tooFastIsNoise() {
        val h = Harness(CycleCounter(CycleConfig(minRepDurationMs = 2_000)))
        h.feed(Pos.START, 40)
        h.rep()
        assertEquals(0, h.counter.count)
    }
}
