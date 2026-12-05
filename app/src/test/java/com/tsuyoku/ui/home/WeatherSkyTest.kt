package com.tsuyoku.ui.home

import com.tsuyoku.data.WeatherSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Item 13: the sky only ever shows real weather. */
class WeatherSkyTest {
    @Test fun codesMapToSkies() {
        assertEquals(SkyCondition.CLEAR, SkyLooks.condition(1000, "Sunny"))
        assertEquals(SkyCondition.PARTLY, SkyLooks.condition(1003, null))
        assertEquals(SkyCondition.CLOUDY, SkyLooks.condition(1009, null))
        assertEquals(SkyCondition.FOG, SkyLooks.condition(1135, null))
        assertEquals(SkyCondition.DRIZZLE, SkyLooks.condition(1153, null))
        assertEquals(SkyCondition.RAIN, SkyLooks.condition(1195, null))
        assertEquals(SkyCondition.THUNDER, SkyLooks.condition(1276, null))
        assertEquals(SkyCondition.SNOW, SkyLooks.condition(1225, null))
    }

    @Test fun unknownCodesUseTheWordsAndNeverGuess() {
        assertEquals(SkyCondition.THUNDER, SkyLooks.condition(9999, "Patchy light rain with thunder"))
        assertEquals(SkyCondition.FOG, SkyLooks.condition(null, "Mist"))
        assertNull(SkyLooks.condition(9999, "Something new"))
        assertNull(SkyLooks.condition(null, null))
    }

    @Test fun noWeatherMeansAPlainStillSky() {
        val look = SkyLooks.of(null, sunUp = false)
        assertNull(look.condition)
        assertFalse(look.windy)
        assertFalse(look.animated)
        assertTrue(look.night)
    }

    @Test fun windAndNight() {
        val w = WeatherSnapshot(fetchedAtMs = 0, lat = 0.0, lon = 0.0, condition = "Clear", conditionCode = 1000, windKph = 35.0, isDay = false)
        val look = SkyLooks.of(w, sunUp = null)
        assertEquals(SkyCondition.CLEAR, look.condition)
        assertTrue(look.windy && look.night && look.animated)
        val calmDay = SkyLooks.of(w.copy(windKph = 10.0), sunUp = true)
        assertFalse(calmDay.windy || calmDay.night)
        // A clear, calm day has nothing moving: no frames are drawn for it.
        assertFalse(calmDay.animated)
        assertTrue(SkyLooks.of(w.copy(windKph = 10.0), sunUp = false).animated) // stars twinkle
    }

    @Test fun thunderGlowIsSoft() {
        // Sampled at 120 Hz, the glow never jumps by more than a small step between frames.
        var prev = SkyLooks.thunderGlow(0f)
        var peak = 0f
        for (i in 1..(120 * 15)) {
            val g = SkyLooks.thunderGlow(i / 120f)
            assertTrue("jump at $i", kotlin.math.abs(g - prev) < 0.06f)
            peak = maxOf(peak, g); prev = g
        }
        assertTrue(peak > 0.5f)
    }
}
