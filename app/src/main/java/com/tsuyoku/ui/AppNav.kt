package com.tsuyoku.ui

import com.tsuyoku.appContainer
import com.tsuyoku.ui.settings.SettingsScreen
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.exercise.ExerciseRoute
import com.tsuyoku.exercise.ReplayScreen
import com.tsuyoku.muscleup.MuscleUpScreen
import com.tsuyoku.run.RunScreen
import com.tsuyoku.trainer.TrainerScreen
import com.tsuyoku.ui.components.AppTab
import com.tsuyoku.ui.components.SharedKeys
import com.tsuyoku.ui.components.sharedScreen
import com.tsuyoku.ui.history.HistoryScreen
import com.tsuyoku.ui.home.HomeScreen
import com.tsuyoku.ui.workout.WorkoutScreen
import com.tsuyoku.ui.steps.StepsScreen
import com.tsuyoku.ui.main.MainScreen

object Routes {
    /** The tabs under the nav. */
    const val HOME = "home"
    const val HISTORY = "history"
    const val PUSH_UPS = "pushups"
    const val PULL_UPS = "pullups"
    /** Water tracking was removed (5 Dec): old widget and notification links land on Home. */
    const val WATER = "water"
    const val RUN = "run"
    const val SETTINGS = "settings"
    const val LICENCES = "licences"
    const val PRIVACY = "privacy"
    const val BADGES = "badges"
    const val CALORIES = "calories"
    const val TIMETABLE = "timetable"
    const val VIDEO_TEST = "videotest/{type}"
    fun videoTest(type: ExerciseType) = "videotest/${type.name}"
    const val TRAINER = "trainer"
    const val MUSCLE_UPS = "muscleups"
    const val REPLAY = "replay/{id}"
    fun replay(id: String) = "replay/$id"
    const val MUSCLE_UP_COUNTER = "muscleups/counter"
}

/** The camera counter for a camera-counted exercise; null for hand-logged ones. */
fun counterRoute(type: ExerciseType): String? = when (type) {
    ExerciseType.PUSH_UP -> Routes.PUSH_UPS
    ExerciseType.PULL_UP -> Routes.PULL_UPS
    ExerciseType.MUSCLE_UP -> Routes.MUSCLE_UP_COUNTER
    else -> if (type.camera) "counter/${type.name}" else null
}

/**
 * Only the screen that is fully on screen (RESUMED) may navigate. A second tap on a back arrow
 * or row while a transition is still running used to pop the start screen too and leave the app
 * blank, because popBackStack() happily removes the start destination.
 */
private fun NavBackStackEntry.isResumed() = lifecycle.currentState == Lifecycle.State.RESUMED

private fun NavHostController.backFrom(entry: NavBackStackEntry) {
    if (entry.isResumed() && previousBackStackEntry != null) popBackStack()
}

/** Which element opened the screen on top (item 8): set on every navigation, null for most. */
private val navOrigin = com.tsuyoku.ui.components.SharedOrigin()

/** Opens [route]; [from] names the element it grows out of (see SharedKeys), if any. */
private fun NavHostController.openFrom(entry: NavBackStackEntry, route: String, from: String? = null) {
    if (entry.isResumed() && Features.isVisible(route)) {
        navOrigin.key = from
        navigate(route) { launchSingleTop = true }
    }
}

/** Gives a destination its transition scope, and grows it out of [key]'s element when opened from it. */
@androidx.compose.runtime.Composable
private fun androidx.compose.animation.AnimatedContentScope.Shared(key: String? = null, content: @androidx.compose.runtime.Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(com.tsuyoku.ui.components.LocalNavScope provides this) {
        if (key == null) content()
        else androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().sharedScreen(key)) { content() }
    }
}

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun AppNav(requestedRoute: String? = null, onRouteHandled: () -> Unit = {}) {
    val nav = rememberNavController()
    var requestedTab by rememberSaveable { mutableStateOf<AppTab?>(null) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val pendingLog = context.appContainer.pendingLog
    LaunchedEffect(requestedRoute) {
        if (requestedRoute != null) {
            when {
                // "Stop" in the walk/run notification needs an unlock, then stops and saves here;
                // the finish animation follows.
                requestedRoute == "runstop" -> {
                    com.tsuyoku.run.RunService.send(context, com.tsuyoku.run.RunService.ACTION_STOP)
                    if (nav.currentDestination?.route != Routes.RUN) nav.navigate(Routes.RUN) { launchSingleTop = true }
                }
                // Old water links (widgets, notifications, shortcuts): water is gone, so Home.
                requestedRoute == Routes.WATER || requestedRoute == "tab/WATER" -> {
                    nav.popBackStack(Routes.HOME, inclusive = false)
                    requestedTab = AppTab.TODAY
                }
                // Shortcuts: a tab, or a hand-logged workout's log dialog on the Workout tab.
                // Steps is its own screen now (older links say tab/STEPS).
                requestedRoute == "tab/STEPS" -> {
                    nav.popBackStack(Routes.HOME, inclusive = false)
                    nav.navigate("steps") { launchSingleTop = true }
                }
                requestedRoute.startsWith("tab/") -> {
                    nav.popBackStack(Routes.HOME, inclusive = false)
                    requestedTab = AppTab.fromName(requestedRoute.removePrefix("tab/"))
                }
                requestedRoute.startsWith("log/") -> {
                    nav.popBackStack(Routes.HOME, inclusive = false)
                    requestedTab = AppTab.TRAIN
                    pendingLog.value = runCatching { ExerciseType.valueOf(requestedRoute.removePrefix("log/")) }.getOrNull()
                }
                requestedRoute != Routes.HOME && Features.isVisible(requestedRoute) &&
                    nav.currentDestination?.route != requestedRoute -> nav.navigate(requestedRoute) { launchSingleTop = true }
            }
            onRouteHandled()
        }
    }

    // Screens opened on top of the tabs glide in on a soft spring.
    val slide = spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    val fadeIn = tween<Float>(durationMillis = 220, delayMillis = 40)
    val fadeOut = tween<Float>(durationMillis = 180)
    // Item 8: a screen opened from a tagged element grows out of it (shared bounds) and the
    // screens behind just cross-fade; Back, including the predictive gesture, scrubs it in
    // reverse. With "remove animations" on, every screen change is a short fade.
    val reduce = com.tsuyoku.ui.components.rememberReduceMotion()
    val grow = { navOrigin.key != null }
    val quick = tween<Float>(150)
    val growIn = tween<Float>(durationMillis = 250)
    val growOut = tween<Float>(durationMillis = 300, delayMillis = 120)
    val openShare: (String) -> Unit = { r -> if (Features.isVisible(r)) { navOrigin.key = null; nav.navigate(r) { launchSingleTop = true } } }
    androidx.compose.runtime.CompositionLocalProvider(com.tsuyoku.share.LocalOpenShare provides openShare) {
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
    androidx.compose.animation.SharedTransitionLayout {
    androidx.compose.runtime.CompositionLocalProvider(
        com.tsuyoku.ui.components.LocalSharedScope provides this,
        com.tsuyoku.ui.components.LocalSharedOrigin provides navOrigin,
    ) {
    NavHost(
        navController = nav,
        startDestination = Routes.HOME,
        enterTransition = { if (reduce) fadeIn(quick) else if (grow()) fadeIn(growIn) else slideInHorizontally(slide) { it / 3 } + fadeIn(fadeIn) },
        exitTransition = { if (reduce) fadeOut(quick) else if (grow()) fadeOut(growOut) else slideOutHorizontally(slide) { -it / 10 } + fadeOut(fadeOut) },
        popEnterTransition = { if (reduce) fadeIn(quick) else if (grow()) fadeIn(growIn) else slideInHorizontally(slide) { -it / 10 } + fadeIn(fadeIn) },
        popExitTransition = { if (reduce) fadeOut(quick) else if (grow()) fadeOut(growOut) else slideOutHorizontally(slide) { it / 3 } + fadeOut(fadeOut) },
    ) {
        composable(Routes.HOME) { entry -> Shared {
            MainScreen(requestedTab = requestedTab, onTabHandled = { requestedTab = null }) { tab, select ->
                val openRoute: (String) -> Unit = { route ->
                    when {
                        route == "tab/STEPS" -> nav.openFrom(entry, "steps")
                        route.startsWith("tab/") -> AppTab.fromName(route.removePrefix("tab/"))?.let(select)
                        route.startsWith("log/") -> {
                            pendingLog.value = runCatching { ExerciseType.valueOf(route.removePrefix("log/")) }.getOrNull()
                            select(AppTab.TRAIN)
                        }
                        route.startsWith("share/") -> openShare(route)
                        else -> nav.openFrom(entry, route)
                    }
                }
                when (tab) {
                    AppTab.TODAY -> HomeScreen(
                        onTab = select,
                        onOpenTrainer = { nav.openFrom(entry, Routes.TRAINER) },
                        onOpenRun = { nav.openFrom(entry, Routes.RUN) },
                        onOpenSettings = { nav.openFrom(entry, Routes.SETTINGS, SharedKeys.SETTINGS) },
                        onOpenTimetable = { nav.openFrom(entry, Routes.TIMETABLE, SharedKeys.TIMETABLE) },
                        onOpenRoute = openRoute,
                        onOpenCalories = { nav.openFrom(entry, Routes.CALORIES, SharedKeys.CALORIES) },
                    )
                    AppTab.TRAIN -> com.tsuyoku.ui.train.TrainScreen(
                        onOpenSettings = { nav.openFrom(entry, Routes.SETTINGS) },
                        onOpenRoute = openRoute,
                    )
                    AppTab.PROGRESS -> com.tsuyoku.ui.progress.ProgressScreen(
                        onOpenSettings = { nav.openFrom(entry, Routes.SETTINGS) },
                        onOpenRoute = openRoute,
                    )
                }
            }
        } }
        composable("steps") { entry -> StepsScreen(onBack = { nav.backFrom(entry) }) }
        composable("goals") { entry ->
            com.tsuyoku.ui.goals.GoalsScreen(onStart = { st -> nav.openFrom(entry, "coach/${st.type.name}/${st.sets}/${st.perSet}", SharedKeys.CAMERA) }, onBack = { nav.backFrom(entry) })
        }
        composable("workout") { entry ->
            WorkoutScreen(
                onBack = { nav.backFrom(entry) },
                onStartCounter = { type -> type?.let(::counterRoute)?.let { nav.openFrom(entry, it, SharedKeys.CAMERA) } },
                onHistory = { nav.openFrom(entry, Routes.HISTORY) },
                onBadges = { nav.openFrom(entry, Routes.BADGES) },
                onMuscleUpSteps = { nav.openFrom(entry, Routes.MUSCLE_UPS) },
                onOpenMap = { route -> nav.openFrom(entry, route) },
                onOpenTimetable = { nav.openFrom(entry, Routes.TIMETABLE) },
            )
        }
        composable("coach") { entry ->
            com.tsuyoku.ui.coach.CoachWeekScreen(
                onBack = { nav.backFrom(entry) },
                onSetup = { nav.openFrom(entry, "coach/setup") },
                onSession = { nav.openFrom(entry, "coach/session") },
                onLadders = { nav.openFrom(entry, "coach/ladder") },
            )
        }
        composable("coach/setup") { entry ->
            com.tsuyoku.ui.coach.CoachSetupScreen(onBack = { nav.backFrom(entry) }, onOpenRoute = { nav.openFrom(entry, it) }, onDone = {
                nav.popBackStack("coach/setup", inclusive = true)
                nav.navigate("coach") { launchSingleTop = true }
            })
        }
        composable("coach/session") { entry ->
            com.tsuyoku.ui.coach.CoachSessionScreen(onBack = { nav.backFrom(entry) }, onOpenRoute = { nav.openFrom(entry, it) })
        }
        composable("coach/ladder") { entry ->
            com.tsuyoku.ui.coach.CoachLadderScreen(onBack = { nav.backFrom(entry) }, onOpenRoute = { nav.openFrom(entry, it) })
        }
        composable(Routes.HISTORY) { entry ->
            HistoryScreen(onBack = { nav.backFrom(entry) }, onReplay = { nav.openFrom(entry, Routes.replay(it.id)) })
        }
        composable("counter/AUTO") {
            // Item 19: camera auto-detect is hidden for now (code kept for later). Old links land
            // on the Workout tab instead of crashing.
            androidx.compose.runtime.LaunchedEffect(Unit) {
                requestedTab = AppTab.TRAIN
                nav.navigate(Routes.HOME) { popUpTo(Routes.HOME); launchSingleTop = true }
            }
        }
        composable("counter/{type}") { entry -> Shared(SharedKeys.CAMERA) {
            val type = runCatching { ExerciseType.valueOf(entry.arguments?.getString("type").orEmpty()) }.getOrDefault(ExerciseType.SQUAT)
            ExerciseRoute(type, onBack = { nav.backFrom(entry) }, onVideoTest = { nav.openFrom(entry, Routes.videoTest(type)) })
        } }
        composable(Routes.VIDEO_TEST) { entry ->
            val type = runCatching { ExerciseType.valueOf(entry.arguments?.getString("type").orEmpty()) }.getOrDefault(ExerciseType.PUSH_UP)
            com.tsuyoku.exercise.VideoTestScreen(type, onBack = { nav.backFrom(entry) })
        }
        composable(Routes.PUSH_UPS) { entry -> Shared(SharedKeys.CAMERA) {
            ExerciseRoute(ExerciseType.PUSH_UP, onBack = { nav.backFrom(entry) }, onVideoTest = { nav.openFrom(entry, Routes.videoTest(ExerciseType.PUSH_UP)) })
        } }
        composable(Routes.REPLAY) { entry ->
            ReplayScreen(sessionId = entry.arguments?.getString("id").orEmpty(), onBack = { nav.backFrom(entry) })
        }
        composable(Routes.PULL_UPS) { entry -> Shared(SharedKeys.CAMERA) {
            ExerciseRoute(ExerciseType.PULL_UP, onBack = { nav.backFrom(entry) }, onVideoTest = { nav.openFrom(entry, Routes.videoTest(ExerciseType.PULL_UP)) })
        } }
        composable(Routes.MUSCLE_UPS) { entry ->
            MuscleUpScreen(onBack = { nav.backFrom(entry) }, onOpenCounter = { nav.openFrom(entry, Routes.MUSCLE_UP_COUNTER) })
        }
        composable(Routes.MUSCLE_UP_COUNTER) { entry ->
            ExerciseRoute(ExerciseType.MUSCLE_UP, onBack = { nav.backFrom(entry) }, onVideoTest = { nav.openFrom(entry, Routes.videoTest(ExerciseType.MUSCLE_UP)) })
        }
        composable(Routes.TRAINER) { entry ->
            com.tsuyoku.trainer.CoachScreen(
                onBack = { nav.backFrom(entry) },
                onStart = { i -> nav.openFrom(entry, "coach/${i.type.name}/${i.sets}/${i.perSet}") },
                onOldPlan = { nav.openFrom(entry, "trainer/old") },
            )
        }
        composable("coach/{type}/{sets}/{per}") { entry ->
            val a = entry.arguments
            val type = runCatching { ExerciseType.valueOf(a?.getString("type").orEmpty()) }.getOrDefault(ExerciseType.PUSH_UP)
            val preset = com.tsuyoku.exercise.SetPlan(a?.getString("sets")?.toIntOrNull() ?: 3, a?.getString("per")?.toIntOrNull() ?: 10, 0)
            Shared(SharedKeys.CAMERA) { ExerciseRoute(type, onBack = { nav.backFrom(entry) }, onVideoTest = null, preset = preset) }
        }
        composable("trainer/old") { entry ->
            TrainerScreen(onBack = { nav.backFrom(entry) }, onOpenExercise = { type ->
                (if (type == ExerciseType.MUSCLE_UP) Routes.MUSCLE_UPS else counterRoute(type))?.let { nav.openFrom(entry, it) }
            })
        }
        composable(Routes.RUN) { entry ->
            RunScreen(onBack = { nav.backFrom(entry) })
        }
        // From the "Looks like you're running" notification: opens the run screen and starts.
        composable("runstart") { entry ->
            RunScreen(onBack = { nav.backFrom(entry) }, autoStart = true, startKind = com.tsuyoku.data.ActivityKind.RUN)
        }
        // Walk and brisk walk use the same map screen with that kind preselected (shortcut, widget,
        // detection prompt); "...start" also starts recording straight away.
        // The summary after the finish animation: the map with the route and a Replay button.
        composable("run/show/{id}") { entry ->
            RunScreen(onBack = { nav.backFrom(entry) }, showRun = entry.arguments?.getString("id"))
        }
        composable("running") { entry -> RunScreen(onBack = { nav.backFrom(entry) }, startKind = com.tsuyoku.data.ActivityKind.RUN) }
        composable("walk") { entry -> RunScreen(onBack = { nav.backFrom(entry) }, startKind = com.tsuyoku.data.ActivityKind.WALK) }
        composable("briskwalk") { entry -> RunScreen(onBack = { nav.backFrom(entry) }, startKind = com.tsuyoku.data.ActivityKind.BRISK_WALK) }
        composable("walkstart") { entry ->
            RunScreen(onBack = { nav.backFrom(entry) }, autoStart = true, startKind = com.tsuyoku.data.ActivityKind.WALK)
        }
        composable("briskwalkstart") { entry ->
            RunScreen(onBack = { nav.backFrom(entry) }, autoStart = true, startKind = com.tsuyoku.data.ActivityKind.BRISK_WALK)
        }
        composable(Routes.SETTINGS) { entry -> Shared(SharedKeys.SETTINGS) {
            SettingsScreen(onBack = { nav.backFrom(entry) }, onOpenTimetable = { nav.openFrom(entry, Routes.TIMETABLE) }, onOpenRoute = { nav.openFrom(entry, it) })
        } }
        composable(Routes.PRIVACY) { entry ->
            com.tsuyoku.ui.settings.PrivacyScreen(onBack = { nav.backFrom(entry) })
        }
        composable(Routes.LICENCES) { entry ->
            com.tsuyoku.ui.settings.LicencesScreen(onBack = { nav.backFrom(entry) })
        }
        composable(com.tsuyoku.share.ShareRoutes.ROUTE) { entry ->
            com.tsuyoku.share.ShareScreen(entry.arguments?.getString("kind").orEmpty(), entry.arguments?.getString("arg").orEmpty(), onBack = { nav.backFrom(entry) })
        }
        composable(Routes.BADGES) { entry ->
            com.tsuyoku.ui.badges.BadgesScreen(onBack = { nav.backFrom(entry) })
        }
        composable(Routes.TIMETABLE) { entry -> Shared(SharedKeys.TIMETABLE) {
            com.tsuyoku.ui.timetable.TimetableScreen(onBack = { nav.backFrom(entry) })
        } }
        composable(Routes.CALORIES) { entry -> Shared(SharedKeys.CALORIES) {
            com.tsuyoku.ui.calories.CaloriesScreen(onBack = { nav.backFrom(entry) })
        } }
    }
    }
    }
    com.tsuyoku.ui.components.NoticeHost()
    com.tsuyoku.ui.daybreak.DaybreakHost()
    com.tsuyoku.ui.finish.FinishHost(onSettled = { id ->
        nav.navigate("run/show/$id") { popUpTo(Routes.HOME); launchSingleTop = true }
    })
    val backEntry by nav.currentBackStackEntryAsState()
    com.tsuyoku.ui.badges.BadgeHost(route = backEntry?.destination?.route, onOpen = {
        if (Features.isVisible(Routes.BADGES)) nav.navigate(Routes.BADGES) { launchSingleTop = true }
    })
    com.tsuyoku.ui.badges.BadgeShowHost()
    }
    }
}
