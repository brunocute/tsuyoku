package com.tsuyoku.ui.badges

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BadgeTimingTest {
    @Test fun cameraAndActivityScreensAreBusy() {
        listOf("pushups", "pullups", "muscleups/counter", "counter/SQUAT", "coach/PLANK/3/30", "videotest/SQUAT",
            "run", "runstart", "running", "walk", "walkstart", "briskwalk", "briskwalkstart").forEach { assertTrue(it, BadgeTiming.busyRoute(it)) }
    }

    @Test fun otherScreensAreFree() {
        listOf("home", "history", "settings", "badges", "run/show/abc", "replay/abc", "timetable", null).forEach { assertFalse("$it", BadgeTiming.busyRoute(it)) }
    }

    @Test fun noticeGrammar() {
        assertEquals("1 badge from your history", BadgeTiming.notice(1))
        assertEquals("4 badges from your history", BadgeTiming.notice(4))
    }
}
