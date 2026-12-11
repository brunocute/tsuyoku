package com.tsuyoku.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PrivacyTest {
    private val repo = File("../PRIVACY.md")

    @Test
    fun theAppShowsTheSamePolicyAsTheRepo() {
        assertEquals(repo.readText(), File("src/main/assets/${Licences.PRIVACY}").readText())
    }

    @Test
    fun tablesAndLinksReadAsPlainLines() {
        val lines = Licences.parse(Licences.plain(repo.readText()))
        assertTrue(lines.any { it is LicenceLine.Item && it.text.contains("Sent to Open-Meteo.") })
        assertFalse(lines.any { it is LicenceLine.Body && (it.text.startsWith("|") || it.text.contains("](")) })
    }

    @Test
    fun noPermissionThePolicyDoesNotMention() {
        // Play rejects these without a declared core use; the app doesn't need them.
        val manifest = File("src/main/AndroidManifest.xml").readText()
        listOf("ACCESS_BACKGROUND_LOCATION", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS").forEach { assertFalse(it, manifest.contains(it)) }
    }
}
