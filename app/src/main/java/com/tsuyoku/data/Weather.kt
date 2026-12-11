package com.tsuyoku.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.tsuyoku.share.Solar
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.function.Consumer
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Sunrise, sunset, moonrise and moonset for one day, in the place's local time. */
@Serializable
data class AstroDay(
    val date: String,
    val sunrise: String? = null,
    val sunset: String? = null,
    val moonrise: String? = null,
    val moonset: String? = null,
)

/** A place picked by hand for the weather (FIXES.md item 6), from Open-Meteo's place search. */
@Serializable
data class WeatherPlace(
    val name: String,
    val region: String = "",
    val country: String = "",
    val lat: Double,
    val lon: Double,
) {
    /** "Leeds, West Yorkshire, United Kingdom", without empty or repeated parts. */
    val label: String get() = listOf(name, region, country).filter { it.isNotBlank() }.distinct().joinToString(", ")
}

/** The parts of a forecast that Home shows, cached in weather.json. */
@Serializable
data class WeatherSnapshot(
    val fetchedAtMs: Long,
    val lat: Double,
    val lon: Double,
    val tempC: Double? = null,
    val humidity: Int? = null,
    val uv: Double? = null,
    val condition: String? = null,
    val city: String? = null,
    val days: List<AstroDay> = emptyList(),
    /** The picked place's label when this forecast is for a place picked by hand. */
    val manual: String? = null,
    /** The place's time zone (e.g. "Asia/Tokyo"); sunrise and moonrise times are in it. Absent in older caches. */
    val tzId: String? = null,
    /** Item 13: WMO weather code, wind and day/night, for the live sky. */
    val conditionCode: Int? = null,
    val windKph: Double? = null,
    val isDay: Boolean? = null,
) {
    fun astro(date: LocalDate): AstroDay? = days.firstOrNull { it.date == date.toString() }

    /** The place's zone, or the phone's when unknown. */
    val zone: ZoneId get() = tzId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()

    /** Now at the place: what the sun and moon dial compares the place's astro times with. */
    fun localNow(now: Instant = Instant.now()): LocalDateTime = LocalDateTime.ofInstant(now, zone)

    /** True when the place keeps a different clock from the phone right now. */
    fun otherZone(now: Instant = Instant.now()): Boolean = zone.rules.getOffset(now) != ZoneId.systemDefault().rules.getOffset(now)
}

object WeatherParse {
    private val clock = DateTimeFormatter.ofPattern("hh:mm a", Locale.US)

    /** Astro times are kept as "06:42 AM"; anything else (e.g. "No moonrise") is null. */
    fun time(text: String?): LocalTime? = text?.trim()?.uppercase(Locale.US)?.let { runCatching { LocalTime.parse(it, clock) }.getOrNull() }

    fun format(time: LocalTime): String = clock.format(time)

    /** Rounds coordinates to 2 decimals (about 1 km) before they leave the phone. */
    fun round(v: Double): Double = (v * 100).roundToInt() / 100.0

    /** The words for a WMO weather code; null for codes that aren't in the table. */
    fun conditionText(code: Int, day: Boolean): String? = when (code) {
        0 -> if (day) "Sunny" else "Clear"
        1 -> if (day) "Mostly sunny" else "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61 -> "Light rain"
        63 -> "Rain"
        65 -> "Heavy rain"
        66, 67 -> "Freezing rain"
        71 -> "Light snow"
        73, 77 -> "Snow"
        75 -> "Heavy snow"
        80, 81 -> "Rain showers"
        82 -> "Heavy rain showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm with hail"
        else -> null
    }

    /**
     * Reads an Open-Meteo forecast; returns null if it isn't one (e.g. an error body). Sunrise and
     * sunset come with it; moonrise and moonset are worked out on the phone ([Solar.moonRiseSet]).
     */
    fun forecast(json: String, lat: Double, lon: Double, nowMs: Long): WeatherSnapshot? = runCatching {
        val root = AppJson.parseToJsonElement(json).jsonObject
        val current = root["current"]?.jsonObject ?: return null
        val tzId = root.str("timezone")?.takeIf { it.isNotBlank() }
        val zone = tzId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
        val daily = root["daily"]?.jsonObject
        fun list(key: String) = daily?.get(key)?.jsonArray.orEmpty().map { runCatching { it.jsonPrimitive.content }.getOrNull() }
        fun astroTime(iso: String?) = iso?.let { runCatching { format(LocalDateTime.parse(it).toLocalTime()) }.getOrNull() }
        val rises = list("sunrise")
        val sets = list("sunset")
        val days = list("time").mapIndexedNotNull { i, text ->
            val date = text?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapIndexedNotNull null
            val (moonrise, moonset) = Solar.moonRiseSet(date, lat, lon, zone)
            AstroDay(
                date = date.toString(),
                sunrise = astroTime(rises.getOrNull(i)),
                sunset = astroTime(sets.getOrNull(i)),
                moonrise = moonrise?.let { format(it) },
                moonset = moonset?.let { format(it) },
            )
        }
        fun num(key: String) = current[key]?.jsonPrimitive?.doubleOrNull
        val code = current["weather_code"]?.jsonPrimitive?.intOrNull
        val isDay = current["is_day"]?.jsonPrimitive?.intOrNull?.let { it == 1 }
        WeatherSnapshot(
            fetchedAtMs = nowMs,
            lat = lat,
            lon = lon,
            tempC = num("temperature_2m"),
            humidity = num("relative_humidity_2m")?.roundToInt(),
            uv = num("uv_index"),
            condition = code?.let { conditionText(it, isDay != false) },
            days = days,
            tzId = tzId,
            conditionCode = code,
            windKph = num("wind_speed_10m"),
            isDay = isDay,
        )
    }.getOrNull()

    /** Reads a place search: a list of places (empty for no matches or anything unexpected). */
    fun search(json: String): List<WeatherPlace> = runCatching {
        AppJson.parseToJsonElement(json).jsonObject["results"]?.jsonArray.orEmpty().mapNotNull { e ->
            val o = e.jsonObject
            val lat = o["latitude"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val lon = o["longitude"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            WeatherPlace(o.str("name") ?: return@mapNotNull null, o.str("admin1").orEmpty(), o.str("country").orEmpty(), lat, lon)
        }
    }.getOrDefault(emptyList())

    /** The service's error message, e.g. for a bad request. */
    fun error(json: String): String? = runCatching {
        AppJson.parseToJsonElement(json).jsonObject.str("reason")
    }.getOrNull()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonElement)?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
}

/** What Home's weather area should show. */
sealed interface WeatherState {
    /** Turned off in Settings: no requests are made. */
    data object Off : WeatherState
    /** The user hasn't asked for local weather (or location is off / refused). */
    data object NeedsLocation : WeatherState
    data object Loading : WeatherState
    data class Ready(val snapshot: WeatherSnapshot, val stale: Boolean) : WeatherState
    data class Failed(val message: String) : WeatherState
}

/**
 * Weather from Open-Meteo (no key, no account; free for non-commercial use): one forecast request
 * for the rounded location, cached for an hour and used offline when the network fails.
 */
class WeatherRepository(private val context: Context, private val cacheFile: File) {
    fun cached(): WeatherSnapshot? = runCatching { AppJson.decodeFromString(WeatherSnapshot.serializer(), cacheFile.readText()) }.getOrNull()

    /** The cached forecast only if it's for the current choice (the picked place, or current location). */
    fun cachedFor(place: WeatherPlace?): WeatherSnapshot? = cached()?.takeIf {
        if (place == null) it.manual == null else it.lat == place.lat && it.lon == place.lon
    }

    /**
     * Weather for [place] when one was picked by hand (no location needed), otherwise for the
     * phone's approximate location.
     */
    suspend fun load(force: Boolean = false, place: WeatherPlace? = null): WeatherState {
        val lat: Double
        val lon: Double
        if (place != null) {
            lat = place.lat
            lon = place.lon
        } else {
            if (!hasLocationPermission()) return WeatherState.NeedsLocation
            val location = currentLocation()
                ?: return cached()?.takeIf { it.manual == null }?.let { WeatherState.Ready(it, stale = true) }
                    ?: WeatherState.Failed("Couldn't find your location. Check that location is on.")
            lat = WeatherParse.round(location.latitude)
            lon = WeatherParse.round(location.longitude)
        }
        val now = System.currentTimeMillis()
        val cache = cached()
        // A cached forecast for another place is never shown, even offline.
        val sameCache = cache?.takeIf { it.lat == lat && it.lon == lon }
        if (!force && sameCache != null && now - sameCache.fetchedAtMs < CACHE_MS) {
            return WeatherState.Ready(cache, stale = false)
        }
        return withContext(Dispatchers.IO) {
            try {
                val url = URL(
                    "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                        "&current=temperature_2m,relative_humidity_2m,uv_index,weather_code,wind_speed_10m,is_day" +
                        "&daily=sunrise,sunset&timezone=auto&forecast_days=2",
                )
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 10_000
                }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()
                val snapshot = if (code in 200..299) WeatherParse.forecast(body, lat, lon, now)?.copy(manual = place?.label) else null
                if (snapshot != null) {
                    cacheFile.parentFile?.mkdirs()
                    cacheFile.writeText(AppJson.encodeToString(WeatherSnapshot.serializer(), snapshot))
                    // The sky widget shows this forecast; it never requests weather itself.
                    runCatching { com.tsuyoku.widgets.Widgets.refreshAll(context) }
                    WeatherState.Ready(snapshot, stale = false)
                } else {
                    sameCache?.let { WeatherState.Ready(it, stale = true) }
                        ?: WeatherState.Failed(WeatherParse.error(body)?.let { "Weather unavailable: $it" } ?: "Weather unavailable right now.")
                }
            } catch (e: Exception) {
                // Offline: keep showing the last forecast if there is one.
                sameCache?.let { WeatherState.Ready(it, stale = true) } ?: WeatherState.Failed("No connection, and no saved weather for this place yet.")
            }
        }
    }

    /** Places matching [query] from Open-Meteo's place search; null when the request failed. */
    suspend fun search(query: String): List<WeatherPlace>? = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        runCatching {
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val conn = (URL("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=8&language=en&format=json").openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()
            if (code in 200..299) WeatherParse.search(body) else null
        }.getOrNull()
    }

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** An approximate location: a recent known one, otherwise a fresh network fix. */
    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(): Location? {
        if (!hasLocationPermission()) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val known = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (known != null && System.currentTimeMillis() - known.time < 6 * 60 * 60 * 1000) return known
        if (Build.VERSION.SDK_INT >= 30) {
            // Ask each enabled provider for a fresh fix: fused (Android 12+), then network, then GPS.
            val providers = buildList {
                if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
                add(LocationManager.NETWORK_PROVIDER)
                add(LocationManager.GPS_PROVIDER)
            }.filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            for (provider in providers) {
                val fresh = withTimeoutOrNull(8_000) {
                    suspendCancellableCoroutine<Location?> { cont ->
                        lm.getCurrentLocation(provider, null, ContextCompat.getMainExecutor(context), Consumer { if (cont.isActive) cont.resume(it) })
                    }
                }
                if (fresh != null) return fresh
            }
        }
        return known
    }

    private companion object {
        /** Refreshed every hour; a forecast younger than this is reused. */
        const val CACHE_MS = 60L * 60 * 1000
    }
}
