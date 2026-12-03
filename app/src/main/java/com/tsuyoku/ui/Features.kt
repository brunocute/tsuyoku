package com.tsuyoku.ui

import com.tsuyoku.data.ExerciseType

/**
 * What the UI shows right now. While the push-up counter is being perfected, every other
 * feature is hidden: its code, screens and saved data stay as they are, just unreachable.
 * To bring a feature back, add its route (and exercise, if any) here.
 */
object Features {
    val visibleRoutes: Set<String> = setOf(Routes.HOME, Routes.PUSH_UPS, Routes.HISTORY, Routes.REPLAY)

    val visibleExercises: Set<ExerciseType> = setOf(ExerciseType.PUSH_UP)

    fun isVisible(route: String): Boolean =
        route in visibleRoutes || (Routes.REPLAY in visibleRoutes && route.startsWith("replay/"))
}
