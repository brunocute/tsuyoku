package com.tsuyoku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** NEXT2 7: usage sharing is opt-in, off for under-18s, and only ever written to a local log. */
class UsageDataTest {
    @Test
    fun askedOnceNeverForUnder18s() {
        assertTrue(UsageConsent.shouldAsk(usageShare = null, minor = false))
        assertFalse(UsageConsent.shouldAsk(usageShare = false, minor = false)) // said No thanks
        assertFalse(UsageConsent.shouldAsk(usageShare = true, minor = false))
        assertFalse(UsageConsent.shouldAsk(usageShare = null, minor = true))
    }

    @Test
    fun offByDefaultAndForMinorsEvenIfOn() {
        assertFalse(UsageConsent.active(usageShare = null, minor = false))
        assertFalse(UsageConsent.active(usageShare = false, minor = false))
        assertFalse(UsageConsent.active(usageShare = true, minor = true))
        assertTrue(UsageConsent.active(usageShare = true, minor = false))
    }

    @Test
    fun recordsHoldOnlyTheListedFields() {
        val r = UsageRecord("push_up", reps = 12, target = 12, restTakenSec = 70, restEdited = true, targetEdited = false, deviceClass = UsageRecord.deviceClass(11.0))
        val line = UsageLog.line(r)
        assertEquals(setOf("exercise", "reps", "target", "restTakenSec", "restEdited", "targetEdited", "deviceClass"), UsageLog.keys(line))
        listOf("camera", "video", "lat", "lon", "location", "name", "email", "account").forEach { assertFalse(it, line.contains(it)) }
        assertEquals("high", UsageRecord.deviceClass(11.0))
        assertEquals("mid", UsageRecord.deviceClass(6.0))
        assertEquals("low", UsageRecord.deviceClass(3.0))
    }

    @Test
    fun localLogOnlyWhenOnAndDeletable() {
        val dir: File = Files.createTempDirectory("usage").toFile()
        val log = UsageLog(dir)
        val r = UsageRecord("squat", 10, 10, 60, false, false, "mid")
        log.record(r, active = false)
        assertTrue(log.read().isEmpty())
        log.record(r, active = true)
        log.record(r.copy(reps = 11), active = true)
        assertEquals(2, log.read().size)
        log.delete()
        assertTrue(log.read().isEmpty())
        dir.deleteRecursively()
    }
}
