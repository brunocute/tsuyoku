package com.tsuyoku.exercise

import com.tsuyoku.data.AgeRules
import com.tsuyoku.data.Profile
import org.junit.Assert.assertEquals
import org.junit.Test

class SetPlanTest {
    @Test
    fun targetSplitsIntoSets() {
        assertEquals(SetPlan(3, 10, 45), SetPlan.forToday(30))
        assertEquals(SetPlan(3, 9, 45), SetPlan.forToday(25)) // rounds up, never short of the target
        assertEquals(SetPlan(1, 1, 45), SetPlan.forToday(0, sets = 0))
        assertEquals(SetPlan(4, 15, 60), SetPlan.forToday(60, restSec = 60, sets = 4))
    }

    @Test
    fun teensRestLonger() {
        val today = java.time.LocalDate.now().toEpochDay()
        assertEquals(75, AgeRules.restSeconds(Profile(ageYears = 15, ageSetOnEpochDay = today)))
        assertEquals(45, AgeRules.restSeconds(Profile(ageYears = 30, ageSetOnEpochDay = today)))
    }
}
