package com.tsuyoku.trainer

import com.tsuyoku.data.AiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** NEXT2 2 and 3 mock people: coach visibility and when the after-set AI is skipped. */
class AiGateTest {
    @Test
    fun aiOffHidesTheCoachAndSaysWhy() {
        val r = CoachGate.blockReason(AiMode.OFF, hasWorkingModel = true, phoneCanRun = true)
        assertNotNull(r)
        assertTrue(r!!.contains("Off"))
    }

    @Test
    fun modelMissingHidesTheCoachWithTheSettingsLine() {
        assertEquals(CoachGate.NO_AI, CoachGate.blockReason(AiMode.AFTER_SETS, hasWorkingModel = false, phoneCanRun = false))
        assertTrue(CoachGate.blockReason(AiMode.ASK, hasWorkingModel = false, phoneCanRun = true)!!.startsWith(CoachGate.NO_AI))
    }

    @Test
    fun workingModelShowsTheCoach() {
        assertNull(CoachGate.blockReason(AiMode.AFTER_SETS, hasWorkingModel = true, phoneCanRun = true))
        assertNull(CoachGate.blockReason(AiMode.ASK, hasWorkingModel = true, phoneCanRun = false))
    }

    @Test
    fun hotPhoneSkipsTheAi() {
        assertTrue(AiRules.skipReason(thermal = 2, battery = 90, saver = false, charging = true, onlyCharging = false, onlyCool = false)!!.contains("warm"))
        assertTrue(AiRules.skipReason(thermal = 4, battery = 90, saver = false, charging = false, onlyCharging = false, onlyCool = false)!!.contains("warm"))
    }

    @Test
    fun lowBatteryOrSaverSkipsUnlessCharging() {
        assertNotNull(AiRules.skipReason(0, 15, saver = false, charging = false, onlyCharging = false, onlyCool = false))
        assertNull(AiRules.skipReason(0, 15, saver = false, charging = true, onlyCharging = false, onlyCool = false))
        assertTrue(AiRules.skipReason(0, 80, saver = true, charging = false, onlyCharging = false, onlyCool = false)!!.contains("saver"))
    }

    @Test
    fun userChoicesOnlyChargingAndOnlyCool() {
        assertNotNull(AiRules.skipReason(0, 80, saver = false, charging = false, onlyCharging = true, onlyCool = false))
        assertNull(AiRules.skipReason(0, 80, saver = false, charging = true, onlyCharging = true, onlyCool = false))
        assertNotNull(AiRules.skipReason(1, 80, saver = false, charging = false, onlyCharging = false, onlyCool = true))
        assertNull(AiRules.skipReason(1, 80, saver = false, charging = false, onlyCharging = false, onlyCool = false))
    }
}
