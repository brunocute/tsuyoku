package com.tsuyoku.ui.components

import org.junit.Assert.assertTrue
import org.junit.Test

class WheelLabelTest {
    @Test
    fun longLabelsShrinkShortOnesStayFullSize() {
        // Settings' step wheel: "10,000" in a 92 dp slot would clip at 34 sp, so it shrinks.
        assertTrue(92f / wheelLabelEms("10,000") < 34f)
        // Profile wheels keep their full size.
        assertTrue(104f / wheelLabelEms("72.5") >= 34f)
        assertTrue(104f / wheelLabelEms("5′ 11″") >= 34f)
        assertTrue(64f / wheelLabelEms("30") >= 34f)
    }
}
