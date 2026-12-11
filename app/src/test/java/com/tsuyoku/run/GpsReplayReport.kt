package com.tsuyoku.run

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Replays every CSV in src/test/resources/gps through [RunTracker] and writes a table of what it
 * got to build/reports/gps-replay.md (also printed). No accuracy asserts: those are in
 * [GpsReplayTest]. A fixture states its true distance in a `# expected_m=1000` header line.
 * "Warm start m" replays a synthetic fixture again after 5 s of warm-up fixes leading into its
 * first one (left out where that fix is poor).
 */
class GpsReplayReport {
    private data class Row(
        val name: String,
        val distanceM: Double,
        val expectedM: Double?,
        val segments: Int,
        val rejected: Int,
        val movingS: Long,
        /** Longest time between two accepted fixes. */
        val gapS: Double,
        /** Longest straight jump between two points of the drawn route. */
        val jumpM: Double,
        val warmM: Double?,
        val estimatedM: Double,
    )

    private fun run(file: File): Row {
        val text = file.readText()
        val expected = Regex("(?m)^# expected_m=([0-9.]+)").find(text)?.groupValues?.get(1)?.toDouble()
        var last: Long? = null
        var gapMs = 0L
        val t = GpsLog.replay(GpsLog.parse(text)) { fix, accepted ->
            if (accepted) {
                last?.let { gapMs = maxOf(gapMs, fix.timeMs - it) }
                last = fix.timeMs
            }
        }
        val jump = t.segments.flatMap { s -> s.zipWithNext { a, b -> RunMath.haversineM(a.lat, a.lon, b.lat, b.lon) } }.maxOrNull() ?: 0.0
        val fixes = GpsLog.parse(text)
        val warm = if (file.name.startsWith("real_") || fixes.first().accuracyM > 10f) null else GpsLog.replay(GpsWarmupTest.warmUpBefore(fixes.first()) + fixes).distanceM
        return Row(file.nameWithoutExtension, t.distanceM, expected, t.segments.count { it.isNotEmpty() }, t.rejectedFixes, t.movingMs / 1000, gapMs / 1000.0, jump, warm, t.estimatedM)
    }

    @Test
    fun report() {
        val files = File("src/test/resources/gps").listFiles { f -> f.extension == "csv" }!!.sortedBy { it.name }
        assertTrue("no fixtures found", files.isNotEmpty())
        fun n(v: Double) = String.format(Locale.US, "%.1f", v)
        val md = buildString {
            appendLine("| fixture | distance m | expected m | error % | segments | rejected | moving s | largest gap s | largest jump m | warm start m | estimated m |")
            appendLine("|---|---|---|---|---|---|---|---|---|---|---|")
            files.map(::run).forEach { r ->
                val error = r.expectedM?.takeIf { it > 0 }?.let { String.format(Locale.US, "%+.1f", (r.distanceM - it) / it * 100) } ?: "–"
                appendLine("| ${r.name} | ${n(r.distanceM)} | ${r.expectedM?.let { "%.0f".format(Locale.US, it) } ?: "–"} | $error | ${r.segments} | ${r.rejected} | ${r.movingS} | ${n(r.gapS)} | ${n(r.jumpM)} | ${r.warmM?.let(::n) ?: "–"} | ${n(r.estimatedM)} |")
            }
        }
        println(md)
        File("build/reports/gps-replay.md").apply { parentFile.mkdirs() }.writeText(md)
    }
}
