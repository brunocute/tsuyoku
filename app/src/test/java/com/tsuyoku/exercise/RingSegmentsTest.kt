package com.tsuyoku.exercise

import org.junit.Assert.assertEquals
import org.junit.Test

class RingSegmentsTest {
    @Test
    fun oneSegmentPerRepUpToForty() {
        assertEquals(12, RingSegments.count(12, seconds = false))
        assertEquals(25f, RingSegments.sweep(12), 1e-4f) // 30° each, 5° gap
        assertEquals(40, RingSegments.count(40, seconds = false))
        // 12 segments and their gaps fill the circle exactly.
        val n = RingSegments.count(12, false)
        assertEquals(360f, n * (RingSegments.sweep(n) + RingSegments.GAP), 1e-3f)
    }

    @Test
    fun holdsAndBigTargetsAreOneRing() {
        assertEquals(1, RingSegments.count(60, seconds = true))
        assertEquals(1, RingSegments.count(41, seconds = false))
        assertEquals(1, RingSegments.count(0, seconds = false))
        assertEquals(360f, RingSegments.sweep(1), 0f)
    }
}
