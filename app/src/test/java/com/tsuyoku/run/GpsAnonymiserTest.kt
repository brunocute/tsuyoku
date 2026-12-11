package com.tsuyoku.run

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Runs tools/anonymise_gps_log.py for real (skipped where Python isn't installed). */
class GpsAnonymiserTest {
    @get:Rule val tmp = TemporaryFolder()

    private val python: String? = listOf("python", "python3").firstOrNull {
        runCatching { ProcessBuilder(it, "--version").start().waitFor() == 0 }.getOrDefault(false)
    }

    private fun anonymise(source: File, out: File, vararg extra: String): Int {
        assumeTrue("Python not installed", python != null)
        return ProcessBuilder(listOf(python!!, "../tools/anonymise_gps_log.py", source.absolutePath, "--out", out.absolutePath) + extra)
            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.INHERIT).start().waitFor()
    }

    /** A fixture moved somewhere else on Earth, standing in for a real export (never commit one). */
    private fun export(name: String): File {
        val moved = GpsLog.parse(File("src/test/resources/gps/$name.csv").readText())
            .map { it.copy(lat = it.lat - 3.4, lon = it.lon + 11.6, timeMs = it.timeMs + 5_000_000, wallTimeMs = it.wallTimeMs + 9_000_000) }
        return tmp.newFile("$name.csv").apply {
            writeText(GpsLog.HEADER + "\n" + moved.joinToString("\n") { GpsLog.line(it, altitudeM = 512.0, provider = "gps") } + "\n")
        }
    }

    @Test
    fun sameInputGivesSameOutputAndTheSameDistance() {
        val source = export("out_and_back")
        val first = tmp.newFolder("a")
        val second = tmp.newFolder("b")
        assertEquals(0, anonymise(source, first, "--trim", "0"))
        assertEquals(0, anonymise(source, second, "--trim", "0"))
        val out = File(first, "real_out_and_back.csv")
        assertArrayEquals(out.readBytes(), File(second, out.name).readBytes())

        val fixes = GpsLog.parse(out.readText())
        assertEquals(51.5, fixes.first().lat, 0.0)
        assertEquals(-0.1, fixes.first().lon, 0.0)
        assertEquals(0L, fixes.first().timeMs)
        assertTrue("altitude kept", "512" !in out.readText())
        val before = GpsLog.replay(GpsLog.parse(source.readText())).distanceM
        assertEquals(before, GpsLog.replay(fixes).distanceM, before * 0.005)
    }

    @Test
    fun cutsBothEndsAndRefusesAShortLog() {
        val source = export("out_and_back")
        val out = tmp.newFolder("trimmed")
        assertEquals(0, anonymise(source, out))
        val kept = GpsLog.replay(GpsLog.parse(File(out, "real_out_and_back.csv").readText())).distanceM
        val all = GpsLog.replay(GpsLog.parse(source.readText())).distanceM
        assertEquals("about 600 m cut", all - 600, kept, 60.0)
        assertNotEquals(0, anonymise(export("standing_5min"), out))
        assertTrue(!File(out, "real_standing_5min.csv").exists())
    }
}
