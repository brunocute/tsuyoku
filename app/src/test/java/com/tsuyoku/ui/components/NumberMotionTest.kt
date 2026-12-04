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
    fun leftmostFirstStaggered() {
        val p = NumberMotion.plan("1,234", "9,876")
        assertEquals((0..4).map { it * NumberMotion.STAGGER_MS }, p.map { it.delayMs })
        assertTrue(p.all { it.durationMs == NumberMotion.DIGIT_MS })
    }

    @Test
    fun changingLengthMovesEverything() {
        assertTrue(NumberMotion.plan("1,000", "999").all { it.moves })
        assertTrue(NumberMotion.plan("999", "1,000").all { it.moves })
        // Same zero, same place: it stays put and doesn't slide.
        assertFalse(NumberMotion.plan("6,920", "6,910").last().moves)
        assertEquals(0, NumberMotion.totalMs("12", "12"))
        assertEquals(4 * NumberMotion.STAGGER_MS + NumberMotion.ZERO_MS, NumberMotion.totalMs("999", "1,000"))
    }

    @Test
    fun zeroCarriesBetweenALoneZeroAndANumber() {
        // 1,110 to 0: the rightmost zero slides to the centre, solid; no second zero.
        assertEquals(4 to 0, NumberMotion.carry("1,110", "0"))
        val leaving = NumberMotion.plan("1,110", "0", leaving = true)
        assertTrue(leaving.last().hidden)
        assertFalse(leaving.first().hidden)
        val arriving = NumberMotion.plan("0", "1,110").single()
        assertTrue(arriving.carried)
        assertFalse(arriving.zeroSlide)
        assertEquals(NumberMotion.CARRY_MS, arriving.durationMs)
        // 0 to 6,910: the zero slides from the centre instead of from the leftmost place.
        assertEquals(0 to 4, NumberMotion.carry("0", "6,910"))
        val p = NumberMotion.plan("6,910", "0")
        assertTrue(p.last().carried)
        assertFalse(p.last().zeroSlide)
        assertTrue(NumberMotion.plan("0", "6,910", leaving = true).single().hidden)
        // No zero, or not a lone 0: no carry, normal rules.
        assertEquals(null, NumberMotion.carry("123", "0"))
        assertEquals(null, NumberMotion.carry("10", "20"))
        assertTrue(NumberMotion.plan("10", "9").last().zeroSlide)
    }
}
