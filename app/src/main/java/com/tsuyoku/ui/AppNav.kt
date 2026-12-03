package com.tsuyoku.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.exercise.ExerciseRoute
import com.tsuyoku.exercise.ReplayScreen
import com.tsuyoku.muscleup.MuscleUpScreen
import com.tsuyoku.run.RunScreen
import com.tsuyoku.trainer.TrainerScreen
import com.tsuyoku.ui.history.HistoryScreen
import com.tsuyoku.ui.home.ExercisePickerScreen
import com.tsuyoku.ui.home.HomeScreen
import com.tsuyoku.water.WaterScreen

object Routes {
    const val HOME = "home"
    const val EXERCISES = "exercises"
    const val HISTORY = "history"
    const val PUSH_UPS = "pushups"
    const val PULL_UPS = "pullups"
    const val WATER = "water"
    const val RUN = "run"
    const val TRAINER = "trainer"
    const val MUSCLE_UPS = "muscleups"
    const val REPLAY = "replay/{id}"
    fun replay(id: String) = "replay/$id"
    const val MUSCLE_UP_COUNTER = "muscleups/counter"
}

/** Bottom-nav destinations: switching between them cross-fades instead of sliding. */
private val TabRoutes = setOf(Routes.HOME, Routes.WATER, Routes.HISTORY)

/** The camera counter for each exercise. */
private fun counterRoute(type: ExerciseType) = when (type) {
    ExerciseType.PUSH_UP -> Routes.PUSH_UPS
    ExerciseType.PULL_UP -> Routes.PULL_UPS
    ExerciseType.MUSCLE_UP -> Routes.MUSCLE_UP_COUNTER
}

/**
 * Only the screen that is fully on screen (RESUMED) may navigate. A second tap on a back arrow
 * or row while a transition is still running used to pop the home screen too and leave the app
 * blank, because popBackStack() happily removes the start destination.
 */
private fun NavBackStackEntry.isResumed() = lifecycle.currentState == Lifecycle.State.RESUMED

private fun NavHostController.backFrom(entry: NavBackStackEntry) {
    if (entry.isResumed() && previousBackStackEntry != null) popBackStack()
}

private fun NavHostController.openFrom(entry: NavBackStackEntry, route: String) {
    if (entry.isResumed() && Features.isVisible(route)) navigate(route) { launchSingleTop = true }
}

/** Tabs sit directly on top of Reps, so back from Water or History always lands on Reps. */
private fun NavHostController.tabFrom(entry: NavBackStackEntry, route: String) {
    if (!entry.isResumed() || !Features.isVisible(route)) return
    if (route == Routes.HOME) {
        popBackStack(Routes.HOME, inclusive = false)
        return
    }
    navigate(route) {
        popUpTo(Routes.HOME)
        launchSingleTop = true
    }
}

@Composable
fun AppNav(requestedRoute: String? = null, onRouteHandled: () -> Unit = {}) {
    val nav = rememberNavController()
    // The exercise the Reps screen shows and starts; chosen on the Exercises screen.
    var homeExercise by rememberSaveable { mutableStateOf(ExerciseType.PUSH_UP) }
    LaunchedEffect(requestedRoute) {
        if (requestedRoute != null) {
            // Widgets and notifications of hidden features can still ask for their screen; ignore them.
            if (requestedRoute != Routes.HOME && Features.isVisible(requestedRoute) &&
                nav.currentDestination?.route != requestedRoute
            ) {
                nav.navigate(requestedRoute) { launchSingleTop = true }
            }
            onRouteHandled()
        }
    }
    // Screens glide in on a soft spring and the one underneath drifts a little, so the motion
    // reads as one sheet sliding over another rather than two screens swapping.
    val slide = spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    val fadeIn = tween<Float>(durationMillis = 220, delayMillis = 40)
    val fadeOut = tween<Float>(durationMillis = 180)
    fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs() =
        initialState.destination.route in TabRoutes && targetState.destination.route in TabRoutes
    NavHost(
        navController = nav,
        startDestination = Routes.HOME,
        enterTransition = { if (betweenTabs()) fadeIn(fadeIn) else slideInHorizontally(slide) { it / 3 } + fadeIn(fadeIn) },
        exitTransition = { if (betweenTabs()) fadeOut(fadeOut) else slideOutHorizontally(slide) { -it / 10 } + fadeOut(fadeOut) },
        popEnterTransition = { if (betweenTabs()) fadeIn(fadeIn) else slideInHorizontally(slide) { -it / 10 } + fadeIn(fadeIn) },
        popExitTransition = { if (betweenTabs()) fadeOut(fadeOut) else slideOutHorizontally(slide) { it / 3 } + fadeOut(fadeOut) },
    ) {
        composable(Routes.HOME) { entry ->
            HomeScreen(
                exercise = homeExercise,
                onStartSet = { nav.openFrom(entry, counterRoute(it)) },
                onPickExercise = { nav.openFrom(entry, Routes.EXERCISES) },
                onTab = { nav.tabFrom(entry, it) },
            )
        }
        composable(Routes.EXERCISES) { entry ->
            ExercisePickerScreen(
                current = homeExercise,
                onPick = {
                    homeExercise = it
                    nav.backFrom(entry)
                },
                onOpenTrainer = { nav.openFrom(entry, Routes.TRAINER) },
                onOpenRun = { nav.openFrom(entry, Routes.RUN) },
                onOpenMuscleUpSteps = { nav.openFrom(entry, Routes.MUSCLE_UPS) },
                onBack = { nav.backFrom(entry) },
            )
        }
        composable(Routes.HISTORY) { entry ->
            HistoryScreen(onTab = { nav.tabFrom(entry, it) }, onReplay = { nav.openFrom(entry, Routes.replay(it.id)) })
        }
        composable(Routes.PUSH_UPS) { entry ->
            ExerciseRoute(ExerciseType.PUSH_UP, onBack = { nav.backFrom(entry) })
        }
        composable(Routes.REPLAY) { entry ->
            ReplayScreen(sessionId = entry.arguments?.getString("id").orEmpty(), onBack = { nav.backFrom(entry) })
        }

        composable(Routes.PULL_UPS) { entry ->
            ExerciseRoute(ExerciseType.PULL_UP, onBack = { nav.backFrom(entry) })
        }
        composable(Routes.WATER) { entry ->
            WaterScreen(onTab = { nav.tabFrom(entry, it) })
        }
        composable(Routes.MUSCLE_UPS) { entry ->
            MuscleUpScreen(onBack = { nav.backFrom(entry) }, onOpenCounter = { nav.openFrom(entry, Routes.MUSCLE_UP_COUNTER) })
        }
        composable(Routes.MUSCLE_UP_COUNTER) { entry ->
            ExerciseRoute(ExerciseType.MUSCLE_UP, onBack = { nav.backFrom(entry) })
        }
        composable(Routes.TRAINER) { entry ->
            TrainerScreen(onBack = { nav.backFrom(entry) }, onOpenExercise = { type ->
                nav.openFrom(entry, if (type == ExerciseType.MUSCLE_UP) Routes.MUSCLE_UPS else counterRoute(type))
            })
        }
        composable(Routes.RUN) { entry ->
            RunScreen(onBack = { nav.backFrom(entry) })
        }
    }
}
