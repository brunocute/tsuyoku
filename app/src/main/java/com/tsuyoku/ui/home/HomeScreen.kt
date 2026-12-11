package com.tsuyoku.ui.home

import com.tsuyoku.ui.components.sharedSource
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Goals
import com.tsuyoku.data.BlockItem
import com.tsuyoku.data.DayProgressData
import com.tsuyoku.data.ItemKind
import com.tsuyoku.data.TimetableBlock
import com.tsuyoku.data.TimetableProgress
import com.tsuyoku.data.plan
import com.tsuyoku.data.plans
import com.tsuyoku.ui.counterRoute
import com.tsuyoku.data.Calories
import com.tsuyoku.data.WeatherParse
import com.tsuyoku.data.WeatherState
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.muscleup.MuscleUpSteps
import com.tsuyoku.run.RunMath
import com.tsuyoku.steps.StepMath
import com.tsuyoku.trainer.TrainerPlan
import com.tsuyoku.ui.components.AppTab
import com.tsuyoku.ui.components.IconPaths
import com.tsuyoku.ui.components.RoundIconButton
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.HeaderChip
import com.tsuyoku.ui.components.LogoPaths
import com.tsuyoku.ui.components.NavClearance
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.Stepper
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.TsuHeader
import com.tsuyoku.ui.components.glass
import com.tsuyoku.ui.components.pressScale
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.steps.StripedProgress
import com.tsuyoku.ui.steps.rememberStepState
import com.tsuyoku.ui.theme.TsuyokuColors
import com.tsuyoku.ui.theme.tsuSpring
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Small pure helpers for Home, kept apart so they can be tested. */
object HomeMath {
    /** Average of the parts that are known, each capped at 100%. */
    fun score(vararg parts: Double?): Int? {
        val known = parts.filterNotNull().map { it.coerceIn(0.0, 1.0) }
        return if (known.isEmpty()) null else (known.average() * 100).roundToInt()
    }

    /** The next whole or half hour after [now]. */
    fun nextHalfHour(now: LocalTime): LocalTime {
        val minutes = now.hour * 60 + now.minute
        val next = (minutes / 30 + 1) * 30
        return LocalTime.of((next / 60) % 24, next % 60)
    }

    fun greeting(h: Int): String = when {
        h < 5 -> "Good night"
        h < 12 -> "Good morning"
        h < 17 -> "Good afternoon"
        h < 21 -> "Good evening"
        else -> "Good night"
    }
}

private val Orbit = CubicBezierEasing(0.3f, 1.2f, 0.4f, 1f)

/**
 * The Home tab (Home.dc.html): streak, your next activity slot, the plan target, weather with a
 * sun and moon dial, today's overall score, a seven-day strip and "Start next set".
 */
@Composable
fun HomeScreen(
    onTab: (AppTab) -> Unit,
    onOpenTrainer: () -> Unit,
    onOpenRun: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenTimetable: () -> Unit = {},
    onOpenRoute: (String) -> Unit = {},
    onOpenCalories: () -> Unit = {},
) {
    val context = LocalContext.current
    val container = context.appContainer
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val runs by container.runs.log.collectAsStateWithLifecycle()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val profile by container.profile.state.collectAsStateWithLifecycle()
    var editingProfile by remember { mutableStateOf(false) }
    var goldLap by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val is24 = DateFormat.is24HourFormat(context)

    // A clock that ticks over each minute while Home is on screen.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(LocalDateTime.now(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = LocalDateTime.now()
                delay(1_000L - System.currentTimeMillis() % 1_000L + 5)
            }
        }
    }
    val minuteNow = now.withSecond(0).withNano(0)
    val today = minuteNow.toLocalDate()

    val stepState = rememberStepState(settings.stepSource)
    val steps = stepState?.history

    // Weather loads by itself and refreshes every hour while Home is on screen; Refresh forces it.
    var refreshWeather by remember { mutableIntStateOf(0) }
    var permissionTick by remember { mutableIntStateOf(0) }
    // The last real forecast for this place shows at once (coming back to Home, or Back mid-gesture),
    // then the load below swaps in the fresh one. Never made up: no cache, "Loading".
    var weather by remember {
        mutableStateOf<WeatherState>(
            if (!settings.weatherOn) WeatherState.Loading
            else container.weather.cachedFor(settings.weatherPlace)?.let { WeatherState.Ready(it, stale = true) } ?: WeatherState.Loading,
        )
    }
    var weatherFailed by remember { mutableStateOf(false) }
    var pickingPlace by remember { mutableStateOf(false) }
    LaunchedEffect(refreshWeather, permissionTick, lifecycle, settings.weatherOn, settings.weatherPlace, settings.weatherEnabled) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var force = refreshWeather > 0
            while (true) {
                val place = container.settings.value.weatherPlace
                // The current location is only used after "Show local weather" was tapped.
                val needsPermission = place == null && (!container.settings.value.weatherEnabled || !container.weather.hasLocationPermission())
                // Don't leave "allow location" or "off" on screen while a fresh load runs.
                if (container.settings.value.weatherOn && !needsPermission &&
                    (weather is WeatherState.NeedsLocation || weather is WeatherState.Off)
                ) weather = WeatherState.Loading
                val result = when {
                    !container.settings.value.weatherOn -> WeatherState.Off
                    needsPermission -> WeatherState.NeedsLocation
                    else -> container.weather.load(force = force, place = place)
                }
                // A tapped refresh that only got the saved forecast (or nothing) says so.
                if (force) weatherFailed = result !is WeatherState.Ready || result.stale
                else if (result is WeatherState.Ready && !result.stale) weatherFailed = false
                weather = result
                force = false
                delay(60 * 60 * 1000L)
            }
        }
    }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionTick++ }
    val timetable = settings.plan
    // Today's blocks: timed ones by time, then "any time" ones in timetable order.
    val todays = timetable.blocksOn(today).sortedBy { it.minuteOfDay ?: Int.MAX_VALUE }
    var pickedBlock by rememberSaveable { mutableStateOf<String?>(null) }
    var pickedDay by rememberSaveable { mutableIntStateOf(6) }
    var editingSlot by remember { mutableStateOf<TimetableBlock?>(null) }

    // Real activity streak: days with counted or logged reps, or a run. Rest days don't break it.
    val activeDays = log.sessions.filter { it.reps > 0 }.map { WorkoutStats.localDate(it.startedAtMs) }.toSet() +
        runs.runs.map { WorkoutStats.localDate(it.startedAtMs) }
    // Coach rest days (no session in the accepted week) don't break it either: training isn't every day.
    val coachWeek = container.coach.saved.collectAsStateWithLifecycle().value.accepted
    val streakNow = WorkoutStats.streak(activeDays, today) { d -> timetable.isRest(d) || coachWeek?.days?.any { it.date == d && it.session == null } == true }
    val streak = streakNow.days
    // Milestone days (3, 7, 14, 30…): the fire plays once.
    var fire by remember { mutableStateOf(false) }
    LaunchedEffect(streak) {
        if (today in activeDays && com.tsuyoku.coach.StreakMilestones.celebrate(streak, settings.streakCelebrated)) {
            fire = true
            container.settings.update { it.copy(streakCelebrated = streak) }
        }
    }

    fun planFor(day: LocalDate) = progress.trainer.startedOnEpochDay?.let {
        val next = MuscleUpSteps.firstOrNull { s -> s.id !in progress.completedSteps }?.title
        TrainerPlan.dayPlan(progress.trainer, day, log.sessions, next)
    }
    val favourite = settings.favourites.first()
    // A rest day leaves the workout out of the day's score (it isn't a missed workout).
    // Item 17: the workout only counts toward the day's score when it's planned that day.
    fun workoutPart(day: LocalDate): Double? =
        if (!timetable.plans(favourite, day)) null
        else WorkoutStats.repsOn(log.sessions, favourite, day).toDouble() / max(1, Goals.daily(favourite, settings, planFor(day), day))
    fun stepPart(day: LocalDate) = steps?.let { it.on(day).toDouble() / max(1, com.tsuyoku.data.StepGoals.on(settings, day)) }
    val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val scores = week.map { HomeMath.score(workoutPart(it), stepPart(it)) ?: 0 }
    val shownDay = week[pickedDay.coerceIn(0, 6)]

    val dayData = DayProgressData(
        day = today, sessions = log.sessions, runs = runs.runs,
        steps = steps?.on(today), stepGoal = settings.stepGoal,
        goalFor = { Goals.daily(it, settings, planFor(today), today) },
    )

    // Daybreak: the first time each day the workout and steps are both met. On a timetable
    // training day the workout means every one of today's blocks done; on a rest day it's left
    // out; with no timetable it's the favourite's goal. Steps count only once they've loaded;
    // without a working step source they're left out.
    val stepsReady = stepState != null
    val workoutMet = TimetableProgress.allBlocksDone(timetable, dayData) ?: (workoutPart(today)?.let { it >= 1.0 } ?: true)
    val goalsMet = stepsReady && workoutMet && (stepPart(today)?.let { it >= 1.0 } ?: true)
    LaunchedEffect(goalsMet, today) {
        if (goalsMet && container.settings.value.daybreakDay != today.toEpochDay()) {
            container.settings.update { it.copy(daybreakDay = today.toEpochDay()) }
            com.tsuyoku.ui.daybreak.Daybreak.play(
                com.tsuyoku.ui.daybreak.Daybreak.Request(full = true, stats = com.tsuyoku.ui.daybreak.DaybreakStats.now(container, steps?.on(today), today)),
            )
        }
    }

    val coachSaved by container.coach.saved.collectAsStateWithLifecycle()
    val coachDay = if (com.tsuyoku.ui.Features.coachOn()) coachSaved.accepted?.days?.firstOrNull { it.date == today } else null
    val recent = remember(log, runs, today, is24) { com.tsuyoku.ui.components.RecentActivity.items(log.sessions, runs.runs, today, is24, limit = 3) }
    // This week (Monday on): days you were active, out of the days the coach or timetable plans.
    val monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
    val weekDays = (0..6).map { monday.plusDays(it.toLong()) }
    val plannedThisWeek = coachSaved.accepted?.takeIf { com.tsuyoku.ui.Features.coachOn() && it.weekStart == monday }?.days?.size
        ?: weekDays.count { timetable.blocksOn(it).isNotEmpty() }.takeIf { it > 0 }
    val activeThisWeek = weekDays.count { it in activeDays }
    val V = com.tsuyoku.ui.theme.V3

    if (fire) com.tsuyoku.ui.components.FireStreak(streak) { fire = false }
    Column(Modifier.fillMaxSize()) {
        com.tsuyoku.ui.components.V3Header(
            "Today",
            left = if (com.tsuyoku.ui.Features.coachOn()) ({ com.tsuyoku.ui.components.V3IconButton(com.tsuyoku.ui.theme.V3Icons.Calendar, "Week plan", onClick = { onOpenRoute("coach") }) }) else null,
            right = {
                com.tsuyoku.ui.components.V3IconButton(
                    com.tsuyoku.ui.theme.V3Icons.Settings, "Settings", onClick = onOpenSettings,
                    modifier = Modifier.sharedSource(com.tsuyoku.ui.components.SharedKeys.SETTINGS, CircleShape),
                )
            },
        )
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 1.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            com.tsuyoku.data.PersonalRanges.nextOffer(settings)?.let { t ->
                com.tsuyoku.ui.components.V3Section(spacing = 8.dp) {
                    com.tsuyoku.ui.components.V3Title("Show the camera your ${t.label.lowercase()}")
                    Text("3 comfortable reps and it counts your full range. Or tell it you can't yet. Stop if it hurts.", style = MaterialTheme.typography.bodyMedium, color = V.Muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        com.tsuyoku.ui.components.LimePill("Start", onClick = { onOpenRoute("counter/${t.name}") }, modifier = Modifier.weight(1f), height = 46.dp)
                        com.tsuyoku.ui.components.OutlinePill("Not now", onClick = { scope.launch { container.settings.skipAbilityCheck(t) } }, modifier = Modifier.weight(1f))
                    }
                }
            }

            // Today's plan: the coach's session, else the timetable, else how to get one.
            com.tsuyoku.ui.components.V3Section(padding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
                com.tsuyoku.ui.components.V3Kicker("Today's plan")
                val session = coachDay?.session
                when {
                    session != null -> {
                        Text(session.title, style = MaterialTheme.typography.headlineSmall, color = V.Text)
                        com.tsuyoku.ui.components.V3Stats(listOf(
                            "Time" to "${session.minutes} min",
                            "Moves" to "${session.moves.size}",
                            if (session.kind == com.tsuyoku.coach.SessionKind.STRENGTH) "Sets" to "${session.moves.sumOf { it.sets }}"
                            else "Start" to (coachDay.startMin?.let { formatTime(LocalTime.of(it / 60 % 24, it % 60), is24) } ?: "Any time"),
                        ))
                        com.tsuyoku.ui.components.LimePill("Start", onClick = { onOpenRoute("coach/session") }, glyph = com.tsuyoku.ui.theme.V3Icons.Play)
                    }
                    com.tsuyoku.ui.Features.coachOn() && coachSaved.accepted != null && todays.isEmpty() -> {
                        val next = coachSaved.accepted?.days?.firstOrNull { it.date > today && it.session != null }
                        Text("Rest day", style = MaterialTheme.typography.headlineSmall, color = V.Text)
                        Text(
                            next?.let { "Next: ${it.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}, ${it.session?.title}." } ?: "Resting is part of the plan.",
                            style = MaterialTheme.typography.bodyMedium, color = V.Muted,
                        )
                        com.tsuyoku.ui.components.OutlinePill("See my week", onClick = { onOpenRoute("coach") }, modifier = Modifier.fillMaxWidth())
                    }
                    todays.isNotEmpty() -> TimetableBlock(todays, dayData, minuteNow, is24, pickedBlock, { pickedBlock = it }, { editingSlot = it }, onOpenRoute, onOpenTimetable,
                        onSkip = { b ->
                            scope.launch { container.settings.setTimetable { it.skip(today, b.id) } }
                            com.tsuyoku.ui.components.Notices.undo("Skipped ${b.title} today") {
                                container.appScope.launch { container.settings.setTimetable { it.unskip(today, b.id) } }
                            }
                        })
                    timetable.blocks.isNotEmpty() && timetable.dayKind(today) == com.tsuyoku.data.DayKind.SKIPPED -> {
                        Text("Skipped today", style = MaterialTheme.typography.headlineSmall, color = V.Text)
                        Text("No reminders or goal today, and your streak is safe. Anything you log still counts.", style = MaterialTheme.typography.bodyMedium, color = V.Muted)
                        com.tsuyoku.ui.components.OutlinePill("Undo", onClick = { scope.launch { container.settings.setTimetable { it.unskip(today) } } }, modifier = Modifier.fillMaxWidth())
                    }
                    timetable.blocks.isNotEmpty() -> {
                        val next = timetable.nextTrainingDay(today)
                        Text("Rest day", style = MaterialTheme.typography.headlineSmall, color = V.Text)
                        Text(next?.let { "Next: ${it.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}, ${timetable.blocksOn(it).joinToString(", ") { b -> b.title }}." } ?: "Your streak is safe.",
                            style = MaterialTheme.typography.bodyMedium, color = V.Muted)
                        com.tsuyoku.ui.components.OutlinePill("Timetable", onClick = onOpenTimetable, modifier = Modifier.fillMaxWidth().sharedSource(com.tsuyoku.ui.components.SharedKeys.TIMETABLE))
                    }
                    else -> {
                        Text("Plan your week", style = MaterialTheme.typography.headlineSmall, color = V.Text)
                        Text("Set a timetable: blocks of activities, daily or weekly, with rest days if you like.", style = MaterialTheme.typography.bodyMedium, color = V.Muted)
                        com.tsuyoku.ui.components.OutlinePill("Set up timetable", onClick = onOpenTimetable, modifier = Modifier.fillMaxWidth().sharedSource(com.tsuyoku.ui.components.SharedKeys.TIMETABLE))
                    }
                }
            }

            com.tsuyoku.ui.components.V3Section(padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.tsuyoku.ui.components.OutlinePill("Start run", onClick = { onOpenRoute(com.tsuyoku.data.ActivityKind.RUN.route) }, modifier = Modifier.weight(1f))
                    com.tsuyoku.ui.components.OutlinePill("Start walk", onClick = { onOpenRoute(com.tsuyoku.data.ActivityKind.WALK.route) }, modifier = Modifier.weight(1f))
                }
            }

            // Steps, streak and the week.
            com.tsuyoku.ui.components.V3Section(spacing = 10.dp) {
                val st = steps?.on(today)
                Box(Modifier.clickable(role = Role.Button) { onOpenRoute("steps") }) {
                    com.tsuyoku.ui.components.V3Stats(listOf(
                        "Steps" to (st?.let { String.format(Locale.getDefault(), "%,d", it) } ?: "–"),
                        "Streak" to "${maxOf(streak, 1)} ${if (maxOf(streak, 1) == 1) "day" else "days"}",
                        "This week" to (plannedThisWeek?.let { "$activeThisWeek of $it" } ?: "$activeThisWeek ${if (activeThisWeek == 1) "day" else "days"}"),
                    ))
                }
                com.tsuyoku.ui.components.V3Bar((st ?: 0).toFloat() / max(1, com.tsuyoku.data.StepGoals.on(settings, today)))
                if (streakNow.frozen == today.minusDays(1)) {
                    Text("You missed yesterday. Your weekly streak freeze covered it.", style = MaterialTheme.typography.bodySmall, color = V.Muted)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    weekDays.forEach { d ->
                        val done = d in activeDays
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.semantics(mergeDescendants = true) {
                                contentDescription = d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()) + if (done) ", active" else if (d == today) ", today" else ""
                            },
                        ) {
                            Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = V.Muted)
                            Box(
                                Modifier.size(28.dp).clip(CircleShape)
                                    .then(
                                        when {
                                            done -> Modifier.background(V.Lime)
                                            d == today -> Modifier.border(1.5.dp, V.Lime, CircleShape)
                                            else -> Modifier.border(1.5.dp, V.Divider, CircleShape)
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(if (done) "✓" else "${d.dayOfMonth}", style = MaterialTheme.typography.labelMedium, color = if (done) V.Black else if (d == today) V.Text else V.Muted)
                            }
                        }
                    }
                }
                if (profile.asked) {
                    val kcal = Calories.forDay(today, profile, runs.runs, log.sessions, steps?.on(today))
                    Box(Modifier.sharedSource(com.tsuyoku.ui.components.SharedKeys.CALORIES, Corners.Chip)) {
                        com.tsuyoku.ui.components.V3Row("Calories today", kcal?.let { Calories.format(it.total) } ?: "add details", onClick = onOpenCalories)
                    }
                } else {
                    Text("See calories burned: add your age, height, weight and sex. They stay on this phone.", style = MaterialTheme.typography.bodySmall, color = V.Muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        com.tsuyoku.ui.components.OutlinePill("Add details", onClick = { editingProfile = true }, modifier = Modifier.weight(1f))
                        com.tsuyoku.ui.components.OutlinePill("Not now", onClick = { scope.launch { container.profile.markAsked() } }, modifier = Modifier.weight(1f))
                    }
                }
            }

            // Weather and the sky (the same dial and animations, at 80%).
            com.tsuyoku.ui.components.V3Section(padding = PaddingValues(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)) {
                WeatherRow(
                    now = minuteNow, is24 = is24, weather = weather, place = settings.weatherPlace, refreshFailed = weatherFailed,
                    onRefresh = { refreshWeather++ }, onPickPlace = { pickingPlace = true },
                    onUseMyLocation = {
                        scope.launch {
                            container.settings.update { it.copy(weatherEnabled = true) }
                            if (!container.weather.hasLocationPermission()) locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                    },
                )
            }
            if (goldLap) com.tsuyoku.ui.components.GoldLap(onDone = { goldLap = false })

            if (recent.isNotEmpty()) {
                Text("Recent activity", style = MaterialTheme.typography.titleMedium, color = V.Text, modifier = Modifier.padding(start = 16.dp, top = 6.dp))
                recent.forEach { item ->
                    com.tsuyoku.ui.components.ActivityCard(
                        item,
                        onOpen = { onOpenRoute(item.openRoute ?: com.tsuyoku.ui.Routes.HISTORY) },
                        onShare = { onOpenRoute(item.shareRoute) },
                    )
                }
            }
        }
    }

    if (editingProfile) com.tsuyoku.ui.settings.ProfileDialog(onDismiss = { editingProfile = false })

    if (pickingPlace) PlacePicker(
        current = settings.weatherPlace,
        onPick = { place ->
            pickingPlace = false
            scope.launch {
                // Choosing "current location" is the same yes as "Show local weather".
                container.settings.update { it.copy(weatherPlace = place, weatherEnabled = it.weatherEnabled || place == null) }
                // Back to the current location: ask for it if it was never allowed.
                if (place == null && !container.weather.hasLocationPermission()) locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                refreshWeather++
            }
        },
        onDismiss = { pickingPlace = false },
    )

    editingSlot?.let { block ->
        val current = block.minuteOfDay ?: HomeMath.nextHalfHour(minuteNow.toLocalTime()).let { it.hour * 60 + it.minute }
        var draft by remember(block.id) { mutableIntStateOf(current) }
        TsuDialog(
            title = block.title,
            onDismiss = { editingSlot = null },
            confirmText = "Save time",
            dismissText = "Cancel",
            onConfirm = {
                scope.launch { container.settings.setTimetable { t -> t.copy(blocks = t.blocks.map { if (it.id == block.id) it.copy(minuteOfDay = draft) else it }) } }
                Haptics.confirm(view)
                editingSlot = null
            },
        ) {
            val t = LocalTime.of(draft / 60, draft % 60)
            Stepper(
                value = formatTime(t, is24),
                unit = if (is24) null else ampm(t),
                onMinus = { draft = Math.floorMod(draft - 15, 24 * 60) },
                onPlus = { draft = Math.floorMod(draft + 15, 24 * 60) },
            )
            Text("Starts at this time on its days and lasts ${block.minutes} minutes. Change the rest in the timetable.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        }
    }
}

/** A timetable block in Today's plan section: swipe between today's blocks. */
@Composable
private fun TimetableBlock(
    todays: List<TimetableBlock>, dayData: DayProgressData, minuteNow: LocalDateTime, is24: Boolean,
    pickedBlock: String?, onPick: (String) -> Unit, onEditTime: (TimetableBlock) -> Unit,
    onOpenRoute: (String) -> Unit, onOpenTimetable: () -> Unit, onSkip: (TimetableBlock) -> Unit,
) {
    val V = com.tsuyoku.ui.theme.V3
    val minuteOfDay = minuteNow.hour * 60 + minuteNow.minute
    val auto = todays.firstOrNull { b -> TimetableProgress.block(b, dayData) < 1f && (b.minuteOfDay ?: Int.MAX_VALUE) + b.minutes > minuteOfDay }
        ?: todays.firstOrNull { TimetableProgress.block(it, dayData) < 1f } ?: todays.first()
    val shownBlock = todays.firstOrNull { it.id == pickedBlock } ?: auto
    AnimatedContent(
        targetState = shownBlock,
        contentKey = { it.id },
        transitionSpec = {
            val dir = if (todays.indexOfFirst { it.id == targetState.id } > todays.indexOfFirst { it.id == initialState.id }) 1 else -1
            (slideInHorizontally(tween(420, easing = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f))) { dir * it / 3 } + fadeIn(tween(300))) togetherWith
                (slideOutHorizontally(tween(420, easing = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f))) { -dir * it / 3 } + fadeOut(tween(200)))
        },
        modifier = Modifier.fillMaxWidth().pointerInput(todays.map { it.id }) {
            var dragged = 0f
            detectHorizontalDragGestures(
                onDragStart = { dragged = 0f },
                onDragEnd = {
                    val step = if (dragged < -60) 1 else if (dragged > 60) -1 else 0
                    val cur = todays.indexOfFirst { it.id == (pickedBlock ?: auto.id) }.coerceAtLeast(0)
                    onPick(todays[(cur + step).coerceIn(0, todays.lastIndex)].id)
                },
            ) { _, amount -> dragged += amount }
        },
        label = "block",
    ) { shown ->
        val blockProgress = TimetableProgress.block(shown, dayData)
        val start = shown.minuteOfDay?.let { LocalTime.of(it / 60, it % 60) }
        val next = shown.items.firstOrNull { TimetableProgress.item(it, dayData) < 1f }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(shown.title, style = MaterialTheme.typography.headlineSmall, color = V.Text, modifier = Modifier.padding(top = 0.dp))
            com.tsuyoku.ui.components.V3Stats(listOf(
                "Time" to (start?.let { formatTime(it, is24) + if (is24) "" else " ${ampm(it)}" } ?: "Any time"),
                "Length" to "${shown.minutes} min",
                "Done" to "${(blockProgress * 100).roundToInt()}%",
            ))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                shown.items.forEach { Text(itemFact(it, dayData), style = MaterialTheme.typography.bodyMedium, color = V.Muted) }
            }
            com.tsuyoku.ui.components.V3Bar(blockProgress)
            com.tsuyoku.ui.components.LimePill(
                next?.let { "Start ${it.label.lowercase()}" } ?: "Done. See timetable",
                onClick = { if (next != null) onOpenRoute(next.route(::counterRoute)) else onOpenTimetable() },
                glyph = if (next != null) com.tsuyoku.ui.theme.V3Icons.Play else null,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Change time", style = MaterialTheme.typography.labelMedium, color = V.Muted,
                    modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { onEditTime(shown) }.padding(top = 12.dp))
                Text("Skip today", style = MaterialTheme.typography.labelMedium, color = V.Muted,
                    modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { onSkip(shown) }.padding(top = 12.dp))
            }
        }
    }
    if (todays.size > 1) Row(Modifier.fillMaxWidth().height(24.dp), horizontalArrangement = Arrangement.Center) {
        todays.forEach { b ->
            val on = b.id == shownBlock.id
            val w by animateDpAsState(if (on) 28.dp else 6.dp, tsuSpring(), label = "dot")
            Box(
                Modifier.width(44.dp).fillMaxHeight()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onPick(b.id) }
                    .semantics { contentDescription = b.title; selected = on },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.width(w).height(6.dp).background(if (on) V.Lime else V.Outline, RoundedCornerShape(3.dp))) }
        }
    }
}

/** "Push-ups 20/40 reps", "Run 1.2/3 km", from real data. */
private fun itemFact(item: BlockItem, d: DayProgressData): String {
    fun km(m: Double) = RunMath.formatKm(m)
    fun gpsKm(kind: com.tsuyoku.data.ActivityKind) = d.runs.filter { it.kind == kind && WorkoutStats.localDate(it.startedAtMs) == d.day }.sumOf { it.distanceM }
    val done = TimetableProgress.item(item, d) >= 1f
    return when (item.kind) {
        ItemKind.EXERCISE -> item.exercise?.let { e ->
            "${e.label} ${WorkoutStats.repsOn(d.sessions, e, d.day)}/${item.target ?: d.goalFor(e)} ${e.measure.short}"
        } ?: item.label
        ItemKind.WALK -> when {
            item.target != null -> "Walk ${km(gpsKm(com.tsuyoku.data.ActivityKind.WALK))}/${BlockItem.formatKm(item.target)} ${com.tsuyoku.data.Units.distUnit}"
            d.steps != null -> "Walk · %,d/%,d steps".format(d.steps, d.stepGoal) + if (done) " · done" else ""
            else -> if (done) "Walk · done" else "Walk · steps not set up"
        }
        ItemKind.BRISK_WALK, ItemKind.RUN -> {
            val kind = if (item.kind == ItemKind.RUN) com.tsuyoku.data.ActivityKind.RUN else com.tsuyoku.data.ActivityKind.BRISK_WALK
            if (item.target != null) "${item.label} ${km(gpsKm(kind))}/${BlockItem.formatKm(item.target)} ${com.tsuyoku.data.Units.distUnit}"
            else "${item.label} · ${if (done) "done" else "not yet"}"
        }
        ItemKind.WATER -> "" // old water items are never shown
        ItemKind.STEPS -> d.steps?.let { "Steps %,d/%,d".format(it, item.target ?: d.stepGoal) } ?: "Steps not set up"
    }
}

private fun formatTime(t: LocalTime, is24: Boolean): String =
    if (is24) t.format(DateTimeFormatter.ofPattern("H:mm")) else t.format(DateTimeFormatter.ofPattern("h:mm"))

private fun ampm(t: LocalTime) = if (t.hour < 12) "AM" else "PM"

/** Live time, date and weather on the left; the sun and moon dial on the right. */
@Composable
private fun WeatherRow(
    now: LocalDateTime,
    is24: Boolean,
    weather: WeatherState,
    place: com.tsuyoku.data.WeatherPlace?,
    refreshFailed: Boolean,
    onRefresh: () -> Unit,
    onPickPlace: () -> Unit,
    onUseMyLocation: () -> Unit,
    tsuyo: com.tsuyoku.ui.components.TsuyoSituation? = null,
    onRareTsuyo: () -> Unit = {},
) {
    val context = LocalContext.current
    val snapshot = (weather as? WeatherState.Ready)?.snapshot
    Row(Modifier.fillMaxWidth().heightIn(min = 160.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                // Item 18: 11:11, make a wish (the clock turns lime with a tiny star).
                val wish = com.tsuyoku.ui.eggs.Eggs.wishTime(now.hour, now.minute)
                RollingNumber(formatTime(now.toLocalTime(), is24), MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp), color = if (wish) TsuyokuColors.Lime else TsuyokuColors.White)
                if (wish) Text(" ✦", color = TsuyokuColors.Lime, fontSize = 18.sp, modifier = Modifier.semantics { contentDescription = "11:11, make a wish" })
                if (!is24) Text(" ${ampm(now.toLocalTime())}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 3.dp))
            }
            Text(now.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())), style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted, modifier = Modifier.padding(bottom = 6.dp))
            when (weather) {
                WeatherState.Off -> {
                    Text("Weather is off", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
                    Text("Turn it on in Settings to see local weather.", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                }
                WeatherState.NeedsLocation -> {
                    Text("–${com.tsuyoku.data.Units.tempUnit}", style = MaterialTheme.typography.displaySmall.copy(fontSize = 40.sp), color = TsuyokuColors.White)
                    // Said before anything is asked or sent; the tap is the yes.
                    Text("Sends your location, rounded to about 1 km, to Open-Meteo. Or pick a place with the pin.", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                    com.tsuyoku.ui.components.OutlinePill("Show local weather", onClick = onUseMyLocation)
                }
                WeatherState.Loading -> Text("–${com.tsuyoku.data.Units.tempUnit}", style = MaterialTheme.typography.displaySmall.copy(fontSize = 40.sp), color = TsuyokuColors.White)
                is WeatherState.Failed -> {
                    Text("–${com.tsuyoku.data.Units.tempUnit}", style = MaterialTheme.typography.displaySmall.copy(fontSize = 40.sp), color = TsuyokuColors.White)
                    Text(weather.message, style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                }
                is WeatherState.Ready -> {
                    val w = weather.snapshot
                    Text(w.tempC?.let { com.tsuyoku.data.Units.temp(it) } ?: "–${com.tsuyoku.data.Units.tempUnit}", style = MaterialTheme.typography.displaySmall.copy(fontSize = 40.sp), color = TsuyokuColors.White)
                    Text(w.condition ?: "–", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.Muted)
                    Text(place?.name ?: w.city ?: "Your location", style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp), color = TsuyokuColors.White)
                    Text(if (place != null) "Picked place" else "Current location", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TsuyokuColors.Muted)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        Column {
                            Text(w.humidity?.let { "$it%" } ?: "–", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp), color = TsuyokuColors.White)
                            Text("Humidity", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TsuyokuColors.Muted)
                        }
                        Column {
                            Text(w.uv?.roundToInt()?.toString() ?: "–", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp), color = TsuyokuColors.White)
                            Text("UV index", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TsuyokuColors.Muted)
                        }
                    }
                }
            }
            if (weather !is WeatherState.Off) {
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.tsuyoku.ui.components.RefreshButton(if (refreshFailed) "Refresh weather. The last refresh failed" else "Refresh weather", refreshFailed, onRefresh)
                    RoundIconButton(IconPaths.PIN, if (place != null) "Weather for ${place.label}. Change place" else "Weather for your current location. Pick a place", onClick = onPickPlace)
                }
                if (refreshFailed) {
                    val from = snapshot?.fetchedAtMs?.let { formatTime(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalTime(), is24) }
                    Text(
                        if (from != null) "Couldn't refresh. Showing the weather from $from." else "Couldn't refresh.",
                        style = MaterialTheme.typography.labelSmall,
                        color = com.tsuyoku.ui.components.RefreshFailed,
                        modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
                    )
                }
                Text(
                    "Weather data by Open-Meteo.com",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = TsuyokuColors.Muted,
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .clickable(role = Role.Button) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/"))) }
                        }
                        .padding(top = 8.dp),
                )
            }
        }
        Box(Modifier.size(160.dp)) {
            SkyDial(now, snapshot, is24, Modifier.requiredSize(200.dp).graphicsLayer { scaleX = 0.8f; scaleY = 0.8f })
            // Item 16: Tsuyo sits at the dial's foot; tap, hold or drag him.
            if (tsuyo != null) {
                val look = SkyLooks.of(snapshot, null)
                com.tsuyoku.ui.components.InteractiveTsuyo(
                    tsuyo.copy(weather = look.condition?.name, windy = look.windy, night = tsuyo.hour >= 19 || tsuyo.hour < 6),
                    Modifier.align(Alignment.BottomStart).offset(x = (-6).dp, y = 6.dp), width = 54.dp, onRare = onRareTsuyo,
                )
            }
        }
    }
}

/**
 * The 200 dp sun and moon dial: left horizon rising, top highest, right horizon setting, bottom
 * far below. Each body trails a fading arc and is dimmed below the horizon; both orbit into place
 * when Home appears. The centre shows the next sunrise or sunset.
 */
@Composable
private fun SkyDial(deviceNow: LocalDateTime, snapshot: com.tsuyoku.data.WeatherSnapshot?, is24: Boolean, modifier: Modifier = Modifier) {
    // Sunrise and moonrise are in the place's local time, so "now" is too (a picked place may be
    // in another time zone).
    val now = snapshot?.localNow() ?: deviceNow
    val otherZone = snapshot?.otherZone() == true
    val today = now.toLocalDate()
    val astro = snapshot?.astro(today)
    val sunrise = WeatherParse.time(astro?.sunrise)
    val sunset = WeatherParse.time(astro?.sunset)
    val t = now.toLocalTime()
    val sun = if (sunrise != null && sunset != null) SkyMath.sunAngle(t, sunrise, sunset) else null
    val moonrise = WeatherParse.time(astro?.moonrise)
    val moonset = WeatherParse.time(astro?.moonset)
    val moon = when {
        moonrise != null && moonset != null -> SkyMath.moonAngle(t, moonrise, moonset)
        sunrise != null && sunset != null -> SkyMath.moonAngleFromPhase(Instant.now(), t, sunrise, sunset)
        else -> null
    }
    val day = sunrise != null && sunset != null && t >= sunrise && t < sunset
    val nextName = if (day) "Sunset" else "Sunrise"
    val nextTime = when {
        day -> sunset
        sunrise != null && t < sunrise -> sunrise
        else -> WeatherParse.time(snapshot?.astro(today.plusDays(1))?.sunrise) ?: sunrise
    }

    val reduce = rememberReduceMotion()
    val enter = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) enter.animateTo(1f, tween(1_600, easing = Orbit)) }
    // Item 13: the live weather sky, from real weather only; the moon shows its real phase.
    // Item 18: drag the sun along its arc to move the sky through a day (springs back on release);
    // long-press the moon for the moon rabbit.
    var scrub by remember { mutableStateOf<Float?>(null) }
    var rabbit by remember { mutableStateOf(false) }
    val look0 = SkyLooks.of(snapshot, if (sunrise != null && sunset != null) day else null)
    val look = scrub?.let { look0.copy(night = !SkyMath.isUp(it.toInt())) } ?: look0
    val skyT by rememberSkyClock(look)
    val moonAge = com.tsuyoku.share.Solar.moonAge(System.currentTimeMillis())
    val moonLit = com.tsuyoku.share.Solar.moonLit(System.currentTimeMillis())
    val sunDeg by animateFloatAsState(scrub ?: (sun ?: 0).toFloat(), if (scrub != null) androidx.compose.animation.core.snap() else tween(800), label = "sun")
    val moonDeg by animateFloatAsState((moon ?: 0).toFloat(), tween(800), label = "moon")
    val orbitOffset = (1f - enter.value) * -110f

    if (rabbit) com.tsuyoku.ui.eggs.MoonRabbit(onDone = { rabbit = false })
    val sunUpNow = sun != null
    Box(
        modifier
            .pointerInput(sunUpNow) {
                if (!sunUpNow) return@pointerInput
                fun angleAt(p: Offset): Float {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    // Dial angles (as body() draws them): 0 at the top, -90 left horizon, 90 right.
                    val a = Math.toDegrees(kotlin.math.atan2((p.y - c.y).toDouble(), (p.x - c.x).toDouble())).toFloat() + 90f
                    return if (a > 180f) a - 360f else a
                }
                detectDragGestures(
                    onDragStart = { p -> if ((p - Offset(size.width / 2f, size.height / 2f)).getDistance() > size.width * 0.3f) scrub = angleAt(p) },
                    onDrag = { c, _ -> if (scrub != null) { c.consume(); scrub = angleAt(c.position) } },
                    onDragEnd = { scrub = null }, onDragCancel = { scrub = null },
                )
            }
            .pointerInput(moon, moonDeg) {
                detectTapGestures(onLongPress = { p ->
                    moon ?: return@detectTapGestures
                    val r = size.width / 200f * 63f
                    val rad = Math.toRadians(moonDeg - 90.0)
                    val at = Offset(size.width / 2f + (r * kotlin.math.cos(rad)).toFloat(), size.height / 2f + (r * kotlin.math.sin(rad)).toFloat())
                    if ((p - at).getDistance() < size.width * 0.12f) rabbit = true
                })
            }
            .semantics {
            contentDescription = if (sun == null) "Sun and moon dial: no sunrise data yet" else
                "${look.condition?.label?.let { "$it. " } ?: ""}${if (look.windy) "Windy. " else ""}Sun ${if (SkyMath.isUp(sun)) "above" else "below"} the horizon, moon ${if (moon != null && SkyMath.isUp(moon)) "above" else "below"}. $nextName at ${nextTime?.let { formatTime(it, is24) } ?: "unknown"}"
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.width / 200f
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(Color.White.copy(alpha = 0.05f), 100f * s, c)
            drawCircle(Color.White.copy(alpha = 0.14f), 99.5f * s, c, style = Stroke(1f * s))
            drawCircle(Color.White.copy(alpha = 0.06f), 74f * s, c)
            drawCircle(Color.White.copy(alpha = 0.14f), 73.5f * s, c, style = Stroke(1f * s))
            // Dashed horizon lines, left and right.
            val dash = PathEffect.dashPathEffect(floatArrayOf(4f * s, 4f * s))
            drawLine(Color.White.copy(alpha = 0.4f), Offset(-4f * s, c.y), Offset(48f * s, c.y), 2f * s, pathEffect = dash)
            drawLine(Color.White.copy(alpha = 0.4f), Offset(size.width - 48f * s, c.y), Offset(size.width + 4f * s, c.y), 2f * s, pathEffect = dash)

            skyBack(look, skyT, c, 100f * s)
            if (sun != null) body(sunDeg + orbitOffset, 85f * s, 85.5f * s, 13f * s, Color(0xFFFF8C28), SkyMath.isUp(sun), c) { drawSun(it, 12f * s) }
            if (moon != null) body(moonDeg + orbitOffset, 63f * s, 63f * s, 12f * s, Color.White, SkyMath.isUp(moon), c) { phaseMoon(it, 7.5f * s, moonLit, waxing = moonAge < 0.5) }
            skyFront(look, skyT, c, 100f * s)
            drawCircle(com.tsuyoku.ui.theme.V3.Black, 52f * s, c)
            drawCircle(Color.White.copy(alpha = 0.14f), 51.5f * s, c, style = Stroke(1f * s))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Canvas(Modifier.size(22.dp, 14.dp)) {
                val p = LogoPaths.path("M1 13H21M6 13A5 5 0 0 1 16 13M11 1V4M3 5L5 7M19 5L17 7")
                scale(size.width / 22f, pivot = Offset.Zero) { drawPath(p, Color.White, style = Stroke(2f, cap = StrokeCap.Round)) }
            }
            Text(nextTime?.let { formatTime(it, is24) + if (is24) "" else " ${ampm(it)}" } ?: "–", style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White)
            Text(if (otherZone) "$nextName, local" else nextName, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TsuyokuColors.White)
        }
    }
}

/**
 * Pick the weather's place by hand: type a town, pick from Open-Meteo's matches, or go back
 * to the current location. What you type is sent to Open-Meteo to search.
 */
@Composable
private fun PlacePicker(current: com.tsuyoku.data.WeatherPlace?, onPick: (com.tsuyoku.data.WeatherPlace?) -> Unit, onDismiss: () -> Unit) {
    val weather = LocalContext.current.appContainer.weather
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<com.tsuyoku.data.WeatherPlace>?>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        if (query.trim().length < 3) { results = emptyList(); searching = false; return@LaunchedEffect }
        delay(350) // wait for typing to pause
        searching = true
        results = weather.search(query)
        searching = false
    }
    TsuDialog(title = "Weather location", onDismiss = onDismiss, confirmText = "Close") {
        Text(current?.let { "Now: ${it.label}" } ?: "Now: your current location", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        SecondaryButton("Use my current location", onClick = { onPick(null) }, height = 44.dp, modifier = Modifier.fillMaxWidth(), enabled = current != null)
        androidx.compose.material3.OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(60) },
            singleLine = true,
            label = { Text("Search for a town or city") },
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                focusedTextColor = TsuyokuColors.White, unfocusedTextColor = TsuyokuColors.White,
                focusedBorderColor = TsuyokuColors.Lime, unfocusedBorderColor = TsuyokuColors.GlassBorder,
                focusedLabelColor = TsuyokuColors.Lime, unfocusedLabelColor = TsuyokuColors.Muted, cursorColor = TsuyokuColors.Lime,
            ),
        )
        Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val r = results
            when {
                searching -> Text("Searching…", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                r == null -> Text("Couldn't search. Check your connection and try again.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
                r.isEmpty() && query.trim().length >= 3 -> Text("No places found.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                else -> r.forEach { p ->
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).glass(Corners.Card).clickable(role = Role.Button) { onPick(p) }.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
                        Text(listOf(p.region, p.country).filter { it.isNotBlank() }.distinct().joinToString(", "), style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                    }
                }
            }
        }
        Text("Search by Open-Meteo.com. Only what you type is sent.", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TsuyokuColors.Muted)
    }
}

/** A body on its orbit at [deg] (clockwise from the top), with a fading trail behind it. */
private fun DrawScope.body(deg: Float, radius: Float, trailRadius: Float, trailWidth: Float, trail: Color, up: Boolean, c: Offset, draw: DrawScope.(Offset) -> Unit) {
    val dim = if (up) 1f else 0.55f
    // Trail: from 110° behind the body up to it, getting stronger towards the body.
    val segments = 24
    for (i in 0 until segments) {
        val f = i / segments.toFloat()
        val a0 = deg - 110f + 107f * f
        val alpha = when {
            f < 0.65f -> 0.45f * (f / 0.65f)
            else -> 0.45f + 0.55f * ((f - 0.65f) / 0.35f)
        } * dim
        drawArc(
            trail.copy(alpha = alpha.coerceIn(0f, 1f) * 0.8f),
            startAngle = a0 - 90f,
            sweepAngle = 107f / segments + 0.6f,
            useCenter = false,
            topLeft = Offset(c.x - trailRadius, c.y - trailRadius),
            size = Size(trailRadius * 2, trailRadius * 2),
            style = Stroke(trailWidth),
        )
    }
    val rad = Math.toRadians((deg - 90f).toDouble())
    val p = Offset(c.x + radius * cos(rad).toFloat(), c.y + radius * sin(rad).toFloat())
    drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), androidx.compose.ui.graphics.Paint().apply { alpha = dim })
    draw(p)
    drawContext.canvas.restore()
}

private fun DrawScope.drawSun(at: Offset, r: Float) {
    drawCircle(Brush.radialGradient(listOf(Color(0x66FF9D3C), Color.Transparent), at, r * 1.8f), r * 1.8f, at)
    drawCircle(Color(0xFFFFD45C), r * 7f / 14f, at)
    val k = r / 14f
    translate(at.x - 14f * k, at.y - 14f * k) {
        val rays = LogoPaths.path("M14 1V4M14 24V27M1 14H4M24 14H27M5 5L7 7M21 21L23 23M5 23L7 21M21 7L23 5")
        scale(k, pivot = Offset.Zero) { drawPath(rays, Color(0xFFFFD45C), style = Stroke(2.4f, cap = StrokeCap.Round)) }
    }
}

