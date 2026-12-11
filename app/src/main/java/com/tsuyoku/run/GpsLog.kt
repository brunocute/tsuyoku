package com.tsuyoku.run

import java.io.File
import java.util.Locale

/**
 * The raw GPS log kept for each run: every fix exactly as the phone reported it, before any
 * filtering. It stays in the app's private storage until you choose "Export raw GPS log", and
 * exported logs double as replay test fixtures (see app/src/test/resources/gps).
 *
 * Format: CSV with a `#` header line and these columns (empty = the phone didn't report it):
 * `elapsedMs,wallMs,lat,lon,accM,speedMps,speedAccMps,bearingDeg,altM,provider,satsUsed,cn0Top4,steps`
 * (older logs stop at `provider`).
 * Provider [GpsLog.WARMUP] marks fixes seen just before Start, which add no distance.
 */
object GpsLog {
    const val WARMUP = "warmup"
    const val HEADER = "# tsuyoku raw gps log v1\nelapsedMs,wallMs,lat,lon,accM,speedMps,speedAccMps,bearingDeg,altM,provider,satsUsed,cn0Top4,steps"

    fun line(fix: GpsFix, altitudeM: Double? = null, provider: String = ""): String = buildString {
        append(fix.timeMs).append(',')
        append(fix.wallTimeMs).append(',')
        append(String.format(Locale.US, "%.7f", fix.lat)).append(',')
        append(String.format(Locale.US, "%.7f", fix.lon)).append(',')
        append(num(fix.accuracyM)).append(',')
        append(num(fix.speedMps)).append(',')
        append(num(fix.speedAccMps)).append(',')
        append(num(fix.bearingDeg)).append(',')
        append(altitudeM?.let { String.format(Locale.US, "%.1f", it) } ?: "").append(',')
        append(provider.replace(",", "")).append(',')
        append(fix.satsUsed?.toString() ?: "").append(',')
        append(num(fix.cn0Top4)).append(',')
        append(fix.steps?.toString() ?: "")
    }

    /** Reads a log back into fixes, skipping comments, the column header and broken lines. */
    fun parse(text: String): List<GpsFix> = text.lineSequence().mapNotNull { raw ->
        val l = raw.trim()
        if (l.isEmpty() || l.startsWith("#") || l.startsWith("elapsedMs")) return@mapNotNull null
        val c = l.split(',')
        if (c.size < 5) return@mapNotNull null
        runCatching {
            GpsFix(
                lat = c[2].toDouble(),
                lon = c[3].toDouble(),
                accuracyM = c[4].toFloat(),
                timeMs = c[0].toLong(),
                wallTimeMs = c[1].toLong(),
                speedMps = c.getOrNull(5)?.toFloatOrNull(),
                speedAccMps = c.getOrNull(6)?.toFloatOrNull(),
                bearingDeg = c.getOrNull(7)?.toFloatOrNull(),
                warmup = c.getOrNull(9) == WARMUP,
                satsUsed = c.getOrNull(10)?.toIntOrNull(),
                cn0Top4 = c.getOrNull(11)?.toFloatOrNull(),
                steps = c.getOrNull(12)?.toLongOrNull(),
            )
        }.getOrNull()
    }.toList()

    /** Appends lines to a run's log file, creating it with the header first. */
    class Writer(val file: File) {
        init {
            file.parentFile?.mkdirs()
            if (!file.exists()) file.writeText(HEADER + "\n")
        }

        fun append(fix: GpsFix, altitudeM: Double?, provider: String) {
            runCatching { file.appendText(line(fix, altitudeM, provider) + "\n") }
        }
    }

    private fun num(v: Float?): String = v?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f", it) } ?: ""

    /**
     * Replays fixes through a fresh tracker, as a run that starts at the first fix after any
     * warm-up ones. [onFix] hears whether each fix of the run was accepted.
     */
    fun replay(fixes: List<GpsFix>, tracker: RunTracker = RunTracker(), onFix: (GpsFix, Boolean) -> Unit = { _, _ -> }): RunTracker {
        if (fixes.isEmpty()) return tracker
        tracker.start((fixes.firstOrNull { !it.warmup } ?: fixes.first()).timeMs)
        for (f in fixes) if (f.warmup) tracker.prime(f) else onFix(f, tracker.onFix(f))
        tracker.stop(fixes.last().timeMs)
        return tracker
    }
}
