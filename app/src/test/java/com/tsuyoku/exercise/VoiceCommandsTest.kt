package com.tsuyoku.exercise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** NEXT2 8: offline voice commands on the rest screen, English and Hinglish. */
class VoiceCommandsTest {
    private val reps = VoiceCommands.Context(hold = false)
    private val hold = VoiceCommands.Context(hold = true)

    @Test
    fun restSteps() {
        assertEquals(VoiceCommand.Rest(10), VoiceCommands.parse("add 10 seconds", reps))
        assertEquals(VoiceCommand.Rest(-10), VoiceCommands.parse("10 seconds less", reps))
        assertEquals(VoiceCommand.Rest(10), VoiceCommands.parse("plus ten", reps))
        assertEquals(VoiceCommand.Rest(-10), VoiceCommands.parse("minus ten", reps))
        assertEquals(VoiceCommand.Rest(10), VoiceCommands.parse("ten more", reps))
        assertEquals(VoiceCommand.Rest(5), VoiceCommands.parse("add 5 seconds", reps))
        assertEquals(VoiceCommand.Rest(10), VoiceCommands.parse("das second aur", reps))
        assertEquals(VoiceCommand.Rest(-10), VoiceCommands.parse("10 second kam karo", reps))
        assertEquals(VoiceCommand.Rest(10), VoiceCommands.parse("rest ten more", hold))
    }

    @Test
    fun holdStepsOfFive() {
        assertEquals(VoiceCommand.Target(5), VoiceCommands.parse("add 5 seconds", hold))
        assertEquals(VoiceCommand.Target(-5), VoiceCommands.parse("5 less", hold))
        assertEquals(VoiceCommand.Rest(10), VoiceCommands.parse("add 10 seconds", hold))
    }

    @Test
    fun repStepsOfFiveOrOne() {
        assertEquals(VoiceCommand.Target(1), VoiceCommands.parse("one more rep", reps))
        assertEquals(VoiceCommand.Target(5), VoiceCommands.parse("five more reps", reps))
        assertEquals(VoiceCommand.Target(-5), VoiceCommands.parse("five less", reps))
        assertEquals(VoiceCommand.Target(-1), VoiceCommands.parse("one less rep", reps))
        assertEquals(VoiceCommand.Target(1), VoiceCommands.parse("ek rep aur", reps))
        assertEquals(VoiceCommand.Target(5), VoiceCommands.parse("paanch aur", reps))
    }

    @Test
    fun skipStartUndo() {
        assertEquals(VoiceCommand.SkipRest, VoiceCommands.parse("skip rest", reps))
        assertEquals(VoiceCommand.SkipRest, VoiceCommands.parse("skip karo", reps))
        assertEquals(VoiceCommand.Start, VoiceCommands.parse("start", reps))
        assertEquals(VoiceCommand.Undo, VoiceCommands.parse("undo", reps))
    }

    @Test
    fun neverGuessesAndNeverDoesDangerousThings() {
        assertNull(VoiceCommands.parse("what's the weather", reps))
        assertNull(VoiceCommands.parse("add seconds", reps)) // no number
        assertNull(VoiceCommands.parse("start a run", reps))
        assertNull(VoiceCommands.parse("start walk", reps))
        assertNull(VoiceCommands.parse("delete my workout", reps))
        assertNull(VoiceCommands.parse("add 7 seconds", reps)) // not a supported step
        assertNull(VoiceCommands.parse("", reps))
    }

    @Test
    fun clampsAndSaysWhyWhenRefused() {
        val lim = VoiceCommands.Limits(restMin = 30, restMax = 150, targetMin = 1, targetMax = 20)
        val ok = VoiceCommands.apply(VoiceCommand.Rest(10), rest = 60, target = 10, lim)
        assertEquals(70, ok.rest); assertEquals("Rest 70 seconds", ok.said); assertTrue(ok.changed)
        val low = VoiceCommands.apply(VoiceCommand.Rest(-10), rest = 30, target = 10, lim)
        assertEquals(30, low.rest); assertTrue(!low.changed); assertTrue(low.said.contains("30"))
        val high = VoiceCommands.apply(VoiceCommand.Target(5), rest = 60, target = 18, lim)
        assertEquals(20, high.target); assertTrue(high.said.contains("20"))
        val top = VoiceCommands.apply(VoiceCommand.Target(5), rest = 60, target = 20, lim)
        assertTrue(!top.changed); assertTrue(top.said.startsWith("Can't"))
    }
}
