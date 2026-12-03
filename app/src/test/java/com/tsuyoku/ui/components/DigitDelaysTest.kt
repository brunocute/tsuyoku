package com.tsuyoku.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class DigitDelaysTest {
    @Test
    fun higherPlacesMoveFirstAndLowerOnesTrail() {
        // 1999 -> 2000: thousands, hundreds, tens, ones, each later than the last.
        assertEquals(listOf(0, 55, 110, 165), digitDelays("1999", "2000"))
    }

    @Test
    fun unchangedDigitsStayStill() {
        assertEquals(listOf(null, null, 0), digitDelays("120", "121"))
        // 250 -> 300: hundreds then tens move; the ones stay.
        assertEquals(listOf(0, 55, null), digitDelays("250", "300"))
    }

    @Test
    fun newLeadingDigitRollsInFirst() {
        // 9 -> 10: the new tens place leads, the units follow.
        assertEquals(listOf(0, 55), digitDelays("9", "10"))
    }
}
