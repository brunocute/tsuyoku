package com.tsuyoku.ui

import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType

/**
 * What the UI shows. Everything is visible again; to hide a feature, drop its route (and
 * exercise, if any) here. Its code, screens and saved data stay as they are.
 */
object Features {
    /**
     * The coach shows only where the on-phone AI works and AI isn't Off (NEXT2 2, TRAINER.md 6 Dec).
     * Settings says why when it's hidden ([com.tsuyoku.trainer.AiCoach.coachBlock]).
     */
    @androidx.compose.runtime.Composable
    fun coachOn(): Boolean {
        val c = androidx.compose.ui.platform.LocalContext.current.appContainer
        return c.ai.coachBlock(c.settings.value.aiMode) == null
    }

    val visibleRoutes: Set<String> = setOf(
        Routes.HOME, Routes.PUSH_UPS, Routes.PULL_UPS, Routes.MUSCLE_UPS, Routes.MUSCLE_UP_COUNTER,
        Routes.RUN, Routes.HISTORY, Routes.REPLAY, Routes.SETTINGS, Routes.CALORIES, Routes.LICENCES, Routes.PRIVACY, Routes.BADGES,
    )

    val visibleExercises: Set<ExerciseType> = ExerciseType.entries.toSet()

    fun isVisible(route: String): Boolean =
        route in visibleRoutes || (Routes.REPLAY in visibleRoutes && route.startsWith("replay/")) || route.startsWith("videotest/") || route.startsWith("counter/") || route.startsWith("coach/") || route.startsWith("share/") || route == "trainer/old" || route in activityRoutes

    /** The map screen opened ready for a walk or brisk walk, or started straight away. */
    private val activityRoutes = setOf("timetable", "steps", "goals", "workout", "coach", "runstart", "running", "walk", "walkstart", "briskwalk", "briskwalkstart")
}
