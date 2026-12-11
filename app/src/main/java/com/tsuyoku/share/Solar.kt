package com.tsuyoku.share

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Where the sun and moon were at a moment (item 10's sky card), worked out on the phone with no
 * network: the sun's altitude from the standard low-precision solar formulas (good to well under
 * a degree), sunrise and sunset by scanning that local day, and the moon's phase from its age.
 */
object Solar {
    private const val SYNODIC_MONTH = 29.530589
    private const val NEW_MOON_MS = 947_182_440_000L // 6 Jan 2000 18:14 UTC
    /** The sun counts as up from this altitude (refraction and its radius). */
    const val HORIZON = -0.833

    private fun rad(d: Double) = d * PI / 180
    private fun deg(r: Double) = r * 180 / PI

    /** The sun's altitude above the horizon, degrees, at [ms] seen from [lat], [lon]. */
    fun altitude(ms: Long, lat: Double, lon: Double): Double {
        val d = ms / 86_400_000.0 + 2_440_587.5 - 2_451_545.0
        val g = rad((357.529 + 0.98560028 * d) % 360)
        val q = (280.459 + 0.98564736 * d) % 360
        val l = rad(q + 1.915 * sin(g) + 0.020 * sin(2 * g))
        val e = rad(23.439 - 0.00000036 * d)
        val ra = atan2(cos(e) * sin(l), cos(l))
        val dec = asin(sin(e) * sin(l))
        val gmst = (18.697374558 + 24.06570982441908 * d) % 24
        val h = rad(gmst * 15 + lon) - ra
        return deg(asin(sin(rad(lat)) * sin(dec) + cos(rad(lat)) * cos(dec) * cos(h)))
    }

    /** Sunrise and sunset (epoch ms) on the local day of [ms]; null when the sun doesn't cross the horizon. */
    fun riseSet(ms: Long, lat: Double, lon: Double, zone: ZoneId): Pair<Long, Long>? {
        val start = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        val step = 5 * 60_000L
        var rise: Long? = null
        var set: Long? = null
        var prev = altitude(start, lat, lon) - HORIZON
        var t = start + step
        while (t <= start + 86_400_000L) {
            val now = altitude(t, lat, lon) - HORIZON
            if (prev < 0 && now >= 0 && rise == null) rise = t - (step * now / (now - prev)).toLong()
            if (prev >= 0 && now < 0) set = t - (step * now / (now - prev)).toLong()
            prev = now
            t += step
        }
        return if (rise != null && set != null && set > rise) rise to set else null
    }

    /**
     * Where the sun is on the card's arc: 0 at sunrise, 1 at sunset, outside 0..1 at night. With
     * no rise or set that day (polar day or night), 0.5 when up, -0.5 when down.
     */
    fun dayFraction(ms: Long, lat: Double, lon: Double, zone: ZoneId): Double {
        val rs = riseSet(ms, lat, lon, zone) ?: return if (altitude(ms, lat, lon) > HORIZON) 0.5 else -0.5
        return (ms - rs.first).toDouble() / (rs.second - rs.first)
    }

    /** The moon counts as up from this altitude (its parallax, less refraction and its radius). */
    private const val MOON_HORIZON = 0.133

    /** The moon's altitude, degrees, from the low-precision lunar position (good to a degree or so). */
    fun moonAltitude(ms: Long, lat: Double, lon: Double): Double {
        val d = ms / 86_400_000.0 + 2_440_587.5 - 2_451_545.0
        val l = rad((218.316 + 13.176396 * d) % 360 + 6.289 * sin(rad((134.963 + 13.064993 * d) % 360)))
        val b = rad(5.128 * sin(rad((93.272 + 13.229350 * d) % 360)))
        val e = rad(23.439 - 0.00000036 * d)
        val ra = atan2(sin(l) * cos(e) - tan(b) * sin(e), cos(l))
        val dec = asin(sin(b) * cos(e) + cos(b) * sin(e) * sin(l))
        val gmst = (18.697374558 + 24.06570982441908 * d) % 24
        val h = rad(gmst * 15 + lon) - ra
        return deg(asin(sin(rad(lat)) * sin(dec) + cos(rad(lat)) * cos(dec) * cos(h)))
    }

    /**
     * Moonrise and moonset on the local [date]; either is null on days the moon doesn't rise or
     * set (about one day a month for each).
     */
    fun moonRiseSet(date: LocalDate, lat: Double, lon: Double, zone: ZoneId): Pair<LocalTime?, LocalTime?> {
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val step = 5 * 60_000L
        var rise: Long? = null
        var set: Long? = null
        var prevT = start
        var prev = moonAltitude(start, lat, lon) - MOON_HORIZON
        while (prevT < end) {
            val t = minOf(prevT + step, end)
            val now = moonAltitude(t, lat, lon) - MOON_HORIZON
            fun cross() = t - ((t - prevT) * now / (now - prev)).toLong()
            if (prev < 0 && now >= 0 && rise == null) rise = cross()
            if (prev >= 0 && now < 0 && set == null) set = cross()
            prev = now
            prevT = t
        }
        fun local(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() }
        return local(rise) to local(set)
    }

    /** Moon age as a fraction of the cycle: 0 new, 0.5 full. */
    fun moonAge(ms: Long): Double {
        val days = (ms - NEW_MOON_MS) / 86_400_000.0
        return ((days % SYNODIC_MONTH) + SYNODIC_MONTH) % SYNODIC_MONTH / SYNODIC_MONTH
    }

    /** How much of the moon is lit, 0..1. */
    fun moonLit(ms: Long): Double = (1 - cos(2 * PI * moonAge(ms))) / 2

    /** Rough place from the time zone alone, when nothing better is known (longitude from the offset). */
    fun guess(ms: Long, zone: ZoneId): Pair<Double, Double> {
        val offsetH = zone.rules.getOffset(Instant.ofEpochMilli(ms)).totalSeconds / 3600.0
        return 25.0 to offsetH * 15
    }
}
