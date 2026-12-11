package com.tsuyoku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class WeatherPlaceTest {
    @Test
    fun searchResultsParseAndBadBodiesGiveNothing() {
        // The shape of Open-Meteo's place search (documented fields only).
        val json = """{"results":[{"id":1,"name":"Kyoto","admin1":"Kyoto","country":"Japan","latitude":35.0,"longitude":135.75},
            {"id":2,"name":"Paris","admin1":"Ile-de-France","country":"France","latitude":48.87,"longitude":2.33},
            {"id":3,"name":"No coords"}]}"""
        val places = WeatherParse.search(json)
        assertEquals(2, places.size)
        assertEquals("Kyoto, Japan", places[0].label) // repeated region dropped
        assertEquals("Paris, Ile-de-France, France", places[1].label)
        assertEquals(35.0, places[0].lat, 1e-9)
        assertTrue(WeatherParse.search("""{"generationtime_ms":0.2}""").isEmpty())
        assertTrue(WeatherParse.search("not json").isEmpty())
    }

    @Test
    fun forecastKeepsThePlaceTimeZoneForSunAndMoon() {
        val json = """{"timezone":"Asia/Tokyo","current":{"temperature_2m":8.0,"weather_code":0},
            "daily":{"time":["2026-12-05"],"sunrise":["2026-12-05T06:51"],"sunset":["2026-12-05T16:45"]}}"""
        val w = WeatherParse.forecast(json, 35.0, 135.75, 0L)!!
        assertEquals("Asia/Tokyo", w.tzId)
        // 2026-12-04 22:00 UTC is 07:00 on the 5th in Kyoto: after that day's sunrise there.
        val now = Instant.parse("2026-12-04T22:00:00Z")
        assertEquals(LocalDateTime.of(2026, 12, 5, 7, 0), w.localNow(now))
        assertTrue(w.astro(w.localNow(now).toLocalDate()) != null)
        // Older caches (no tz) use the phone's zone.
        val old = w.copy(tzId = null)
        assertEquals(LocalDateTime.ofInstant(now, ZoneId.systemDefault()), old.localNow(now))
        assertFalse(old.otherZone(now))
    }

    @Test
    fun oldSettingsAndCachesLoadWithoutAPlace() {
        val s = AppJson.decodeFromString(AppSettings.serializer(), """{"setupDone":true,"weatherOn":true}""")
        assertNull(s.weatherPlace)
        val w = AppJson.decodeFromString(WeatherSnapshot.serializer(), """{"fetchedAtMs":1,"lat":51.5,"lon":-0.12,"city":"London"}""")
        assertNull(w.manual)
        assertNull(w.tzId)
        val picked = s.copy(weatherPlace = WeatherPlace("Kyoto", "Kyoto", "Japan", 35.0, 135.75))
        assertEquals(picked, AppJson.decodeFromString(AppSettings.serializer(), AppJson.encodeToString(AppSettings.serializer(), picked)))
    }
}
