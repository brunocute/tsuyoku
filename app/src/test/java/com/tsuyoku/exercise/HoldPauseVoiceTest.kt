package com.tsuyoku.exercise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** NEXT2 9: spoken reasons for hold pauses. */
class HoldPauseVoiceTest {
    private fun run(v: HoldPauseVoice, from: Long, to: Long, holding: Boolean, reason: String?, step: Long = 100): List<HoldCue> =
        (from until to step step).mapNotNull { v.onFrame(it, holding, reason) }

    @Test
    fun eachReasonFires() {
        val cases = mapOf(
            "Hips are sagging, lift them in line" to "Paused. Your hips dropped.",
            "Show your knees and ankles" to "Paused. I can't see your legs.",
            "Grab the bar and hang still for a moment" to "Paused. Hands off the bar.",
            "Step back so your whole body fits" to "Paused. Move back a little.",
            "Back on the wall" to "Paused. Back off the wall.",
            "Hips are too high, lower them in line" to "Paused. Your hips are too high.",
        )
        for ((why, said) in cases) {
            val v = HoldPauseVoice()
            run(v, 0, 2_000, true, null)
            val cues = run(v, 2_000, 3_000, false, why)
            assertEquals(why, said, cues.single().text)
        }
    }

    @Test
    fun needsHalfASecondOfBadFormAndNoChatterOnFlicker() {
        val v = HoldPauseVoice()
        run(v, 0, 2_000, true, null)
        // 300 ms bad, then good again, many times: never paused.
        var t = 2_000L
        val cues = mutableListOf<HoldCue>()
        repeat(10) {
            cues += run(v, t, t + 300, false, "Hips are sagging, lift them in line"); t += 300
            cues += run(v, t, t + 300, true, null); t += 300
        }
        assertTrue(cues.isEmpty())
    }

    @Test
    fun resumedAfterPauseAndAtMostOnceEveryFewSeconds() {
        val v = HoldPauseVoice()
        run(v, 0, 2_000, true, null)
        val a = run(v, 2_000, 3_000, false, "Hips are sagging, lift them in line")
        val b = run(v, 3_000, 4_000, true, null)
        assertEquals("Resumed", b.single().text)
        // Breaks again straight away: shown on screen but not spoken again so soon.
        val c = run(v, 4_000, 5_000, false, "Hips are sagging, lift them in line")
        assertEquals(1, a.size)
        assertTrue(c.isEmpty() || !c.single().speak)
    }

    @Test
    fun muteKeepsTheTextButNotTheVoice() {
        val v = HoldPauseVoice(muted = { true })
        run(v, 0, 2_000, true, null)
        val cue = run(v, 2_000, 3_000, false, "Hips are sagging, lift them in line").single()
        assertEquals("Paused. Your hips dropped.", cue.text)
        assertFalse(cue.speak)
    }

    @Test
    fun pausesAreLoggedAndExcludedFromTheTotal() {
        val v = HoldPauseVoice()
        run(v, 0, 2_000, true, null)
        run(v, 2_000, 3_500, false, "Hips are sagging, lift them in line")
        run(v, 3_500, 6_000, true, null)
        val p = v.pauses.single()
        assertEquals("Your hips dropped", p.reason)
        assertTrue(p.endMs!! - p.startMs in 1_000..2_000)
        assertEquals(6_000L - (p.endMs!! - p.startMs), v.heldMs(0, 6_000), 300.0.toLong().toDouble())
    }

    @Test
    fun beforeTheHoldStartsNothingIsSaid() {
        val v = HoldPauseVoice()
        assertNull(v.onFrame(0, false, "Turn side-on so your shoulders, hips and ankles are in frame"))
        assertTrue(run(v, 0, 3_000, false, "Turn side-on").isEmpty())
    }

    private fun assertEquals(expected: Long, actual: Long, delta: Double) = org.junit.Assert.assertEquals(expected.toDouble(), actual.toDouble(), delta)
}
