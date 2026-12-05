package com.tsuyoku.ui.eggs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class EggsTest {
    @Test fun sevenTapsWithinTheWindow() {
        val c = TapCounter(7, 3_000)
        assertFalse((0 until 6).any { c.tap(it * 100L) })
        assertTrue(c.tap(700))
        // Slow taps never add up.
        val slow = TapCounter(7, 3_000)
        assertFalse((0 until 20).any { slow.tap(it * 1_000L) })
    }

    @Test fun upUpDownDown() {
        val s = SwipeCode()
        assertFalse(s.swipe(0f, -100f)); assertFalse(s.swipe(0f, -90f)); assertFalse(s.swipe(0f, 80f))
        assertTrue(s.swipe(5f, 120f))
        val wrong = SwipeCode()
        listOf(0f to -100f, 100f to 0f, 0f to 100f, 0f to 100f).forEach { (x, y) -> assertFalse(wrong.swipe(x, y)) }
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

    @Test fun goldCapNeedsSevenStraightDays() {
        val today = LocalDate.of(2026, 12, 5)
        val met = (0L..6L).map { today.minusDays(it) }.toSet()
        assertTrue(Eggs.goldCap(today) { it in met })
        // Today not done yet: the 7 days up to yesterday still count.
        val upToYesterday = (1L..7L).map { today.minusDays(it) }.toSet()
        assertTrue(Eggs.goldCap(today) { it in upToYesterday })
        assertFalse(Eggs.goldCap(today) { it in met - today.minusDays(3) })
    }

    @Test fun wishTimes() {
        assertTrue(Eggs.wishTime(11, 11)); assertTrue(Eggs.wishTime(23, 11))
        assertFalse(Eggs.wishTime(11, 12)); assertEquals(false, Eggs.wishTime(1, 11))
    }
}
