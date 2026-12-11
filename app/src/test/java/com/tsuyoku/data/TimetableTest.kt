package com.tsuyoku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class TimetableTest {
    private val a = TimetableBlock("a", listOf(BlockItem(ItemKind.EXERCISE, ExerciseType.PUSH_UP, 40)), 18 * 60, set = BlockSet.A)
    private val b = TimetableBlock("b", listOf(BlockItem(ItemKind.RUN, target = 3000)), 7 * 60, set = BlockSet.B)
    private fun daily(repeat: DailyRepeat, start: LocalDate) =
        Timetable(TimetableMode.DAILY, listOf(a, b), repeat, start.toEpochDay())

    @Test
    fun everyDayHasAllBlocksAndNoRestDays() {
        val t = daily(DailyRepeat.EVERY_DAY, LocalDate.of(2026, 12, 4))
        (0L..400L).map { LocalDate.of(2026, 1, 1).plusDays(it) }.forEach {
            assertEquals(listOf(a, b), t.blocksOn(it))
            assertFalse(t.isRest(it))
        }
    }

    @Test
    fun alternateSwapsDayByDayAcrossMonthAndYearEnds() {
        val t = daily(DailyRepeat.ALTERNATE, LocalDate.of(2026, 12, 30))
        // Dec 30 A, Dec 31 B, Jan 1 A, Jan 2 B ... through a leap February.
        assertEquals(listOf(a), t.blocksOn(LocalDate.of(2026, 12, 30)))
        assertEquals(listOf(b), t.blocksOn(LocalDate.of(2026, 12, 31)))
        assertEquals(listOf(a), t.blocksOn(LocalDate.of(2027, 1, 1)))
        assertEquals(listOf(b), t.blocksOn(LocalDate.of(2027, 1, 2)))
        // Jan 31 is 32 days after Dec 30 (A), Feb 1 33 (B), Mar 1 2027 is 61 days (B).
        assertEquals(BlockSet.A, t.setOn(LocalDate.of(2027, 1, 31)))
        assertEquals(BlockSet.B, t.setOn(LocalDate.of(2027, 2, 1)))
        assertEquals(BlockSet.B, t.setOn(LocalDate.of(2027, 3, 1)))
        // 2028 is a leap year: Feb 28 -> Feb 29 -> Mar 1 still alternate.
        val feb28 = t.setOn(LocalDate.of(2028, 2, 28))
        val feb29 = t.setOn(LocalDate.of(2028, 2, 29))
        val mar1 = t.setOn(LocalDate.of(2028, 3, 1))
        assertTrue(feb28 != feb29 && feb29 != mar1)
        // Every day has blocks, so none is a rest day.
        (0L..800L).forEach { assertFalse(t.isRest(LocalDate.of(2026, 12, 30).plusDays(it))) }
        // Strictly alternating for two years.
        (0L..730L).forEach { d ->
            val day = LocalDate.of(2026, 12, 30).plusDays(d)
            assertEquals(if (d % 2 == 0L) BlockSet.A else BlockSet.B, t.setOn(day))
        }
    }

    @Test
    fun everyTwoDaysRestsBetweenAndCarriesOnBeforeTheStart() {
        val start = LocalDate.of(2027, 2, 27)
        val t = daily(DailyRepeat.EVERY_2_DAYS, start)
        assertFalse(t.isRest(start))
        assertTrue(t.isRest(LocalDate.of(2027, 2, 28)))
        assertFalse(t.isRest(LocalDate.of(2027, 3, 1))) // month end, non-leap year
        assertTrue(t.isRest(LocalDate.of(2027, 3, 2)))
        assertTrue(t.isRest(start.minusDays(1))) // before the start the pattern continues
        assertFalse(t.isRest(start.minusDays(2)))
        assertEquals(listOf(a, b), t.blocksOn(start.plusDays(2)))
        assertEquals(DayKind.REST, t.dayKind(LocalDate.of(2027, 12, 31).let { if (t.isRest(it)) it else it.plusDays(1) }))
    }

    @Test
    fun weeklyUsesWeekdaysAndEmptyDaysAreRest() {
        val mon = a.copy(weekdays = setOf(1, 3, 5))
        val sat = b.copy(weekdays = setOf(6))
        val t = Timetable(TimetableMode.WEEKLY, listOf(mon, sat))
        val monday = LocalDate.of(2026, 12, 28) // a Monday, across the year end
        assertEquals(listOf(mon), t.blocksOn(monday))
        assertTrue(t.isRest(monday.plusDays(1)))
        assertEquals(listOf(mon), t.blocksOn(monday.plusDays(2)))
        assertEquals(listOf(sat), t.blocksOn(monday.plusDays(5))) // Saturday Jan 2
        assertTrue(t.isRest(monday.plusDays(6))) // Sunday
        assertEquals(monday.plusDays(2), t.nextTrainingDay(monday))
    }

    @Test
    fun emptyTimetableHasNoRestDays() {
        val t = Timetable()
        assertEquals(DayKind.NONE, t.dayKind(LocalDate.of(2026, 12, 4)))
        assertFalse(t.isRest(LocalDate.of(2026, 12, 4)))
        assertNull(t.nextTrainingDay(LocalDate.of(2026, 12, 4)))
    }

    @Test
    fun timeZoneAndDaylightSavingChangesDontShiftTheRepeat() {
        val t = daily(DailyRepeat.ALTERNATE, LocalDate.of(2027, 3, 1))
        // The same instant is a different local date in two zones; each zone follows its own date.
        val instant = Instant.parse("2027-03-10T23:30:00Z")
        val london = instant.atZone(ZoneId.of("Europe/London")).toLocalDate() // Mar 10
        val tokyo = instant.atZone(ZoneId.of("Asia/Tokyo")).toLocalDate() // Mar 11
        assertEquals(BlockSet.B, t.setOn(london))
        assertEquals(BlockSet.A, t.setOn(tokyo))
        // Daylight saving (US Mar 14 2027, Europe Mar 28 2027; back Oct 31 / Nov 7): local noon
        // each day still steps A, B, A, B. A count of 24 h periods would slip at the 23 h day.
        for (zone in listOf("America/New_York", "Europe/Berlin", "Australia/Sydney")) {
            val z = ZoneId.of(zone)
            var expect = BlockSet.A
            var day = LocalDate.of(2027, 3, 1)
            while (day.isBefore(LocalDate.of(2027, 11, 30))) {
                val local = day.atTime(0, 30).atZone(z).toInstant().atZone(z).toLocalDate()
                assertEquals("$zone $day", expect, t.setOn(local))
                expect = if (expect == BlockSet.A) BlockSet.B else BlockSet.A
                day = day.plusDays(1)
            }
        }
        // The start is a calendar date: moving to another zone keeps day A on that date.
        val start = LocalDate.ofEpochDay(t.startEpochDay!!)
        assertEquals(BlockSet.A, t.setOn(start))
    }

    @Test
    fun oldSlotsMigrateToOneDailyBlockEach() {
        val s = AppSettings(slotMinutes = mapOf(SlotActivity.RUN to 450, SlotActivity.PUSH_UPS to 1080))
        val t = s.plan
        assertEquals(TimetableMode.DAILY, t.mode)
        assertEquals(DailyRepeat.EVERY_DAY, t.repeat)
        assertEquals(listOf("slot-RUN", "slot-PUSH_UPS"), t.blocks.map { it.id })
        assertEquals(450, t.blocks[0].minuteOfDay)
        assertEquals(SlotActivity.RUN.minutes, t.blocks[0].minutes)
        assertEquals(BlockItem(ItemKind.EXERCISE, ExerciseType.PUSH_UP), t.blocks[1].items.single())
        assertFalse(t.isRest(LocalDate.of(2026, 12, 4)))
        // A saved timetable wins over the old slots, which stay in the file untouched.
        val saved = s.copy(timetable = Timetable(TimetableMode.WEEKLY, listOf(a)))
        assertEquals(TimetableMode.WEEKLY, saved.plan.mode)
        assertEquals(450, saved.slotMinutes[SlotActivity.RUN])
    }

    @Test
    fun savedTimetableRoundTripsAndOldFilesLoad() {
        val json = AppJson
        val s = AppSettings(timetable = daily(DailyRepeat.ALTERNATE, LocalDate.of(2026, 12, 4)))
        assertEquals(s, json.decodeFromString(AppSettings.serializer(), json.encodeToString(AppSettings.serializer(), s)))
        val old = json.decodeFromString(AppSettings.serializer(), """{"setupDone":true,"slotMinutes":{"WALK":600}}""")
        assertNull(old.timetable)
        assertEquals("slot-WALK", old.plan.blocks.single().id)
    }

    @Test
    fun streakSkipsRestDaysButStopsAtMissedTrainingDays() {
        val t = daily(DailyRepeat.EVERY_2_DAYS, LocalDate.of(2026, 12, 1)) // Dec 1, 3, 5 ... training
        val today = LocalDate.of(2026, 12, 7)
        val active = setOf(1, 3, 5).map { LocalDate.of(2026, 12, it) }.toSet()
        // Dec 7 (training, nothing yet) starts from Dec 6 (rest, skipped): 5, 3, 1 = 3 days.
        assertEquals(3, WorkoutStats.streakDays(active, today, t::isRest))
        // Without rest days, Dec 2 uses the week's freeze and Dec 4 breaks it: only the 5th is left.
        assertEquals(1, WorkoutStats.streakDays(active, today))
        // Activity on a rest day counts.
        assertEquals(4, WorkoutStats.streakDays(active + LocalDate.of(2026, 12, 4), today, t::isRest))
        // One missed training day (Dec 3) is covered by the freeze; two (3rd and 5th) are not.
        assertEquals(2, WorkoutStats.streakDays(active - LocalDate.of(2026, 12, 3), today, t::isRest))
        assertEquals(1, WorkoutStats.streakDays(setOf(LocalDate.of(2026, 12, 1), today), today, t::isRest))
        assertEquals(0, WorkoutStats.streakDays(emptySet(), today, t::isRest))
    }

    @Test
    fun progressUsesTargetsOrDailyGoals() {
        val day = LocalDate.of(2026, 12, 4)
        val noon = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val d = DayProgressData(
            day, sessions = listOf(WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = noon, endedAtMs = noon + 60_000, reps = 20)),
            runs = emptyList(), steps = 5000, stepGoal = 10_000, goalFor = { 50 },
        )
        assertEquals(0.5f, TimetableProgress.item(BlockItem(ItemKind.EXERCISE, ExerciseType.PUSH_UP, 40), d), 1e-4f)
        assertEquals(0.4f, TimetableProgress.item(BlockItem(ItemKind.EXERCISE, ExerciseType.PUSH_UP), d), 1e-4f)
        assertEquals(0.5f, TimetableProgress.item(BlockItem(ItemKind.WALK), d), 1e-4f) // steps goal
        assertEquals(0f, TimetableProgress.item(BlockItem(ItemKind.RUN), d), 1e-4f)
        val t = Timetable(blocks = listOf(a))
        assertEquals(40, TimetableProgress.targetFor(ExerciseType.PUSH_UP, t, day))
        assertEquals(40, Goals.daily(ExerciseType.PUSH_UP, AppSettings(timetable = t), null, day))
        assertNull(TimetableProgress.targetFor(ExerciseType.SQUAT, t, day))
    }

    @Test
    fun daybreakWaitsForEveryBlockOnTrainingDaysOnly() {
        val day = LocalDate.of(2026, 12, 4)
        val noon = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun data(reps: Int, steps: Int?) = DayProgressData(
            day, sessions = listOf(WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = noon, endedAtMs = noon + 60_000, reps = reps)),
            runs = emptyList(), steps = steps, stepGoal = 10_000, goalFor = { 50 },
        )
        val pushUps = a.copy(set = BlockSet.A)
        val walk = TimetableBlock("w", listOf(BlockItem(ItemKind.STEPS, target = 5000)), set = BlockSet.A)
        // An old water-only block is still saved but hidden: it never holds up "all done".
        val drink = TimetableBlock("d", listOf(BlockItem(ItemKind.WATER, target = 500)), set = BlockSet.A)
        val t = Timetable(TimetableMode.DAILY, listOf(pushUps, walk, drink), DailyRepeat.EVERY_2_DAYS, day.toEpochDay())
        assertEquals(2, t.blocksOn(day).size)
        assertEquals(3, t.blocks.size)
        assertEquals(false, TimetableProgress.allBlocksDone(t, data(40, 0))) // one block of two
        assertEquals(false, TimetableProgress.allBlocksDone(t, data(39, 5000)))
        assertEquals(true, TimetableProgress.allBlocksDone(t, data(40, 5000)))
        // A rest day and an empty timetable fall back to the usual goal.
        assertNull(TimetableProgress.allBlocksDone(t, data(0, 0).copy(day = day.plusDays(1))))
        assertNull(TimetableProgress.allBlocksDone(Timetable(), data(0, 0)))
    }

    @Test
    fun percentOnlyForPlannedActivities() {
        val day = LocalDate.of(2026, 12, 4)
        // a = push-ups (set A), b = run 3 km (set B).
        val every = daily(DailyRepeat.EVERY_DAY, day)
        assertTrue(every.plans(ExerciseType.PUSH_UP, day))
        assertTrue(every.plans(ExerciseType.RUNNING, day))
        assertFalse(every.plans(ExerciseType.SQUAT, day)) // unplanned
        val alt = daily(DailyRepeat.ALTERNATE, day)
        assertTrue(alt.plans(ExerciseType.PUSH_UP, day) && !alt.plans(ExerciseType.RUNNING, day))
        assertTrue(!alt.plans(ExerciseType.PUSH_UP, day.plusDays(1)) && alt.plans(ExerciseType.RUNNING, day.plusDays(1)))
        val two = daily(DailyRepeat.EVERY_2_DAYS, day)
        assertTrue(two.plans(ExerciseType.PUSH_UP, day))
        assertFalse(two.plans(ExerciseType.PUSH_UP, day.plusDays(1))) // rest day
        val weekly = Timetable(TimetableMode.WEEKLY, listOf(a.copy(weekdays = setOf(5)))) // Fridays
        assertTrue(weekly.plans(ExerciseType.PUSH_UP, day)) // Dec 4 2026 is a Friday
        assertFalse(weekly.plans(ExerciseType.PUSH_UP, day.plusDays(1)))
        assertFalse(Timetable().plans(ExerciseType.PUSH_UP, day)) // no timetable
        assertFalse(BlockItem(ItemKind.WALK).matches(ExerciseType.BRISK_WALK))
        assertTrue(BlockItem(ItemKind.BRISK_WALK).matches(ExerciseType.BRISK_WALK))
    }

    @Test
    fun skippingOneDateLeavesThePatternAlone() {
        val day = LocalDate.of(2026, 12, 4)
        for (t0 in listOf(
            daily(DailyRepeat.EVERY_DAY, day), daily(DailyRepeat.ALTERNATE, day), daily(DailyRepeat.EVERY_2_DAYS, day),
            Timetable(TimetableMode.WEEKLY, listOf(a.copy(weekdays = setOf(5)), b.copy(weekdays = setOf(5, 6)))),
        )) {
            val before = (0L..20L).map { t0.blocksOn(day.plusDays(it)) }
            val t = t0.skip(day)
            assertEquals(DayKind.SKIPPED, t.dayKind(day))
            assertTrue(t.isRest(day)) // a day off: streak safe, no reminders
            assertFalse(t.plans(ExerciseType.PUSH_UP, day)) // no percent box
            assertEquals(before.drop(1), (1L..20L).map { t.blocksOn(day.plusDays(it)) }) // pattern unchanged
            assertEquals(t0, t.unskip(day)) // Undo
        }
        // One block only.
        val t = daily(DailyRepeat.EVERY_DAY, day).skip(day, "a")
        assertEquals(listOf(b), t.blocksOn(day))
        assertEquals(DayKind.TRAINING, t.dayKind(day))
        assertEquals(listOf(a, b), t.scheduledOn(day))
        // Skipping a rest day changes nothing; a future date only that date.
        val two = daily(DailyRepeat.EVERY_2_DAYS, day)
        assertEquals(DayKind.REST, two.skip(day.plusDays(1)).dayKind(day.plusDays(1)))
        val later = two.skip(day.plusDays(10))
        assertEquals(DayKind.SKIPPED, later.dayKind(day.plusDays(10)))
        assertEquals(DayKind.TRAINING, later.dayKind(day.plusDays(12)))
        // Streak: a skipped training day is skipped over like a rest day.
        val active = setOf(day.minusDays(1))
        assertEquals(1, WorkoutStats.streakDays(active, day.plusDays(1), daily(DailyRepeat.EVERY_DAY, day).skip(day)::isRest))
        // Old files load with no skips; saved skips round-trip.
        val s = AppSettings(timetable = later)
        assertEquals(s, AppJson.decodeFromString(AppSettings.serializer(), AppJson.encodeToString(AppSettings.serializer(), s)))
    }

    @Test
    fun oldWaterItemsStaySavedButHidden() {
        // Water was removed: an old timetable keeps its water items on disk, hides them and keeps them when edited.
        val mixed = TimetableBlock("m", listOf(BlockItem(ItemKind.EXERCISE, ExerciseType.PUSH_UP, 20), BlockItem(ItemKind.WATER, target = 500)), set = BlockSet.A)
        assertEquals(listOf(ExerciseType.PUSH_UP), mixed.items.map { it.exercise })
        assertFalse(mixed.hidden)
        val edited = mixed.withItems(listOf(BlockItem(ItemKind.EXERCISE, ExerciseType.SQUAT, 30)))
        assertEquals(listOf(ExerciseType.SQUAT), edited.items.map { it.exercise })
        assertEquals(listOf(ItemKind.EXERCISE, ItemKind.WATER), edited.saved.map { it.kind })
        val waterOnly = TimetableBlock("w", listOf(BlockItem(ItemKind.WATER)), set = BlockSet.A)
        assertTrue(waterOnly.hidden)
        val t = Timetable(TimetableMode.DAILY, listOf(mixed, waterOnly))
        assertEquals(listOf("m"), t.shownBlocks.map { it.id })
        val json = com.tsuyoku.data.AppJson.encodeToString(Timetable.serializer(), t)
        assertTrue(json.contains("\"items\""))
        assertEquals(t, com.tsuyoku.data.AppJson.decodeFromString(Timetable.serializer(), json))
    }
}
