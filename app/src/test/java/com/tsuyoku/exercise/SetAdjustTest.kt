package com.tsuyoku.exercise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetAdjustTest {
    @Test fun plusTwoRepsAndTenSeconds() {
        assertEquals(12, SetAdjust.plus(10, seconds = false, teen = false))
        assertEquals(40, SetAdjust.plus(30, seconds = true, teen = false))
    }

    @Test fun teenCapsStopPlus() {
        assertEquals(15, SetAdjust.plus(14, seconds = false, teen = true))
        assertEquals(15, SetAdjust.plus(15, seconds = false, teen = true))
        assertFalse(SetAdjust.canPlus(15, seconds = false, teen = true))
        assertEquals(45, SetAdjust.plus(40, seconds = true, teen = true))
        assertTrue(SetAdjust.canPlus(15, seconds = false, teen = false))
    }

    @Test fun plusNeverLowersATargetAlreadyPastTheCap() {
        assertEquals(20, SetAdjust.plus(20, seconds = false, teen = true))
    }

    @Test fun doneUsesWhatWasManagedAtLeastOne() {
        assertEquals(7, SetAdjust.afterDone(7))
        assertEquals(1, SetAdjust.afterDone(0))
    }

    @Test fun adultLimits() {
        assertEquals(200, SetAdjust.plus(199, seconds = false, teen = false))
        assertEquals(600, SetAdjust.plus(600, seconds = true, teen = false))
    }
}
