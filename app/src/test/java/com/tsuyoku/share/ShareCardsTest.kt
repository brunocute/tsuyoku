package com.tsuyoku.share

import com.tsuyoku.data.ActivityKind
import com.tsuyoku.data.BadgeDef
import com.tsuyoku.data.BadgeKind
import com.tsuyoku.data.BadgeStatus
import com.tsuyoku.data.BadgeTier
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.SavedRun
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.run.RunPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ShareCardsTest {
    private val zone = ZoneId.systemDefault()
    private val life = Lifetime(reps = 1234, km = 42.0, streakBest = 9, badges = 5)
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val sat = LocalDate.of(2026, 12, 5)

    private fun run(km: Double, h: Int = 18, day: LocalDate = sat, kind: ActivityKind = ActivityKind.RUN) = SavedRun(
        startedAtMs = at(day, h), endedAtMs = at(day, h) + 1_800_000, activeDurationMs = 1_800_000, distanceM = km * 1000,
        segments = listOf(listOf(RunPoint(28.6, 77.2, 0), RunPoint(28.61, 77.21, 60_000))), movingMs = 1_700_000, kind = kind,
    )

    @Test fun runCardUsesRealNumbersOnly() {
        val r = run(5.02)
        val card = ShareCards.forRun(r, listOf(r, run(8.0, day = sat.minusDays(3))), null, life, zone)
        assertEquals("Evening run", card.title)
        assertEquals("5.02", card.hero)
        assertEquals("km", card.heroUnit)
        assertTrue(card.hasRoute)
        assertEquals(28.6, card.lat!!, 1e-9)
        // No kcal saved: no kcal shown.
        assertFalse(card.stats.any { it.label.contains("kcal") })
        assertEquals(20, card.blocks) // quarter-km blocks
        assertTrue(card.dateLine.endsWith("GPS tracked"))
    }

    @Test fun cardsNeverSayVerified() {
        val r = run(3.0)
        val s = listOf(WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = at(sat, 7), endedAtMs = at(sat, 7, 1), reps = 20, estimated = 2))
        val cards = listOf(
            ShareCards.forRun(r, listOf(r), 6000.0, life, zone),
            ShareCards.forWorkout(ExerciseType.PUSH_UP, sat, s, 100, life, null, zone),
        )
        for (c in cards) {
            val text = (listOf(c.title, c.hero, c.dateLine) + c.stats.flatMap { listOf(it.label, it.value) } + c.lines.flatMap { listOf(it.label, it.value) }).joinToString(" ")
            assertFalse(text, text.contains("verified", ignoreCase = true))
        }
    }

    @Test fun proofSaysHowRepsWereCounted() {
        fun set(byHand: Boolean = false, edited: Int = 0, estimated: Int = 0) =
            WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = 0, endedAtMs = 1, reps = 10, byHand = byHand, edited = edited, estimated = estimated)
        assertEquals("Logged by hand", ShareCards.proof(listOf(set(byHand = true))))
        assertEquals("Logged by hand", ShareCards.proof(emptyList()))
        assertEquals("Camera counted", ShareCards.proof(listOf(set(), set())))
        assertEquals("Camera counted 1 of 2 sets", ShareCards.proof(listOf(set(), set(byHand = true))))
        assertEquals("Camera counted, then edited", ShareCards.proof(listOf(set(edited = 2))))
        assertEquals("+2 edited, 1 estimated", ShareCards.changes(listOf(set(edited = 2), set(estimated = 1)), ExerciseType.PUSH_UP))
        assertEquals("-1 edited", ShareCards.changes(listOf(set(edited = -1)), ExerciseType.PUSH_UP))
        assertEquals(null, ShareCards.changes(listOf(set()), ExerciseType.PUSH_UP))
        // Hand-logged sets were never camera counted, so nothing about them is "changed".
        assertEquals(null, ShareCards.changes(listOf(set(byHand = true, edited = 3)), ExerciseType.PUSH_UP))
    }

    @Test fun workoutCardAddsUpTheDay() {
        val s = listOf(
            WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = at(sat, 7), endedAtMs = at(sat, 7, 1), reps = 20),
            WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = at(sat, 19), endedAtMs = at(sat, 19, 1), reps = 30, byHand = true),
            WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = at(sat.minusDays(1), 9), endedAtMs = at(sat.minusDays(1), 9, 1), reps = 99),
            WorkoutSession(type = ExerciseType.SQUAT, startedAtMs = at(sat, 9), endedAtMs = at(sat, 9, 1), reps = 40),
        )
        val card = ShareCards.forWorkout(ExerciseType.PUSH_UP, sat, s, 100, life, null, zone)
        assertEquals("50", card.hero)
        assertEquals("push-ups", card.heroUnit)
        assertEquals(ShareStat("Sets", "2"), card.stats[0])
        assertEquals(ShareStat("Best set", "30"), card.stats[1])
        assertEquals(ShareStat("Camera counted", "1 of 2"), card.stats[2])
        assertTrue(card.dateLine.endsWith("Camera counted 1 of 2 sets"))
        assertEquals(50, card.blocks)
        assertEquals(ShareStat("TOTAL", "50"), card.lines.last())
    }

    @Test fun heldExercisesShowTime() {
        val s = listOf(WorkoutSession(type = ExerciseType.PLANK, startedAtMs = at(sat, 7), endedAtMs = at(sat, 7, 2), reps = 95))
        val card = ShareCards.forWorkout(ExerciseType.PLANK, sat, s, 90, life, null, zone)
        assertEquals("1:35", card.hero)
        assertEquals("held", card.heroUnit)
        assertEquals(3, card.blocks)
    }

    @Test fun weekRunsMondayToSunday() {
        val mon = LocalDate.of(2026, 11, 30)
        val s = listOf(
            WorkoutSession(type = ExerciseType.SQUAT, startedAtMs = at(mon, 8), endedAtMs = at(mon, 8, 1), reps = 30),
            WorkoutSession(type = ExerciseType.SQUAT, startedAtMs = at(sat, 8), endedAtMs = at(sat, 8, 1), reps = 20),
            WorkoutSession(type = ExerciseType.SQUAT, startedAtMs = at(mon.minusDays(1), 8), endedAtMs = at(mon.minusDays(1), 8, 1), reps = 500),
        )
        val runs = listOf(run(4.0, day = mon.plusDays(2)))
        val card = ShareCards.forWeek(sat, s, runs, { it.dayOfWeek == java.time.DayOfWeek.THURSDAY }, life, null, today = sat, zone = zone)
        assertEquals("This week", card.title)
        assertEquals("50", card.hero)
        assertEquals(ShareStat("Active days", "3 of 7"), card.stats[0])
        // Mon..Sat counted, Thursday's rest left out: 3 of 5.
        assertEquals("rest", card.lines[3].value)
        assertEquals("30 reps", card.lines[0].value)
        assertEquals("4.00 km", card.lines[2].value)
        assertTrue(card.hasRoute)
        val past = ShareCards.forWeek(mon.minusDays(7), s, runs, { false }, life, null, today = sat, zone = zone)
        assertEquals("Week of 23 Nov", past.title)
    }

    @Test fun badgeCardKeepsTheTrueReason() {
        val def = BadgeDef("first_set", "First set", "Finish a set.", BadgeKind.FIRST, BadgeTier.BRONZE)
        val card = ShareCards.forBadge(BadgeStatus(def, sat, "10 push-ups, your first set.", 1, 1), life, null, zone)
        assertEquals("First set", card.title)
        assertEquals("Bronze", card.heroUnit)
        assertEquals(ShareStat("Why", "10 push-ups, your first set."), card.stats[1])
        assertEquals(BadgeKind.FIRST, card.badgeKind)
    }

    @Test fun fileNamesAreSafe() {
        val r = run(1.0)
        val name = ShareCards.fileName(ShareCards.forRun(r, listOf(r), null, life, zone), ShareStyle.NEON, ShareSize.STORY)
        assertTrue(name, name.matches(Regex("""tsuyoku-run-neon-9x16-\d+\.png""")))
    }

    @Test fun workoutRouteRoundTrips() {
        ExerciseType.entries.forEach { t ->
            val arg = ShareRoutes.workout(t, sat).removePrefix("share/workout/")
            assertEquals(t to sat, ShareRoutes.parseWorkout(arg))
        }
        assertEquals(null, ShareRoutes.parseWorkout("NOPE_1"))
        assertEquals(null, ShareRoutes.parseWorkout("PUSH_UP_x"))
    }

    @Test fun nineStylesThreeSizes() {
        assertEquals(9, ShareStyle.shown(retro = false).size) // water style removed
        assertEquals(10, ShareStyle.shown(retro = true).size)
        assertEquals(listOf(1920, 1350, 1080), ShareSize.entries.map { it.h })
    }
}
