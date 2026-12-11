package com.tsuyoku.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StreakFreezeTest {
    private fun d(day: Int) = LocalDate.of(2026, 12, day)
    private fun days(vararg n: Int) = n.map(::d).toSet()

    @Test
    fun oneMissedDayIsForgivenAndNotCounted() {
        val s = WorkoutStats.streak(days(1, 2, 4), d(4))
        assertEquals(3, s.days)
        assertEquals(d(3), s.frozen)
    }

    @Test
    fun twoMissedDaysInARowEndIt() {
        assertEquals(1, WorkoutStats.streak(days(1, 2, 5), d(5)).days)
    }

    @Test
    fun onlyOneFreezeInSevenDays() {
        // Missed the 3rd (frozen) and the 6th: too soon, so the streak starts again on the 7th.
        assertEquals(1, WorkoutStats.streak(days(1, 2, 4, 5, 7), d(7)).days)
        // Missed the 3rd and the 10th: a week apart, both forgiven.
        assertEquals(8, WorkoutStats.streak(days(1, 2, 4, 5, 6, 7, 8, 9), d(9)).days)
        assertEquals(9, WorkoutStats.streak(days(1, 2, 4, 5, 6, 7, 8, 9, 11), d(11)).days)
    }

    @Test
    fun todayDoesNotCountAgainstYouUntilItIsOver() {
        // Yesterday was missed and today is still empty: the freeze holds the streak.
        assertEquals(2, WorkoutStats.streak(days(1, 2), d(4)).days)
        assertEquals(0, WorkoutStats.streak(days(1, 2), d(5)).days)
        assertEquals(0, WorkoutStats.streak(emptySet(), d(5)).days)
    }

    @Test
    fun restDaysStillCostNothing() {
        assertEquals(3, WorkoutStats.streak(days(1, 2, 6), d(6)) { it.dayOfMonth in 3..5 }.days)
    }
}
