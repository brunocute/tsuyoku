package com.tsuyoku.ui.eggs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EggsTest {
    @Test fun sevenTapsWithinTheWindow() {
        val c = TapCounter(7, 3_000)
        assertFalse((0 until 6).any { c.tap(it * 100L) })
        assertTrue(c.tap(700))
        // Slow taps never add up.
        val slow = TapCounter(7, 3_000)
        assertFalse((0 until 20).any { slow.tap(it * 1_000L) })
    }

    @Test fun lucky777MatchesTheShownDistance() {
        assertTrue(Eggs.lucky777(7_770.0)); assertTrue(Eggs.lucky777(7_774.9)); assertTrue(Eggs.lucky777(7_765.0))
        assertFalse(Eggs.lucky777(7_764.9)); assertFalse(Eggs.lucky777(7_775.1)); assertFalse(Eggs.lucky777(777.0))
    }

    @Test fun hundredthPushUpOnce() {
        assertTrue(Eggs.hundredth(90, 10, 9))
        assertFalse(Eggs.hundredth(90, 11, 10)) // already past
        assertTrue(Eggs.hundredth(0, 100, 99))
        assertFalse(Eggs.hundredth(120, 1, 0))  // passed 100 in an earlier set
    }

    @Test fun wishTimes() {
        assertTrue(Eggs.wishTime(11, 11)); assertTrue(Eggs.wishTime(23, 11))
        assertFalse(Eggs.wishTime(11, 12)); assertEquals(false, Eggs.wishTime(1, 11))
    }
}
