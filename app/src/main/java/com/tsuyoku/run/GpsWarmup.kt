package com.tsuyoku.run

import android.location.Location
import android.os.Build

/**
 * The last few GPS-chip fixes the run screen saw before Start, so a new run can lock straight
 * away instead of spending its first seconds acquiring. They only help the filter find where you
 * are: they add no distance and no route. Main thread only.
 */
object GpsWarmup {
    data class Entry(val fix: GpsFix, val altitudeM: Double?)

    /** Fixes older than this at Start say nothing about where you are now. */
    const val MAX_AGE_MS = 5_000L
    private const val KEEP = 10
    private const val READY_FIXES = 3
    private const val READY_ACCURACY_M = 10f
    private const val GPS = "gps"

    private val fixes = ArrayDeque<Entry>()

    /** Keeps [fix] if it came from the GPS chip itself (not fused or network) and is new. */
    fun add(fix: GpsFix, provider: String?, altitudeM: Double? = null) {
        if (provider != GPS) return
        if (fixes.lastOrNull()?.let { fix.timeMs <= it.fix.timeMs } == true) return
        fixes.addLast(Entry(fix, altitudeM))
        while (fixes.size > KEEP) fixes.removeFirst()
    }

    fun recent(nowMs: Long): List<Entry> = fixes.filter { nowMs - it.fix.timeMs <= MAX_AGE_MS }

    /** The last three recent fixes are accurate, agree with each other and carry Doppler speed. */
    fun ready(nowMs: Long): Boolean {
        val last = recent(nowMs).takeLast(READY_FIXES).map { it.fix }
        return last.size == READY_FIXES &&
            last.all { it.accuracyM <= READY_ACCURACY_M && it.speedMps != null && it.speedAccMps != null } &&
            last.zipWithNext().all { (a, b) -> GpsSmoother.consistent(a, b, SmootherConfig().maxSpeedMps) }
    }

    fun clear() = fixes.clear()
}

/** A platform location as the tracker sees it; speed, its accuracy and bearing only if reported. */
fun Location.toGpsFix(): GpsFix = GpsFix(
    lat = latitude,
    lon = longitude,
    accuracyM = if (hasAccuracy()) accuracy else Float.MAX_VALUE,
    timeMs = elapsedRealtimeNanos / 1_000_000L,
    wallTimeMs = time,
    speedMps = if (hasSpeed()) speed else null,
    speedAccMps = if (Build.VERSION.SDK_INT >= 26 && hasSpeedAccuracy()) speedAccuracyMetersPerSecond else null,
    bearingDeg = if (hasBearing()) bearing else null,
    mock = if (Build.VERSION.SDK_INT >= 31) isMock else @Suppress("DEPRECATION") isFromMockProvider,
)
