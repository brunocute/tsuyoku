package com.tsuyoku.ui

import com.tsuyoku.data.ExerciseType

/**
 * What the UI shows. Everything is visible again; to hide a feature, drop its route (and
 * exercise, if any) here. Its code, screens and saved data stay as they are.
 */
object Features {
    val visibleRoutes: Set<String> = setOf(
        Routes.HOME, Routes.EXERCISES, Routes.PUSH_UPS, Routes.PULL_UPS, Routes.MUSCLE_UPS, Routes.MUSCLE_UP_COUNTER,
        Routes.TRAINER, Routes.RUN, Routes.WATER, Routes.HISTORY, Routes.REPLAY,
    )

    val visibleExercises: Set<ExerciseType> = ExerciseType.entries.toSet()

    fun isVisible(route: String): Boolean =
        route in visibleRoutes || (Routes.REPLAY in visibleRoutes && route.startsWith("replay/"))
}
