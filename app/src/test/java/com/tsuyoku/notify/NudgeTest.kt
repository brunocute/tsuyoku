package com.tsuyoku.notify

import com.tsuyoku.data.ActivityKind
import com.tsuyoku.data.OutdoorPref
import com.tsuyoku.data.ReminderSettings
import com.tsuyoku.detect.DetectPrompt
import com.tsuyoku.detect.WalkRunDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** NEXT2 1 mock people: nudges follow the run/walk preference and limits, and never start a recording. */
class NudgeTest {
    private val evening = LocalDateTime.of(2026, 12, 3, 18, 0)
    private val on = ReminderSettings(workouts = true, streak = true, outdoor = true, streakAt = 17 * 60)
    private val block = BlockDue("b1", 18 * 60, "Push day", 15, "pushups", done = false)

    private fun state(
        s: ReminderSettings = on, pref: OutdoorPref? = OutdoorPref.WALK, moved: Boolean = false, busy: Boolean = false,
        nudgesToday: Int = 0, nowMs: Long = 1_000L, blocks: List<BlockDue> = listOf(block),
    ) = ReminderState(s, blocks, steps = 2_000, stepGoal = 10_000, streakDays = 4, loggedToday = false,
        outdoorPref = pref, movedOutdoorToday = moved, busyNow = busy, nudgesToday = nudgesToday, nowMs = nowMs)

    private fun plan(st: ReminderState) = ReminderPlanner.plan(evening, st, emptySet())

    @Test
    fun outdoorNudgeFollowsThePreference() {
        val walk = plan(state(blocks = emptyList(), s = on.copy(streak = false))).single { it.kind == ReminderKind.OUTDOOR }
        assertTrue(walk.title.contains("Walk"))
        assertEquals(ActivityKind.WALK.route, walk.route)
        val run = plan(state(pref = OutdoorPref.RUN, blocks = emptyList(), s = on.copy(streak = false))).single { it.kind == ReminderKind.OUTDOOR }
        assertEquals(ActivityKind.RUN.route, run.route)
        assertTrue(plan(state(pref = OutdoorPref.NEITHER)).none { it.kind == ReminderKind.OUTDOOR })
        assertTrue(plan(state(pref = null)).none { it.kind == ReminderKind.OUTDOOR })
        assertTrue(plan(state(moved = true)).none { it.kind == ReminderKind.OUTDOOR })
    }

    @Test
    fun noNotificationRouteStartsARecording() {
        val all = plan(state(nudgesToday = 0, s = on.copy(maxPerDay = 9), pref = OutdoorPref.EITHER))
        assertTrue(all.isNotEmpty())
        val starts = ActivityKind.entries.map { it.startRoute }.toSet()
        assertTrue(all.none { it.route in starts })
        // Detection prompts open the confirm screen only.
        for (a in WalkRunDetector.Activity.entries) {
            val p = DetectPrompt.of(a, OutdoorPref.EITHER)!!
            assertFalse(p.route in starts)
            assertTrue(p.title.endsWith("?"))
            assertTrue(p.text.contains("Nothing records until you press Start"))
        }
        // Anything outside asking for a start route gets the plain screen instead.
        assertEquals("walk", NoAutoStart.route("walkstart"))
        assertEquals("running", NoAutoStart.route("runstart"))
        assertEquals("briskwalk", NoAutoStart.route("briskwalkstart"))
        assertEquals("pushups", NoAutoStart.route("pushups"))
        assertNull(NoAutoStart.route(null))
    }

    @Test
    fun detectionAsksPerPreference() {
        assertEquals("Looks like you're walking. Start a walk?", DetectPrompt.of(WalkRunDetector.Activity.WALKING, OutdoorPref.EITHER)!!.title)
        assertNull(DetectPrompt.of(WalkRunDetector.Activity.WALKING, OutdoorPref.RUN))
        assertNull(DetectPrompt.of(WalkRunDetector.Activity.RUNNING, OutdoorPref.NEITHER))
        assertEquals(listOf("Start", "Not now", "Not today"), DetectPrompt.ACTIONS)
    }

    @Test
    fun atMostMaxPerDay() {
        assertEquals(2, plan(state(pref = OutdoorPref.EITHER)).count { it.kind in ReminderPlanner.NUDGES })
        assertEquals(1, plan(state(nudgesToday = 1)).count { it.kind in ReminderPlanner.NUDGES })
        assertEquals(0, plan(state(nudgesToday = 2)).count { it.kind in ReminderPlanner.NUDGES })
    }

    @Test
    fun snoozeAutoQuietAndBusyBlocksSilenceNudges() {
        assertTrue(plan(state(s = on.copy(snoozeUntil = 5_000L), nowMs = 1_000L)).none { it.kind in ReminderPlanner.NUDGES })
        assertTrue(plan(state(s = on.copy(snoozeUntil = 500L), nowMs = 1_000L)).any { it.kind in ReminderPlanner.NUDGES })
        assertTrue(plan(state(s = on.copy(ignoredInRow = 3))).none { it.kind in ReminderPlanner.NUDGES })
        assertTrue(plan(state(busy = true)).none { it.kind in ReminderPlanner.NUDGES })
    }

    @Test
    fun everyNotificationSaysWhatATapDoes() {
        val all = plan(state(s = on.copy(maxPerDay = 9), pref = OutdoorPref.EITHER))
        all.forEach { assertTrue(it.text, it.text.contains("Tap")) }
    }

    @Test
    fun ignoredCountGoesQuietAfterThree() {
        var s = on
        repeat(3) { s = NudgeLimits.ignored(s) }
        assertTrue(NudgeLimits.quiet(s))
        assertFalse(NudgeLimits.quiet(NudgeLimits.tapped(s)))
    }
}
