package com.tsuyoku.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitDelaysTest {
    @Test
    fun unitsRollFastestAndHigherPlacesSlower() {
        val units = digitDurationMs(0)
        val tens = digitDurationMs(1)
        val hundreds = digitDurationMs(2)
        val thousands = digitDurationMs(3)
        assertTrue(units < tens && tens < hundreds && hundreds < thousands)
        assertEquals(170, units)
    }

    @Test
    fun changedDigitsAreFoundFromTheRight() {
        assertEquals(listOf(null, null, 0), digitDelays("120", "121"))
        assertEquals(listOf(0, 35), digitDelays("9", "10"))
    }
}
