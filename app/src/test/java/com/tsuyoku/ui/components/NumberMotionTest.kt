package com.tsuyoku.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NumberMotionTest {
    @Test
    fun loneZeroChangesLikeAnyDigit() {
        val p = NumberMotion.plan("0", "1")
        assertTrue(p.single().moves)
        assertFalse(p.single().zeroSlide)
    }

    @Test
    fun unitsZeroInsideALargerNumberSlides() {
        assertTrue(NumberMotion.plan("10", "9").last().zeroSlide)   // 10 arriving
        assertTrue(NumberMotion.plan("430", "431").last().zeroSlide) // 430 leaving
        val p = NumberMotion.plan("6,910", "6,909")
        assertTrue(p.last().zeroSlide)
        assertEquals(NumberMotion.ZERO_MS, p.last().durationMs)
        // Unchanged places stay still; comma included.
        assertEquals(listOf(false, false, false, true, true), p.map { it.moves })
    }

    @Test
    fun leftmostFirstEightyMsApart() {
        val p = NumberMotion.plan("1,234", "9,876")
        assertEquals(listOf(0, 80, 160, 240, 320), p.map { it.delayMs })
        assertTrue(p.all { it.durationMs == NumberMotion.DIGIT_MS })
    }

    @Test
    fun changingLengthMovesEverything() {
        assertTrue(NumberMotion.plan("1,000", "999").all { it.moves })
        assertTrue(NumberMotion.plan("999", "1,000").all { it.moves })
        // Same zero, same place: it stays put and doesn't slide.
        assertFalse(NumberMotion.plan("6,920", "6,910").last().moves)
        assertEquals(0, NumberMotion.totalMs("12", "12"))
        assertEquals(4 * 80 + NumberMotion.ZERO_MS, NumberMotion.totalMs("999", "1,000"))
    }
}
