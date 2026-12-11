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
        val json = """{"latitude":51.5,"longitude":-0.13,"timezone":"Europe/London",
            "current":{"time":"2026-12-03T09:15","temperature_2m":7.4,"relative_humidity_2m":81,"uv_index":1.0,"weather_code":61,"wind_speed_10m":14.0,"is_day":1},
            "daily":{"time":["2026-12-03"],"sunrise":["2026-12-03T07:50"],"sunset":["2026-12-03T15:53"]}}"""
        val w = WeatherParse.forecast(json, 51.51, -0.13, 0)
        assertNotNull(w)
        assertEquals(7.4, w!!.tempC!!, 1e-9)
        assertEquals(81, w.humidity)
        assertEquals("Light rain", w.condition)
        assertEquals(61, w.conditionCode)
        assertEquals(14.0, w.windKph!!, 1e-9)
        assertEquals(true, w.isDay)
        assertEquals("Europe/London", w.tzId)
        assertEquals(LocalTime.of(7, 50), WeatherParse.time(w.days.single().sunrise))
        assertEquals(LocalTime.of(15, 53), WeatherParse.time(w.days.single().sunset))
        val error = """{"error":true,"reason":"Latitude must be in range of -90 to 90."}"""
        assertNull(WeatherParse.forecast(error, 0.0, 0.0, 0))
        assertEquals("Latitude must be in range of -90 to 90.", WeatherParse.error(error))
    }
}
