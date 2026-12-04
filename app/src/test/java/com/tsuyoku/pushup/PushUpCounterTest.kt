package com.tsuyoku.pushup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos

class PushUpCounterTest {

    private val frameMs = 33L

    /** Feeds angles at ~30 fps and records any events. */
    private class Harness(val counter: PushUpCounter = PushUpCounter()) {
        var t = 0L
        val events = mutableListOf<RepEvent>()
        fun feed(angles: List<Double?>, stepMs: Long = 33L) {
            for (a in angles) {
                counter.update(a, t)?.let(events::add)
                t += stepMs
            }
        }
    }

    private fun hold(angle: Double, frames: Int) = List(frames) { angle }

    /** Smooth cosine move between two angles. */
    private fun move(from: Double, to: Double, frames: Int) =
        List(frames) { i -> from + (to - from) * (1 - cos(PI * (i + 1) / frames)) / 2 }

    private fun rep(top: Double = 170.0, bottom: Double = 75.0) =
        move(top, bottom, 18) + hold(bottom, 4) + move(bottom, top, 18) + hold(top, 6)

    @Test
    fun countsFullReps() {
        val h = Harness()
        h.feed(hold(170.0, 40))
        repeat(5) { h.feed(rep()) }
        assertEquals(5, h.counter.count)
        assertEquals((1..5).toList(), h.events.filterIsInstance<RepEvent.Counted>().map { it.count })
    }

    @Test
    fun countedRepReportsBottomAngle() {
        val h = Harness()
        h.feed(hold(170.0, 40) + rep(bottom = 70.0))
        val counted = h.events.filterIsInstance<RepEvent.Counted>().single()
        assertTrue("bottom was ${counted.bottomAngleDeg}", counted.bottomAngleDeg in 68.0..80.0)
    }

    @Test
    fun shallowRepsAreNotCountedButReported() {
        val h = Harness()
        h.feed(hold(170.0, 40))
        repeat(3) { h.feed(rep(bottom = 105.0)) }
        assertEquals(0, h.counter.count)
        assertEquals(3, h.events.filterIsInstance<RepEvent.TooShallow>().size)
    }

    @Test
    fun repWithoutLockoutIsNotCountedUntilArmsStraighten() {
        val h = Harness()
        h.feed(hold(170.0, 40))
        // Down, only halfway up, down again, then full lockout = one rep.
        h.feed(move(170.0, 75.0, 18) + move(75.0, 135.0, 12) + move(135.0, 75.0, 12) + move(75.0, 170.0, 18) + hold(170.0, 6))
        assertEquals(1, h.counter.count)
    }

    @Test
    fun mustStartFromTop() {
        val h = Harness()
        // Starting at the bottom and pushing up is not a rep.
        h.feed(hold(75.0, 10) + move(75.0, 170.0, 18) + hold(170.0, 6))
        assertEquals(0, h.counter.count)
        h.feed(hold(170.0, 34)) // then hold the top for a second to arm
        h.feed(rep())
        assertEquals(1, h.counter.count)
    }

    @Test
    fun jitterAroundThresholdsDoesNotDoubleCount() {
        val h = Harness()
        val up = h.counter.config.upThresholdDeg
        val down = h.counter.config.downThresholdDeg
        // Hover around a threshold with ±8° noise, including irregular runs on each side.
        fun jitter(center: Double) = List(30) { i -> center + if ((i * 7) % 3 == 0) -8.0 else 8.0 }
        h.feed(hold(170.0, 40))
        repeat(3) {
            h.feed(move(170.0, up, 6) + jitter(up) + move(up, down, 18) + jitter(down))
            h.feed(move(down, 75.0, 6) + hold(75.0, 4) + move(75.0, down, 6) + jitter(down))
            h.feed(move(down, up, 18) + jitter(up) + move(up, 170.0, 6) + hold(170.0, 6))
        }
        assertEquals(3, h.counter.count)
        assertEquals(3, h.events.filterIsInstance<RepEvent.Counted>().size)
    }

    @Test
    fun singleFrameGlitchesAreIgnored() {
        val h = Harness()
        h.feed(hold(170.0, 40) + listOf(30.0) + hold(170.0, 40))
        assertEquals(RepPhase.UP, h.counter.phase)

        h.feed(move(170.0, 75.0, 18) + hold(75.0, 10) + listOf(178.0) + hold(75.0, 10))
        assertEquals(0, h.counter.count)
        assertEquals(RepPhase.DOWN, h.counter.phase)
    }

    @Test
    fun shortDropoutKeepsRepInProgress() {
        val h = Harness()
        h.feed(hold(170.0, 40) + move(170.0, 75.0, 18) + hold(75.0, 4))
        h.feed(List(10) { null }) // ~330 ms without a usable pose
        h.feed(move(75.0, 170.0, 18) + hold(170.0, 6))
        assertEquals(1, h.counter.count)
    }

    @Test
    fun longDropoutDiscardsRepInProgress() {
        val h = Harness()
        h.feed(hold(170.0, 40) + move(170.0, 75.0, 18) + hold(75.0, 4))
        h.feed(List(60) { null }) // ~2 s, longer than maxTrackingGapMs
        assertEquals(RepPhase.WAITING_FOR_TOP, h.counter.phase)
        assertTrue(h.events.contains(RepEvent.TrackingLost))

        h.feed(move(75.0, 170.0, 18) + hold(170.0, 6))
        assertEquals(0, h.counter.count)
        h.feed(rep())
        assertEquals(1, h.counter.count)
    }

    @Test
    fun losingTrackingAtTheTopIsNotReportedAsADiscardedRep() {
        val h = Harness()
        h.feed(hold(170.0, 40) + rep())
        h.feed(List(60) { null }) // walked out of frame after finishing a rep
        assertEquals(1, h.counter.count)
        assertTrue(h.events.none { it is RepEvent.TrackingLost })
    }

    @Test
    fun gapWithoutNullFramesAlsoResets() {
        val h = Harness()
        h.feed(hold(170.0, 40) + move(170.0, 75.0, 18) + hold(75.0, 4))
        h.t += 2_000
        h.feed(hold(170.0, 6))
        assertEquals(0, h.counter.count)
    }

    @Test
    fun worksAtLowFrameRate() {
        val h = Harness()
        val slow = 83L // ~12 fps
        h.feed(hold(170.0, 14), slow)
        repeat(4) { h.feed(move(170.0, 75.0, 8) + hold(75.0, 2) + move(75.0, 170.0, 8) + hold(170.0, 3), slow) }
        assertEquals(4, h.counter.count)
    }

    @Test
    fun resetClearsCountAndTracking() {
        val h = Harness()
        h.feed(hold(170.0, 40) + rep() + rep())
        assertEquals(2, h.counter.count)
        h.counter.reset()
        assertEquals(0, h.counter.count)
        assertEquals(RepPhase.WAITING_FOR_TOP, h.counter.phase)
        assertEquals(null, h.counter.smoothedAngleDeg)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvertedThresholds() {
        PushUpConfig(upThresholdDeg = 90.0, downThresholdDeg = 100.0)
    }

    @Test
    fun smootherRemovesSpikesAndConverges() {
        val s = AngleSmoother(timeConstantMs = 80.0)
        var t = 0L
        repeat(10) { s.add(160.0, t); t += frameMs }
        val afterSpike = s.add(20.0, t).also { t += frameMs }
        assertTrue("spike leaked: $afterSpike", afterSpike > 155.0)
        var v = 0.0
        repeat(20) { v = s.add(90.0, t); t += frameMs }
        assertEquals(90.0, v, 1.0)
    }
}
