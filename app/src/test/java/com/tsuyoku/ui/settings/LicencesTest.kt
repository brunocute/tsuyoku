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
        // Gemini Nano / ML Kit GenAI is gone; Gemma runs on the phone through MediaPipe.
        assertFalse(t.contains("genai-prompt"))
        assertFalse(File("build.gradle.kts").readText().contains("genai-prompt"))
        assertTrue(t.contains("com.google.mediapipe:tasks-genai"))
        assertTrue(t.contains("Gemma is provided under and subject to the Gemma Terms of Use found at gemma.ai/resources/terms"))
        assertTrue(t.contains("OpenStreetMap contributors"))
        assertTrue(t.contains("SIL Open Font License 1.1"))
        assertTrue(File(root, "gemma_pack/src/main/assets/gemma/NOTICE.txt").readText().contains("gemma.ai/resources/terms"))
    }

    @Test
    fun parsesTheFile() {
        val lines = Licences.parse(repo.readText())
        assertTrue(lines.first() is LicenceLine.Title)
        assertTrue(lines.any { it is LicenceLine.Heading && it.text == "Apache License 2.0" })
        assertTrue(lines.count { it is LicenceLine.Item } > 150)
    }
}
