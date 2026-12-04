package com.tsuyoku.account

import com.tsuyoku.data.Ability
import com.tsuyoku.data.AppJson
import com.tsuyoku.data.AppSettings
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.ProgressState
import com.tsuyoku.data.TrainerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupPrivacyTest {
    private val s = AppSettings(abilities = mapOf(ExerciseType.PULL_UP to Ability.CANT_YET), abilityAsked = setOf(ExerciseType.PUSH_UP), stepGoal = 2_300)

    @Test
    fun abilitiesAndTrainerNeverLeave() {
        val out = BackupPrivacy.strip("settings.json", AppJson.encodeToString(AppSettings.serializer(), s))
        assertFalse(out.contains("abilities")); assertFalse(out.contains("abilityAsked")); assertFalse(out.contains("ranges"))
        assertFalse(out.contains("CANT_YET"))
        // Everything else still backs up, and the stripped file still loads.
        assertEquals(2_300, AppJson.decodeFromString(AppSettings.serializer(), out).stepGoal)
        val p = AppJson.encodeToString(ProgressState.serializer(), ProgressState(setOf("a"), TrainerSettings(pushUpMax = 33)))
        val po = BackupPrivacy.strip("progress.json", p)
        assertFalse(po.contains("trainer")); assertFalse(po.contains("33"))
        assertEquals(setOf("a"), AppJson.decodeFromString(ProgressState.serializer(), po).completedSteps)
        // Other files pass through.
        assertEquals("{\"x\":1}", BackupPrivacy.strip("water.json", "{\"x\":1}"))
    }

    @Test
    fun restoringKeepsThisPhonesOwnPrivateData() {
        val local = AppJson.encodeToString(AppSettings.serializer(), s)
        // An old cloud copy that still had abilities (from before this update): they're ignored.
        val cloud = AppJson.encodeToString(AppSettings.serializer(), AppSettings(abilities = mapOf(ExerciseType.SQUAT to Ability.CAN), stepGoal = 1_800))
        val merged = AppJson.decodeFromString(AppSettings.serializer(), BackupPrivacy.keepLocal("settings.json", local, cloud))
        assertEquals(1_800, merged.stepGoal)
        assertEquals(s.abilities, merged.abilities)
        assertEquals(s.abilityAsked, merged.abilityAsked)
        // A phone with none keeps none.
        val none = AppJson.encodeToString(AppSettings.serializer(), AppSettings())
        assertTrue(AppJson.decodeFromString(AppSettings.serializer(), BackupPrivacy.keepLocal("settings.json", none, cloud)).abilities.isEmpty())
    }
}
