package com.tsuyoku.ui.home

import com.tsuyoku.data.WeatherParse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalTime

class SkyMathTest {
    private val rise = LocalTime.of(6, 42)
    private val set = LocalTime.of(17, 55)

    @Test
    fun sunRisesOnTheLeftPeaksAtTheTopAndSetsOnTheRight() {
        assertEquals(-90, SkyMath.sunAngle(rise, rise, set))
        assertEquals(90, SkyMath.sunAngle(set, rise, set))
        val noonish = LocalTime.of(12, 18, 30) // halfway between rise and set
        assertEquals(0, SkyMath.sunAngle(noonish, rise, set))
        assertTrue(SkyMath.isUp(SkyMath.sunAngle(LocalTime.of(9, 0), rise, set)))
    }

    @Test
    fun atNightTheSunGoesUnderneath() {
        val midnight = SkyMath.sunAngle(LocalTime.of(0, 18, 30), rise, set) // halfway through the night
        assertEquals(180, midnight)
        assertFalse(SkyMath.isUp(midnight))
        assertFalse(SkyMath.isUp(SkyMath.sunAngle(LocalTime.of(20, 0), rise, set)))
    }

    @Test
    fun moonUpAcrossMidnightIsHandled() {
        // Rises 21:00, sets 09:00 the next morning.
        val mr = LocalTime.of(21, 0)
        val ms = LocalTime.of(9, 0)
        assertEquals(0, SkyMath.moonAngle(LocalTime.of(3, 0), mr, ms))
        assertTrue(SkyMath.isUp(SkyMath.moonAngle(LocalTime.of(23, 0), mr, ms)))
        assertFalse(SkyMath.isUp(SkyMath.moonAngle(LocalTime.of(14, 0), mr, ms)))
    }

    @Test
    fun phaseFallbackPutsANewMoonWithTheSun() {
        // A new moon (age ~0) follows the sun's path.
        val newMoon = Instant.parse("2000-01-06T18:14:00Z")
        val t = LocalTime.of(12, 18, 30)
        assertEquals(SkyMath.sunAngle(t, rise, set), SkyMath.moonAngleFromPhase(newMoon, t, rise, set))
    }

    @Test
    fun astroTimesParseAndMissingOnesAreNull() {
        assertEquals(LocalTime.of(6, 42), WeatherParse.time("06:42 AM"))
        assertEquals(LocalTime.of(17, 55), WeatherParse.time("05:55 PM"))
        assertNull(WeatherParse.time("No moonrise"))
        assertNull(WeatherParse.time(null))
    }

    @Test
    fun coordinatesAreRoundedToTwoDecimals() {
        assertEquals(51.51, WeatherParse.round(51.50735), 1e-9)
        assertEquals(-0.13, WeatherParse.round(-0.12776), 1e-9)
    }

    @Test
    fun forecastBodyParses() {
        val json = """{"location":{"name":"London","localtime":"2026-12-03 9:15"},
            "current":{"temp_c":7.4,"humidity":81,"uv":1.0,"condition":{"text":"Light rain","code":1183}},
            "forecast":{"forecastday":[{"date":"2026-12-03","astro":{"sunrise":"07:50 AM","sunset":"03:53 PM","moonrise":"No moonrise","moonset":"11:20 AM"}}]}}"""
        val w = WeatherParse.forecast(json, 51.51, -0.13, 0)
        assertNotNull(w)
        assertEquals("London", w!!.city)
        assertEquals(7.4, w.tempC!!, 1e-9)
        assertEquals(81, w.humidity)
        assertEquals("Light rain", w.condition)
        assertEquals("No moonrise", w.days.single().moonrise)
        assertNull(WeatherParse.forecast("""{"error":{"code":2006,"message":"API key provided is invalid."}}""", 0.0, 0.0, 0))
        assertEquals("API key provided is invalid.", WeatherParse.error("""{"error":{"code":2006,"message":"API key provided is invalid."}}"""))
    }
}
