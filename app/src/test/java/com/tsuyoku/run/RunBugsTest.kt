package com.tsuyoku.run

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The suspected bugs from design/NEXT.md Phase 1, written against the tracker before the fix. */
class RunBugsTest {
    private val metresPerDegLat = 111_195.0
    private fun north(m: Double) = m / metresPerDegLat
    private fun fix(northM: Double, tSec: Double, acc: Float = 5f) = GpsFix(north(northM), 0.0, acc, (tSec * 1000).toLong())

    /** Bug 3: "now per km" keeps the old pace after you stop moving. */
    @Test
    fun currentPaceClearsAfterStopping() {
        val t = RunTracker()
        t.start(0)
        for (i in 0..60) t.onFix(fix(3.0 * i, i.toDouble()))
        // Standing still for 20 s with GPS wobble.
        for (i in 61..80) t.onFix(fix(180.0 + if (i % 2 == 0) 2.0 else -2.0, i.toDouble()))
        assertNull("pace after 20 s standing", t.currentPaceSecPerKm(80_000))
    }

    /** Bug 4: a bad first fix (150 m off, claiming 15 m accuracy) later adds a false 150 m jump. */
    @Test
    fun badFirstFixAddsNoJump() {
        val t = RunTracker()
        t.start(0)
        t.onFix(fix(-150.0, 0.0, acc = 15f))
        for (i in 1..200) t.onFix(fix(3.0 * i, i.toDouble()))
        assertTrue("distance ${t.distanceM}", t.distanceM in 570.0..630.0) // 3 m/s × 200 s = 600 m
    }

    /** Bug 5: with 10 m accuracy, walking adds a point only every ~10 m, so the line moves in chunks. */
    @Test
    fun walkingLineUpdatesSmoothly() {
        val t = RunTracker()
        t.start(0)
        for (i in 0..120) t.onFix(fix(1.3 * i, i.toDouble(), acc = 10f))
        val points = t.segments.sumOf { it.size }
        assertTrue("only $points route points in 120 s of walking", points >= 40)
        assertTrue("distance ${t.distanceM}", t.distanceM in 140.0..172.0) // 156 m
    }
}
