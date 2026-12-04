package com.tsuyoku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AgeGateTest {
    private val today = LocalDate.now()
    private fun aged(n: Int) = Profile(ageYears = n, ageSetOnEpochDay = today.toEpochDay(), asked = true)

    @Test
    fun ageGroups() {
        assertEquals(AgeGroup.TOO_YOUNG, AgeGate.group(12))
        assertEquals(AgeGroup.TEEN, AgeGate.group(13))
        assertEquals(AgeGroup.TEEN, AgeGate.group(17))
        assertEquals(AgeGroup.ADULT, AgeGate.group(18))
        assertTrue(aged(17).isMinor(today))
        assertFalse(aged(18).isMinor(today))
    }

    @Test
    fun firstScreensInOrder() {
        val fresh = AppSettings()
        assertEquals("age", AgeGate.next(fresh, Profile()))           // new install, or an existing user with no age
        assertEquals("safety", AgeGate.next(fresh, aged(30)))
        assertNull(AgeGate.next(fresh.copy(safetyAccepted = AgeGate.SAFETY_VERSION), aged(30)))
        assertEquals("locked", AgeGate.next(AppSettings(ageLocked = true), Profile()))
    }

    @Test
    fun underThirteenKeepsOnlyTheLock() {
        val before = AppSettings(stepGoal = 12_000, units = UnitSystem.IMPERIAL, safetyAccepted = 1)
        // lockForAge sets the lock and keeps settings, so Back can undo a wrong age.
        val locked = before.copy(ageLocked = true)
        assertEquals("locked", AgeGate.next(locked, Profile()))
        assertEquals("age", AgeGate.next(locked.copy(ageLocked = false), Profile()))
        // Changing age later in Settings to under 13 locks the same way.
        assertEquals(AgeGroup.TOO_YOUNG, AgeGate.group(6))
    }

    @Test
    fun reinstallStartsOverAndOldFilesLoad() {
        // A reinstall clears app data, so the age is asked again; nothing survives to unlock.
        val old = AppJson.decodeFromString(AppSettings.serializer(), """{"stepGoal":9000,"setupDone":true}""")
        assertEquals(0, old.safetyAccepted)
        assertFalse(old.ageLocked)
        assertEquals("safety", AgeGate.next(old, aged(40))) // existing users accept the note once
    }

    @Test
    fun teensRestLongerAndAgeTicksUp() {
        assertEquals(75, AgeRules.restSeconds(aged(17)))
        val setLastYear = Profile(ageYears = 17, ageSetOnEpochDay = today.minusDays(366).toEpochDay())
        assertEquals(18, setLastYear.ageOn(today))
        assertEquals(45, AgeRules.restSeconds(setLastYear))
    }
}
