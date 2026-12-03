package com.tsuyoku.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.tsuyoku.pushup.PushUpRoute
import com.tsuyoku.ui.history.HistoryScreen
import com.tsuyoku.ui.home.HomeFeature
import com.tsuyoku.ui.home.HomeScreen
import com.tsuyoku.ui.theme.TsuyokuColors

object Routes {
    const val HOME = "home"
    const val HISTORY = "history"
    const val PUSH_UPS = "pushups"
}

private val homeFeatures = listOf(
    HomeFeature("Push-ups", "Camera counter, side view", TsuyokuColors.Vermilion, Routes.PUSH_UPS),
    HomeFeature("History", "Every saved set", TsuyokuColors.OnSurfaceMuted, Routes.HISTORY),
)

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(features = homeFeatures, onOpen = { nav.navigate(it) })
        }
        composable(Routes.HISTORY) {
            HistoryScreen(onBack = back, onReplay = { })
        }
        composable(Routes.PUSH_UPS) {
            PushUpRoute(onBack = back)
        }
    }
}
