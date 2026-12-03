package com.tsuyoku.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.tsuyoku.BuildConfig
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
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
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

/** The parts of a WeatherAPI.com forecast that Home shows, cached in weather.json. */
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
) {
    fun astro(date: LocalDate): AstroDay? = days.firstOrNull { it.date == date.toString() }
}

object WeatherParse {
    private val clock = DateTimeFormatter.ofPattern("hh:mm a", Locale.US)

    /** WeatherAPI gives astro times like "06:42 AM"; anything else (e.g. "No moonrise") is null. */
    fun time(text: String?): LocalTime? = text?.trim()?.uppercase(Locale.US)?.let { runCatching { LocalTime.parse(it, clock) }.getOrNull() }

    /** Rounds coordinates to 2 decimals (about 1 km) before they leave the phone. */
    fun round(v: Double): Double = (v * 100).roundToInt() / 100.0

    /** Reads forecast.json; returns null if it isn't a forecast (e.g. an error body). */
    fun forecast(json: String, lat: Double, lon: Double, nowMs: Long): WeatherSnapshot? = runCatching {
        val root = AppJson.parseToJsonElement(json).jsonObject
        val current = root["current"]?.jsonObject ?: return null
        val location = root["location"]?.jsonObject
        val days = root["forecast"]?.jsonObject?.get("forecastday")?.jsonArray.orEmpty().mapNotNull { d ->
            val day = d.jsonObject
            val astro = day["astro"]?.jsonObject
            AstroDay(
                date = day.str("date") ?: return@mapNotNull null,
                sunrise = astro?.str("sunrise"),
                sunset = astro?.str("sunset"),
                moonrise = astro?.str("moonrise"),
                moonset = astro?.str("moonset"),
            )
        }
        WeatherSnapshot(
            fetchedAtMs = nowMs,
            lat = lat,
            lon = lon,
            tempC = current["temp_c"]?.jsonPrimitive?.doubleOrNull,
            humidity = current["humidity"]?.jsonPrimitive?.intOrNull,
            uv = current["uv"]?.jsonPrimitive?.doubleOrNull,
            condition = current["condition"]?.jsonObject?.str("text"),
            city = location?.str("name")?.takeIf { it.isNotBlank() },
            days = days,
        )
    }.getOrNull()

    /** The API's error message, e.g. for an invalid key. */
    fun error(json: String): String? = runCatching {
        AppJson.parseToJsonElement(json).jsonObject["error"]?.jsonObject?.str("message")
    }.getOrNull()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonElement)?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
}

/** What Home's weather area should show. */
sealed interface WeatherState {
    /** Turned off in Settings: no requests are made. */
    data object Off : WeatherState
    /** No API key was built into the app. */
    data object NotSetUp : WeatherState
    /** The user hasn't asked for local weather (or location is off / refused). */
    data object NeedsLocation : WeatherState
    data object Loading : WeatherState
    data class Ready(val snapshot: WeatherSnapshot, val stale: Boolean) : WeatherState
    data class Failed(val message: String) : WeatherState
}

/**
 * Weather from WeatherAPI.com: one forecast.json request (days=2) for the rounded location,
 * refreshed hourly (cached for an hour) and used offline when the network fails.
 */
class WeatherRepository(private val context: Context, private val cacheFile: File) {
    val hasKey: Boolean get() = BuildConfig.WEATHER_API_KEY.isNotBlank()

    fun cached(): WeatherSnapshot? = runCatching { AppJson.decodeFromString(WeatherSnapshot.serializer(), cacheFile.readText()) }.getOrNull()

    suspend fun load(force: Boolean = false): WeatherState {
        if (!hasKey) return WeatherState.NotSetUp
        if (!hasLocationPermission()) return WeatherState.NeedsLocation
        val location = currentLocation()
            ?: return cached()?.let { WeatherState.Ready(it, stale = true) }
                ?: WeatherState.Failed("Couldn't find your location. Check that location is on.")
        val lat = WeatherParse.round(location.latitude)
        val lon = WeatherParse.round(location.longitude)
        val now = System.currentTimeMillis()
        val cache = cached()
        if (!force && cache != null && cache.lat == lat && cache.lon == lon && now - cache.fetchedAtMs < CACHE_MS) {
            return WeatherState.Ready(cache, stale = false)
        }
        return withContext(Dispatchers.IO) {
            try {
                val q = URLEncoder.encode("$lat,$lon", "UTF-8")
                val url = URL("https://api.weatherapi.com/v1/forecast.json?key=${BuildConfig.WEATHER_API_KEY}&q=$q&days=2&aqi=no&alerts=no")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 10_000
                }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()
                val snapshot = if (code in 200..299) WeatherParse.forecast(body, lat, lon, now) else null
                if (snapshot != null) {
                    cacheFile.parentFile?.mkdirs()
                    cacheFile.writeText(AppJson.encodeToString(WeatherSnapshot.serializer(), snapshot))
                    // The sky widget shows this forecast; it never requests weather itself.
                    runCatching { com.tsuyoku.widgets.Widgets.refreshAll(context) }
                    WeatherState.Ready(snapshot, stale = false)
                } else {
                    cache?.let { WeatherState.Ready(it, stale = true) }
                        ?: WeatherState.Failed(WeatherParse.error(body)?.let { "Weather unavailable: $it" } ?: "Weather unavailable right now.")
                }
            } catch (e: Exception) {
                // Offline: keep showing the last forecast if there is one.
                cache?.let { WeatherState.Ready(it, stale = true) } ?: WeatherState.Failed("No connection, and no saved weather yet.")
            }
        }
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
