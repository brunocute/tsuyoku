package com.tsuyoku.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StepGoalsTest {
    @Test
    fun editingTheGoalKeepsOldDays() {
        val today = LocalDate.of(2026, 12, 4)
        var s = AppSettings(stepGoal = 8_000)
        // Older files with no history: the current goal everywhere.
        assertEquals(8_000, StepGoals.on(s, today.minusDays(30)))
        s = s.copy(stepGoal = 10_000, stepGoalSince = StepGoals.record(s.stepGoalSince, 8_000, 10_000, today.toEpochDay()))
        assertEquals(8_000, StepGoals.on(s, today.minusDays(1)))
        assertEquals(10_000, StepGoals.on(s, today))
        s = s.copy(stepGoal = 12_000, stepGoalSince = StepGoals.record(s.stepGoalSince, 10_000, 12_000, today.plusDays(2).toEpochDay()))
        assertEquals(10_000, StepGoals.on(s, today.plusDays(1)))
        assertEquals(12_000, StepGoals.on(s, today.plusDays(3)))
        assertEquals(8_000, StepGoals.on(s, today.minusDays(100)))
        // A timetable steps target that day wins.
        val t = Timetable(blocks = listOf(TimetableBlock("s", listOf(BlockItem(ItemKind.STEPS, target = 6_000)))))
        assertEquals(6_000, StepGoals.on(s.copy(timetable = t), today))
        // Old settings files load with an empty history.
        assertEquals(emptyMap<Long, Int>(), AppJson.decodeFromString(AppSettings.serializer(), """{"stepGoal":9000}""").stepGoalSince)
        // Saved and loaded with the earliest key intact.
        assertEquals(s, AppJson.decodeFromString(AppSettings.serializer(), AppJson.encodeToString(AppSettings.serializer(), s)))
    }
}
