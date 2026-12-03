package com.tsuyoku.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.exercise.ExerciseRoute
import com.tsuyoku.run.RunScreen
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
}

private val homeFeatures = listOf(
    HomeFeature("Push-ups", "Camera counter, side view", TsuyokuColors.Vermilion, Routes.PUSH_UPS),
    HomeFeature("Pull-ups", "Camera counter, front view", TsuyokuColors.Gold, Routes.PULL_UPS),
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
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(features = homeFeatures, onOpen = { nav.navigate(it) })
        }
        composable(Routes.HISTORY) {
            HistoryScreen(onBack = back, onReplay = { })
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
        composable(Routes.RUN) {
            RunScreen(onBack = back)
        }
    }
}
