package com.tsuyoku.ui.home

import java.time.Instant
import java.time.LocalTime
import kotlin.math.roundToInt

/**
 * Where the sun and moon sit on Home's dial. Angles are degrees clockwise from the top:
 * -90 is the left horizon (rising), 0 the highest point, 90 the right horizon (setting) and 180
 * far below. A body is above the horizon for angles in [-90, 90).
 */
object SkyMath {
    private const val SYNODIC_MONTH = 29.530589

    private fun hours(t: LocalTime) = t.hour + t.minute / 60.0 + t.second / 3600.0

    /**
     * Angle at hour [h] for a body that rises at [rise] and sets at [set] (hours, 0-24; set may
     * be earlier than rise when it's up across midnight). Up time maps to -90..90, down time to
     * 90..270.
     */
    fun angle(h: Double, rise: Double, set: Double): Int {
        val up = ((set - rise) % 24 + 24) % 24
        val t = ((h - rise) % 24 + 24) % 24
        val a = if (up > 0 && t < up) -90 + 180 * t / up else 90 + 180 * (t - up) / (24 - up).coerceAtLeast(0.001)
        return a.roundToInt()
    }

    fun isUp(angle: Int): Boolean = angle in -90 until 90

    fun sunAngle(now: LocalTime, sunrise: LocalTime, sunset: LocalTime): Int = angle(hours(now), hours(sunrise), hours(sunset))

    /** From moonrise and moonset when both are known for today. */
    fun moonAngle(now: LocalTime, moonrise: LocalTime, moonset: LocalTime): Int = angle(hours(now), hours(moonrise), hours(moonset))

    /**
     * Fallback when moonrise or moonset is missing: the mockup's approximation, shifting the sun's
     * path by the moon's age (days since a known new moon, 6 Jan 2000 18:14 UTC).
     */
    fun moonAngleFromPhase(nowInstant: Instant, now: LocalTime, sunrise: LocalTime, sunset: LocalTime): Int {
        val days = (nowInstant.toEpochMilli() - Instant.parse("2000-01-06T18:14:00Z").toEpochMilli()) / 86_400_000.0
        val age = ((days % SYNODIC_MONTH) + SYNODIC_MONTH) % SYNODIC_MONTH
        val moonHour = ((hours(now) - age / SYNODIC_MONTH * 24 + 48) % 24 + 24) % 24
        return angle(moonHour, hours(sunrise), hours(sunset))
    }
}
