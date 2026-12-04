package com.tsuyoku.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DragBlurTest {
    @Test fun slowDragsStaySharp() {
        assertEquals(0f, DragBlurMath.strength(3f))
        assertEquals(0f, DragBlurMath.strength(DragBlurMath.SHARP_UNTIL))
    }

    @Test fun fastDragsReachTheSubtleMaximumAndNoMore() {
        assertEquals(1f, DragBlurMath.strength(60f))
        assertTrue(DragBlurMath.MAX_DP <= 4f)
    }

    @Test fun strengthRampsGradually() {
        val a = DragBlurMath.strength(10f); val b = DragBlurMath.strength(16f); val c = DragBlurMath.strength(22f)
        assertTrue(a in 0.01f..0.99f && a < b && b < c)
    }

    @Test fun oneQuickPairDoesNotJumpToFull() {
        // From rest, a single 30 ms gap (33 steps/s) smooths to a partial rate, not full blur.
        val r = DragBlurMath.smoothRate(0f, 30)
        assertTrue(DragBlurMath.strength(r) < 1f)
        // A steady fast drag gets there.
        var rate = 0f
        repeat(8) { rate = DragBlurMath.smoothRate(rate, 30) }
        assertEquals(1f, DragBlurMath.strength(rate))
    }
}
