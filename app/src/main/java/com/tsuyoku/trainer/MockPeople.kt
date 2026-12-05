package com.tsuyoku.trainer

import com.tsuyoku.data.AppSettings
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Profile
import com.tsuyoku.data.WorkoutSession
import java.time.LocalDate
import java.time.ZoneId

/**
 * MOCK people for the debug menu (item 20): made-up histories run through the real [Coach].
 * Built in memory each time; never saved, never in records, badges or backup.
 */
object MockPeople {
    data class Person(val name: String, val about: String, val profile: Profile, val history: List<WorkoutSession>, val feel: Feel)

    private val fav = AppSettings(favourites = listOf(ExerciseType.PUSH_UP, ExerciseType.SQUAT, ExerciseType.PLANK))

    private fun day(today: LocalDate, daysAgo: Int, type: ExerciseType, vararg reps: Int): List<WorkoutSession> {
        val d = today.minusDays(daysAgo.toLong()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + 18 * 3_600_000L + type.ordinal * 600_000L
        return reps.mapIndexed { i, r -> WorkoutSession(type = type, startedAtMs = d + i * 120_000L, endedAtMs = d + i * 120_000L + 60_000L, reps = r) }
    }

    fun all(today: LocalDate): List<Person> {
        fun age(y: Int) = Profile(ageYears = y, ageSetOnEpochDay = today.toEpochDay())
        val pu = ExerciseType.PUSH_UP
        val sq = ExerciseType.SQUAT
        val pl = ExerciseType.PLANK
        return listOf(
            Person("Beginner", "Never trained", age(30), emptyList(), Feel.NORMAL),
            Person("Strong", "50 push-ups, every set hit", age(28), day(today, 1, pu, 50, 50, 50) + day(today, 1, sq, 60, 60, 60) + day(today, 1, pl, 120, 120, 120), Feel.STRONG),
            Person("Tired", "Hit everything, feels tired", age(40), day(today, 2, pu, 15, 15, 15) + day(today, 2, sq, 20, 20, 20), Feel.TIRED),
            Person("Struggling", "Last set fell apart", age(35), day(today, 2, pu, 12, 9, 6) + day(today, 2, sq, 15, 15, 0), Feel.NORMAL),
            Person("Back after a break", "Last trained 3 months ago", age(33), day(today, 90, pu, 25, 25, 25) + day(today, 90, sq, 30, 30, 30), Feel.NORMAL),
            Person("Missed two weeks", "Last trained 16 days ago", age(26), day(today, 16, pu, 20, 20, 20) + day(today, 16, pl, 60, 60, 60), Feel.NORMAL),
            Person("Under 18", "Age 15, big numbers before", age(15), day(today, 3, pu, 25, 25, 25) + day(today, 3, pl, 90, 90, 90), Feel.STRONG),
            Person("Under 18, two days in a row", "Trained yesterday and the day before", age(16), day(today, 1, pu, 10, 10, 10) + day(today, 2, pu, 10, 10, 10), Feel.NORMAL),
        )
    }

    fun plan(p: Person, today: LocalDate): CoachDay = Coach.day(fav, p.profile, p.history, today, p.feel)
}
