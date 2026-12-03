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
import com.tsuyoku.ui.home.HomeFeature
import com.tsuyoku.ui.home.HomeScreen
import com.tsuyoku.water.WaterScreen

object Routes {
    const val HOME = "home"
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

private val allHomeFeatures = listOf(
    HomeFeature("Trainer", "Plan and rest days", Routes.TRAINER),
    HomeFeature("Push-ups", "Side view", Routes.PUSH_UPS),
    HomeFeature("Pull-ups", "Front view", Routes.PULL_UPS),
    HomeFeature("Muscle-ups", "Steps and counter", Routes.MUSCLE_UPS),
    HomeFeature("Run", "Time, distance, pace", Routes.RUN),
    HomeFeature("Water", "Daily goal", Routes.WATER),
    HomeFeature("History", "No sets yet", Routes.HISTORY),
)

private val homeFeatures = allHomeFeatures.filter { Features.isVisible(it.route) }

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

@Composable
fun AppNav(requestedRoute: String? = null, onRouteHandled: () -> Unit = {}) {
    val nav = rememberNavController()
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
    NavHost(
        navController = nav,
        startDestination = Routes.HOME,
        enterTransition = { slideInHorizontally(slide) { it / 3 } + fadeIn(fadeIn) },
        exitTransition = { slideOutHorizontally(slide) { -it / 10 } + fadeOut(fadeOut) },
        popEnterTransition = { slideInHorizontally(slide) { -it / 10 } + fadeIn(fadeIn) },
        popExitTransition = { slideOutHorizontally(slide) { it / 3 } + fadeOut(fadeOut) },
    ) {
        composable(Routes.HOME) { entry ->
            HomeScreen(features = homeFeatures, onOpen = { nav.openFrom(entry, it) })
        }
        composable(Routes.HISTORY) { entry ->
            HistoryScreen(onBack = { nav.backFrom(entry) }, onReplay = { nav.openFrom(entry, Routes.replay(it.id)) })
        }
        composable(Routes.PUSH_UPS) { entry ->
            ExerciseRoute(ExerciseType.PUSH_UP, onBack = { nav.backFrom(entry) })
        }
        composable(Routes.REPLAY) { entry ->
            ReplayScreen(sessionId = entry.arguments?.getString("id").orEmpty(), onBack = { nav.backFrom(entry) })
        }

        // Hidden for now (see Features); kept registered so the code stays compiled and ready.
        composable(Routes.PULL_UPS) { entry ->
            ExerciseRoute(ExerciseType.PULL_UP, onBack = { nav.backFrom(entry) })
        }
        composable(Routes.WATER) { entry ->
            WaterScreen(onBack = { nav.backFrom(entry) })
        }
        composable(Routes.MUSCLE_UPS) { entry ->
            MuscleUpScreen(onBack = { nav.backFrom(entry) }, onOpenCounter = { nav.openFrom(entry, Routes.MUSCLE_UP_COUNTER) })
        }
        composable(Routes.MUSCLE_UP_COUNTER) { entry ->
            ExerciseRoute(ExerciseType.MUSCLE_UP, onBack = { nav.backFrom(entry) })
        }
        composable(Routes.TRAINER) { entry ->
            TrainerScreen(onBack = { nav.backFrom(entry) }, onOpenExercise = { type ->
                nav.openFrom(
                    entry,
                    when (type) {
                        ExerciseType.PUSH_UP -> Routes.PUSH_UPS
                        ExerciseType.PULL_UP -> Routes.PULL_UPS
                        ExerciseType.MUSCLE_UP -> Routes.MUSCLE_UPS
                    },
                )
            })
        }
        composable(Routes.RUN) { entry ->
            RunScreen(onBack = { nav.backFrom(entry) })
        }
    }
}
