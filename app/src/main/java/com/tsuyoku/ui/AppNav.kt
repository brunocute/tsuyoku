package com.tsuyoku.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.LaunchedEffect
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
import com.tsuyoku.ui.theme.TsuyokuColors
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

private val homeFeatures = listOf(
    HomeFeature("Trainer", "Today's plan and rest days", TsuyokuColors.Vermilion, Routes.TRAINER),
    HomeFeature("Push-ups", "Camera counter, side view", TsuyokuColors.Vermilion, Routes.PUSH_UPS),
    HomeFeature("Pull-ups", "Camera counter, front view", TsuyokuColors.Gold, Routes.PULL_UPS),
    HomeFeature("Muscle-ups", "Progression + beta counter", TsuyokuColors.Gold, Routes.MUSCLE_UPS),
    HomeFeature("Run", "GPS time, distance, pace", TsuyokuColors.Run, Routes.RUN),
    HomeFeature("Water", "Daily goal and widget", TsuyokuColors.Water, Routes.WATER),
    HomeFeature("History", "Every saved set", TsuyokuColors.OnSurfaceMuted, Routes.HISTORY),
)

@Composable
fun AppNav(requestedRoute: String? = null, onRouteHandled: () -> Unit = {}) {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    LaunchedEffect(requestedRoute) {
        if (requestedRoute != null) {
            if (requestedRoute != Routes.HOME && nav.currentDestination?.route != requestedRoute) {
                nav.navigate(requestedRoute) { launchSingleTop = true }
            }
            onRouteHandled()
        }
    }
    val motion = tween<Float>(durationMillis = 280, easing = FastOutSlowInEasing)
    val slide = tween<IntOffset>(durationMillis = 280, easing = FastOutSlowInEasing)
    NavHost(
        navController = nav,
        startDestination = Routes.HOME,
        // Forward: new screen slides in from the right; back: it slides out to the right.
        enterTransition = { slideInHorizontally(slide) { it / 4 } + fadeIn(motion) },
        exitTransition = { slideOutHorizontally(slide) { -it / 8 } + fadeOut(motion) },
        popEnterTransition = { slideInHorizontally(slide) { -it / 8 } + fadeIn(motion) },
        popExitTransition = { slideOutHorizontally(slide) { it / 4 } + fadeOut(motion) },
    ) {
        composable(Routes.HOME) {
            HomeScreen(features = homeFeatures, onOpen = { nav.navigate(it) })
        }
        composable(Routes.HISTORY) {
            HistoryScreen(onBack = back, onReplay = { nav.navigate(Routes.replay(it.id)) })
        }
        composable(Routes.PUSH_UPS) {
            ExerciseRoute(ExerciseType.PUSH_UP, onBack = back)
        }
        composable(Routes.PULL_UPS) {
            ExerciseRoute(ExerciseType.PULL_UP, onBack = back)
        }
        composable(Routes.WATER) {
            WaterScreen(onBack = back)
        }
        composable(Routes.MUSCLE_UPS) {
            MuscleUpScreen(onBack = back, onOpenCounter = { nav.navigate(Routes.MUSCLE_UP_COUNTER) })
        }
        composable(Routes.MUSCLE_UP_COUNTER) {
            ExerciseRoute(ExerciseType.MUSCLE_UP, onBack = back)
        }
        composable(Routes.REPLAY) { entry ->
            ReplayScreen(sessionId = entry.arguments?.getString("id").orEmpty(), onBack = back)
        }
        composable(Routes.TRAINER) {
            TrainerScreen(onBack = back, onOpenExercise = { type ->
                nav.navigate(
                    when (type) {
                        ExerciseType.PUSH_UP -> Routes.PUSH_UPS
                        ExerciseType.PULL_UP -> Routes.PULL_UPS
                        ExerciseType.MUSCLE_UP -> Routes.MUSCLE_UPS
                    }
                )
            })
        }
        composable(Routes.RUN) {
            RunScreen(onBack = back)
        }
    }
}
