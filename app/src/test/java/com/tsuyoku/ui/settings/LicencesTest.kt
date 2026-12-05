package com.tsuyoku.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LicencesTest {
    // Unit tests run from the app module folder.
    private val root = File("..").canonicalFile
    private val inApp = File("src/main/assets/${Licences.FILE}")
    private val repo = File(root, "THIRD_PARTY_LICENSES.md")

    @Test
    fun theAppShowsTheSameFileAsTheRepo() {
        assertTrue(inApp.exists() && repo.exists())
        assertEquals(repo.readText(), inApp.readText())
    }

    @Test
    fun localAiOnlyAndTheKeyNoticesAreThere() {
        val t = repo.readText()
        // Part 3: Gemini Nano, Gemma 3, MediaPipe LLM Inference and the Play asset pack are gone;
        // LiteRT-LM runs Gemma 4 E2B or Qwen3 0.6B, both Apache-2.0.
        val gradle = File("build.gradle.kts").readText()
        listOf("genai-prompt", "tasks-genai", "gemma_pack").forEach { assertFalse(it, gradle.contains(it)); assertFalse(it, t.contains(it)) }
        assertFalse(File(root, "settings.gradle.kts").readText().contains("gemma_pack"))
        assertTrue(t.contains("com.google.ai.edge.litertlm:litertlm-android"))
        assertTrue(t.contains("Gemma 4 E2B") && t.contains("Qwen3 0.6B"))
        assertTrue(t.contains("OpenStreetMap contributors"))
        assertTrue(t.contains("SIL Open Font License 1.1"))
    }

    @Test
    fun gplForOurCodeButNotClaimingEverythingIsOpen() {
        assertTrue(File(root, "LICENSE").readText().contains("GNU GENERAL PUBLIC LICENSE") && File(root, "LICENSE").readText().contains("Version 3, 29 June 2007"))
        val readme = File(root, "README.md").readText()
        assertTrue(readme.contains("GNU General Public License v3.0") && readme.contains("proprietary") && readme.contains("not covered"))
        assertTrue(repo.readText().contains("GNU General Public License v3.0"))
        assertTrue(File(root, "LICENSE-EXCEPTION.md").readText().contains("section 7"))
    }

    @Test
    fun parsesTheFile() {
        val lines = Licences.parse(repo.readText())
        assertTrue(lines.first() is LicenceLine.Title)
        assertTrue(lines.any { it is LicenceLine.Heading && it.text == "Apache License 2.0" })
        assertTrue(lines.count { it is LicenceLine.Item } > 150)
    }
}
