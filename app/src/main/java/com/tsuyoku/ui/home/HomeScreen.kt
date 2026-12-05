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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import com.tsuyoku.ui.eggs.swipeCode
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
import com.tsuyoku.data.WaterStats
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
    val water by container.water.log.collectAsStateWithLifecycle()
    val runs by container.runs.log.collectAsStateWithLifecycle()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val profile by container.profile.state.collectAsStateWithLifecycle()
    var editingProfile by remember { mutableStateOf(false) }
    var goldLap by remember { mutableStateOf(false) }
    var secretGame by remember { mutableStateOf(false) }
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
    LaunchedEffect(refreshWeather, permissionTick, lifecycle, settings.weatherOn, settings.weatherPlace) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var force = refreshWeather > 0
            while (true) {
                val place = container.settings.value.weatherPlace
                val needsPermission = place == null && !container.weather.hasLocationPermission()
                // Don't leave "allow location" or "off" on screen while a fresh load runs.
                if (container.settings.value.weatherOn && container.weather.hasKey && !needsPermission &&
                    (weather is WeatherState.NeedsLocation || weather is WeatherState.Off)
                ) weather = WeatherState.Loading
                val result = when {
                    !container.settings.value.weatherOn -> WeatherState.Off
                    !container.weather.hasKey -> WeatherState.NotSetUp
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
    // Ask for approximate location once, the first time Home opens with weather set up.
    LaunchedEffect(Unit) {
        if (settings.weatherOn && settings.weatherPlace == null && container.weather.hasKey && !container.weather.hasLocationPermission() && !settings.weatherEnabled) {
            container.settings.update { it.copy(weatherEnabled = true) }
            locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }

    val timetable = settings.plan
    // Today's blocks: timed ones by time, then "any time" ones in timetable order.
    val todays = timetable.blocksOn(today).sortedBy { it.minuteOfDay ?: Int.MAX_VALUE }
    var pickedBlock by rememberSaveable { mutableStateOf<String?>(null) }
    var pickedDay by rememberSaveable { mutableIntStateOf(6) }
    var editingSlot by remember { mutableStateOf<TimetableBlock?>(null) }

    // Real activity streak: days with counted or logged reps, or a run. Rest days don't break it.
    val activeDays = log.sessions.filter { it.reps > 0 }.map { WorkoutStats.localDate(it.startedAtMs) }.toSet() +
        runs.runs.map { WorkoutStats.localDate(it.startedAtMs) }
    val streak = WorkoutStats.streakDays(activeDays, today, timetable::isRest)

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
    fun waterPart(day: LocalDate) = WaterStats.totalOn(water, day).toDouble() / max(1, water.goalMl)
    fun stepPart(day: LocalDate) = steps?.let { it.on(day).toDouble() / max(1, com.tsuyoku.data.StepGoals.on(settings, day)) }
    val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val scores = week.map { HomeMath.score(workoutPart(it), waterPart(it), stepPart(it)) ?: 0 }
    val shownDay = week[pickedDay.coerceIn(0, 6)]

    val dayData = DayProgressData(
        day = today, sessions = log.sessions, runs = runs.runs,
        waterMl = WaterStats.totalOn(water, today), waterGoalMl = water.goalMl,
        steps = steps?.on(today), stepGoal = settings.stepGoal,
        goalFor = { Goals.daily(it, settings, planFor(today), today) },
    )

    // Daybreak: the first time each day the workout, water and steps are all met. On a timetable
    // training day the workout means every one of today's blocks done; on a rest day it's left
    // out; with no timetable it's the favourite's goal. Steps count only once they've loaded;
    // without a working step source they're left out.
    val stepsReady = stepState != null
    val workoutMet = TimetableProgress.allBlocksDone(timetable, dayData) ?: (workoutPart(today)?.let { it >= 1.0 } ?: true)
    val goalsMet = stepsReady && workoutMet && waterPart(today) >= 1.0 && (stepPart(today)?.let { it >= 1.0 } ?: true)
    LaunchedEffect(goalsMet, today) {
        if (goalsMet && container.settings.value.daybreakDay != today.toEpochDay()) {
            container.settings.update { it.copy(daybreakDay = today.toEpochDay()) }
            com.tsuyoku.ui.daybreak.Daybreak.play(
                com.tsuyoku.ui.daybreak.Daybreak.Request(full = true, stats = com.tsuyoku.ui.daybreak.DaybreakStats.now(container, steps?.on(today), today)),
            )
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .swipeCode { secretGame = true }
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TsuHeader("Tsuyoku", trailing = {
            // The first day (and the first day back) counts as day 1 of a streak.
            HeaderChip("${maxOf(streak, 1)} day streak")
            Spacer(Modifier.width(8.dp))
            RoundIconButton(IconPaths.COG, "Settings", onClick = onOpenSettings, modifier = Modifier.sharedSource(com.tsuyoku.ui.components.SharedKeys.SETTINGS, androidx.compose.foundation.shape.CircleShape))
        })

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = NavClearance),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Greeting, then today's timetable blocks (swipe between them) with their targets.
            // Tsuyo stays put here, on top of the greeting.
            if (settings.tsuyo) com.tsuyoku.ui.components.Tsuyo(com.tsuyoku.ui.components.TsuyoMoods.forMoment(com.tsuyoku.ui.components.TsuyoMoods.Moment.BEFORE, minuteNow.hour), width = 44.dp)
            Text("${HomeMath.greeting(minuteNow.hour)}.", style = MaterialTheme.typography.headlineSmall, color = TsuyokuColors.White)
            com.tsuyoku.data.PersonalRanges.nextOffer(settings)?.let { t ->
                com.tsuyoku.ui.components.GlassCard(spacing = 8.dp) {
                    Text("Show the camera your ${t.label.lowercase()}", style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp), color = TsuyokuColors.White)
                    Text("3 comfortable reps and it counts at your depth. Or tell it you can't yet. Stop if it hurts.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.tsuyoku.ui.components.PrimaryButton("Start", onClick = { onOpenRoute("counter/${t.name}") }, modifier = Modifier.weight(1f), height = 44.dp)
                        SecondaryButton("Not now", onClick = { scope.launch { container.settings.skipAbilityCheck(t) } }, modifier = Modifier.weight(1f), height = 44.dp)
                    }
                }
            }
            when {
                timetable.blocks.isEmpty() -> PlanNote("Set your timetable.", "Blocks of activities, daily or weekly, with rest days if you like.", "Set up", Modifier.sharedSource(com.tsuyoku.ui.components.SharedKeys.TIMETABLE), onOpenTimetable)
                todays.isEmpty() && timetable.dayKind(today) == com.tsuyoku.data.DayKind.SKIPPED -> PlanNote(
                    "Skipped today.",
                    "No reminders or goal today, and your streak is safe. Anything you log still counts.",
                    "Undo",
                ) { scope.launch { container.settings.setTimetable { it.unskip(today) } } }
                todays.isEmpty() -> {
                    val next = timetable.nextTrainingDay(today)
                    PlanNote(
                        "Rest day today.",
                        next?.let { "Next: ${it.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}, ${timetable.blocksOn(it).joinToString(", ") { b -> b.title }}." } ?: "Your streak is safe.",
                        "Timetable",
                        Modifier.sharedSource(com.tsuyoku.ui.components.SharedKeys.TIMETABLE),
                        onOpenTimetable,
                    )
                }
                else -> {
                    val minuteOfDay = minuteNow.hour * 60 + minuteNow.minute
                    // Unless you've picked one: the first block not done whose time hasn't passed, then any not done.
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
                                    pickedBlock = todays[(cur + step).coerceIn(0, todays.lastIndex)].id
                                },
                            ) { _, amount -> dragged += amount }
                        },
                        label = "block",
                    ) { shown ->
                        val blockProgress = TimetableProgress.block(shown, dayData)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                when {
                                    blockProgress >= 1f -> "Done today: ${shown.title}"
                                    shown.minuteOfDay == null -> "Any time today: ${shown.title}"
                                    else -> "Your next block: ${shown.title}"
                                },
                                style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                                color = TsuyokuColors.White,
                            )
                            // Tap a time to change it; a block with no time shows the current time.
                            val start = shown.minuteOfDay?.let { LocalTime.of(it / 60, it % 60) } ?: minuteNow.toLocalTime()
                            val end = start.plusMinutes(shown.minutes.toLong())
                            Box(Modifier.fillMaxWidth()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TimeTile(start, is24, Modifier.weight(1f)) { editingSlot = shown }
                                    TimeTile(end, is24, Modifier.weight(1f)) { editingSlot = shown }
                                }
                                Box(
                                    Modifier.align(Alignment.Center).size(34.dp).background(TsuyokuColors.Lime, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Canvas(Modifier.size(18.dp)) {
                                        val s = size.width / 18f
                                        val p = LogoPaths.path("M3 9H15M10 4L15 9L10 14")
                                        scale(s, pivot = Offset.Zero) { drawPath(p, TsuyokuColors.Ink, style = Stroke(2.4f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)) }
                                    }
                                }
                            }
                            val next = shown.items.firstOrNull { TimetableProgress.item(it, dayData) < 1f }
                            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Plan target", style = MaterialTheme.typography.titleLarge, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
                                SecondaryButton(
                                    next?.let { "Start ${it.label.lowercase()}" } ?: "Timetable",
                                    height = 44.dp,
                                    shape = RoundedCornerShape(22.dp),
                                    onClick = { if (next != null) onOpenRoute(next.route(::counterRoute)) else onOpenTimetable() },
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                shown.items.forEach { Text(itemFact(it, dayData), style = MaterialTheme.typography.bodySmall, color = Color(0xFFE2E2FF)) }
                            }
                            // Item 20: skip just this block today (Undo in the notice).
                            Text(
                                "Skip today",
                                style = MaterialTheme.typography.labelMedium,
                                color = TsuyokuColors.Muted,
                                modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) {
                                    val id = shown.id
                                    scope.launch { container.settings.setTimetable { it.skip(today, id) } }
                                    com.tsuyoku.ui.components.Notices.undo("Skipped ${shown.title} today") {
                                        container.appScope.launch { container.settings.setTimetable { it.unskip(today, id) } }
                                    }
                                },
                            )
                            StripedProgress(blockProgress, "${(blockProgress * 100).roundToInt()}%")
                        }
                    }
                    if (todays.size > 1) Row(Modifier.fillMaxWidth().height(32.dp), horizontalArrangement = Arrangement.Center) {
                        todays.forEach { b ->
                            val on = b.id == shownBlock.id
                            val w by animateDpAsState(if (on) 28.dp else 6.dp, tsuSpring(), label = "dot")
                            Box(
                                Modifier
                                    .width(44.dp)
                                    .fillMaxHeight()
                                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { pickedBlock = b.id }
                                    .semantics { contentDescription = b.title; selected = on },
                                contentAlignment = Alignment.Center,
                            ) { Box(Modifier.width(w).height(6.dp).background(if (on) TsuyokuColors.White else TsuyokuColors.White.copy(alpha = 0.45f), RoundedCornerShape(3.dp))) }
                        }
                    }
                }
            }

            // Weather and the sky.
            WeatherRow(
                now = minuteNow,
                is24 = is24,
                weather = weather,
                place = settings.weatherPlace,
                refreshFailed = weatherFailed,
                onRefresh = { refreshWeather++ },
                onPickPlace = { pickingPlace = true },
                tsuyo = if (false && settings.tsuyo) com.tsuyoku.ui.components.TsuyoSituation(
                    hour = minuteNow.hour, date = today, streak = streak, goalsMet = goalsMet,
                ) else null,
                onRareTsuyo = {
                    scope.launch { container.badges.unlockSecret(com.tsuyoku.ui.components.GoldTsuyo.BADGE, System.currentTimeMillis()) }
                    goldLap = true
                },
            )
            if (goldLap) com.tsuyoku.ui.components.GoldLap(onDone = { goldLap = false })
            // Item 18: swipe up, up, down, down on Home for the secret block game.
            if (secretGame) com.tsuyoku.ui.components.TsuDialog(title = "Secret: block stack", onDismiss = { secretGame = false }) {
                com.tsuyoku.ui.games.BlockStackGame(Modifier.fillMaxWidth().height(360.dp))
            }

            // Today's (or the picked day's) overall score, and the three parts.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                val dayLabel = if (shownDay == today) "today" else shownDay.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                TickDial(scores[pickedDay.coerceIn(0, 6)], dayLabel, Modifier.size(150.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    val reps = WorkoutStats.repsOn(log.sessions, favourite, shownDay)
                    val goal = Goals.daily(favourite, settings, planFor(shownDay), shownDay)
                    if (timetable.plans(favourite, shownDay)) {
                        MiniCard(favourite.chip, "$reps/$goal", reps.toFloat() / max(1, goal)) { onTab(AppTab.WORKOUT) }
                    } else {
                        // Not planned (or a rest day): just the count, no goal bar.
                        MiniCard(favourite.chip, if (reps == 0 && timetable.isRest(shownDay)) "Rest day" else "$reps ${favourite.measure.short}", 0f, showBar = false) { onTab(AppTab.WORKOUT) }
                    }
                    val ml = WaterStats.totalOn(water, shownDay)
                    MiniCard("Water", com.tsuyoku.data.Units.water(ml), ml.toFloat() / max(1, water.goalMl)) { onTab(AppTab.WATER) }
                    val st = steps?.on(shownDay)
                    MiniCard("Steps", st?.let { String.format(Locale.getDefault(), "%,d", it) } ?: "–", (st ?: 0).toFloat() / max(1, com.tsuyoku.data.StepGoals.on(settings, shownDay))) { onTab(AppTab.STEPS) }
                }
            }

            // Calories for the picked day; existing users are asked for their details once.
            if (!profile.asked) {
                com.tsuyoku.ui.components.GlassCard(spacing = 10.dp) {
                    Text("See calories burned", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
                    Text("Add your age, height, weight and sex. They stay on this phone.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton("Add details", onClick = { editingProfile = true }, modifier = Modifier.weight(1f), height = 44.dp)
                        com.tsuyoku.ui.components.SecondaryButton("Not now", onClick = { scope.launch { container.profile.markAsked() } }, modifier = Modifier.weight(1f), height = 44.dp)
                    }
                }
            } else {
                val kcal = Calories.forDay(shownDay, profile, runs.runs, log.sessions, steps?.on(shownDay))
                MiniCard(
                    "Calories" + if (shownDay == today) "" else " " + shownDay.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    kcal?.let { Calories.format(it.total) } ?: "add details",
                    progress = 0f,
                    showBar = false,
                    modifier = Modifier.sharedSource(com.tsuyoku.ui.components.SharedKeys.CALORIES, Corners.Chip),
                    onClick = onOpenCalories,
                )
            }

            WeekStrip(week, scores, pickedDay) { pickedDay = it }

            PrimaryButton("Start next set", onClick = { onTab(AppTab.WORKOUT) }, height = 52.dp)
        }
    }

    if (editingProfile) com.tsuyoku.ui.settings.ProfileDialog(onDismiss = { editingProfile = false })

    if (pickingPlace) PlacePicker(
        current = settings.weatherPlace,
        onPick = { place ->
            pickingPlace = false
            scope.launch {
                container.settings.update { it.copy(weatherPlace = place) }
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

/** Home's line when there's nothing to swipe through: no timetable yet, or a rest day. */
@Composable
private fun PlanNote(title: String, text: String, action: String, modifier: Modifier = Modifier, onAction: () -> Unit) {
    com.tsuyoku.ui.components.GlassCard(modifier, spacing = 8.dp) {
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp), color = TsuyokuColors.White)
        Text(text, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
        SecondaryButton(action, onClick = onAction, height = 44.dp)
    }
}

/** "Push-ups 20/40 reps", "Run 1.2/3 km", "Water 750/2,000 ml", from real data. */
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
        ItemKind.WATER -> "Water ${com.tsuyoku.data.Units.waterText(d.waterMl)}/${com.tsuyoku.data.Units.water(item.target ?: d.waterGoalMl)}"
        ItemKind.STEPS -> d.steps?.let { "Steps %,d/%,d".format(it, item.target ?: d.stepGoal) } ?: "Steps not set up"
    }
}

private fun formatTime(t: LocalTime, is24: Boolean): String =
    if (is24) t.format(DateTimeFormatter.ofPattern("H:mm")) else t.format(DateTimeFormatter.ofPattern("h:mm"))

private fun ampm(t: LocalTime) = if (t.hour < 12) "AM" else "PM"

@Composable
private fun TimeTile(time: LocalTime, is24: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .height(80.dp)
            .pressScale(interaction)
            .glass(Corners.CardLarge, fill = Color.White.copy(alpha = 0.14f))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "${formatTime(time, is24)} ${if (is24) "" else ampm(time)}. Change time" },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RollingNumber(formatTime(time, is24), MaterialTheme.typography.headlineLarge, color = TsuyokuColors.White)
        if (!is24) Text(" ${ampm(time)}", style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.White, modifier = Modifier.padding(top = 12.dp))
    }
}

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
    tsuyo: com.tsuyoku.ui.components.TsuyoSituation? = null,
    onRareTsuyo: () -> Unit = {},
) {
    val context = LocalContext.current
    val snapshot = (weather as? WeatherState.Ready)?.snapshot
    Row(Modifier.fillMaxWidth().heightIn(min = 200.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                // Item 18: 11:11, make a wish (the clock turns lime with a tiny star).
                val wish = com.tsuyoku.ui.eggs.Eggs.wishTime(now.hour, now.minute)
                RollingNumber(formatTime(now.toLocalTime(), is24), MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp), color = if (wish) TsuyokuColors.Lime else TsuyokuColors.White)
                if (wish) Text(" ✦", color = TsuyokuColors.Lime, fontSize = 18.sp, modifier = Modifier.semantics { contentDescription = "11:11, make a wish" })
                if (!is24) Text(" ${ampm(now.toLocalTime())}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 3.dp))
            }
            Text(now.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())), style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted, modifier = Modifier.padding(bottom = 6.dp))
            when (weather) {
                WeatherState.Off -> {
                    Text("Weather is off", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
                    Text("Turn it on in Settings to see local weather.", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                }
                WeatherState.NotSetUp -> {
                    Text("Weather not set up", style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White)
                    Text("Add a WeatherAPI.com key to show local weather.", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                }
                WeatherState.NeedsLocation -> {
                    Text("–${com.tsuyoku.data.Units.tempUnit}", style = MaterialTheme.typography.displaySmall.copy(fontSize = 42.sp), color = TsuyokuColors.White)
                    Text("Allow approximate location for Tsuyoku in Settings, or pick a place with the pin.", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                }
                WeatherState.Loading -> Text("–${com.tsuyoku.data.Units.tempUnit}", style = MaterialTheme.typography.displaySmall.copy(fontSize = 42.sp), color = TsuyokuColors.White)
                is WeatherState.Failed -> {
                    Text("–${com.tsuyoku.data.Units.tempUnit}", style = MaterialTheme.typography.displaySmall.copy(fontSize = 42.sp), color = TsuyokuColors.White)
                    Text(weather.message, style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                }
                is WeatherState.Ready -> {
                    val w = weather.snapshot
                    Text(w.tempC?.let { com.tsuyoku.data.Units.temp(it) } ?: "–${com.tsuyoku.data.Units.tempUnit}", style = MaterialTheme.typography.displaySmall.copy(fontSize = 42.sp), color = TsuyokuColors.White)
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
            if (weather !is WeatherState.NotSetUp && weather !is WeatherState.Off) {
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
                    "Weather by WeatherAPI.com",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = TsuyokuColors.Muted,
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .clickable(role = Role.Button) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.weatherapi.com/"))) }
                        }
                        .padding(top = 8.dp),
                )
            }
        }
        Box {
            SkyDial(now, snapshot, is24, Modifier.size(200.dp))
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
            drawCircle(Color(0xFF2A20CC), 52f * s, c)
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
 * Pick the weather's place by hand: type a town, pick from WeatherAPI.com's matches, or go back
 * to the current location. What you type is sent to WeatherAPI.com to search.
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
        Text("Search by WeatherAPI.com. Only what you type is sent.", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TsuyokuColors.Muted)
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

/** 48 ticks over a 270° arc; lit (lime) up to [percent], with the number rolling in the middle. */
@Composable
private fun TickDial(percent: Int, label: String, modifier: Modifier = Modifier) {
    val lit = (percent / 100f * 48).roundToInt().coerceIn(0, 48)
    val colors = (0 until 48).map { k ->
        animateColorAsState(if (k < lit) TsuyokuColors.Lime else Color.White.copy(alpha = 0.2f), tween(250, delayMillis = k * 12), label = "tick").value
    }
    Box(modifier.semantics { contentDescription = "$percent percent $label" }) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.width / 270f
            val c = Offset(135f * s, 135f * s)
            for (k in 0 until 48) {
                val a = Math.toRadians(135.0 + k * 270.0 / 47.0)
                val ca = cos(a).toFloat()
                val sa = sin(a).toFloat()
                drawLine(colors[k], Offset(c.x + 106f * s * ca, c.y + 106f * s * sa), Offset(c.x + 128f * s * ca, c.y + 128f * s * sa), 9f * s, cap = StrokeCap.Round)
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 50.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.Bottom) {
                RollingNumber(percent.toString(), MaterialTheme.typography.headlineLarge, color = TsuyokuColors.White)
                Text("%", style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 4.dp))
            }
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TsuyokuColors.White)
        }
    }
}

@Composable
private fun MiniCard(title: String, value: String, progress: Float, showBar: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val fill by animateFloatAsState(progress.coerceIn(0f, 1f), tween(500), label = "mini")
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = 45.dp)
            .pressScale(interaction)
            .glass(Corners.Chip)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp), color = TsuyokuColors.White)
        }
        if (showBar) Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.2f))) {
            Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(TsuyokuColors.Lime))
        }
    }
}

/** Seven days ending today; tap one to see its score in the dial and cards. */
@Composable
private fun WeekStrip(days: List<LocalDate>, scores: List<Int>, picked: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        days.forEachIndexed { i, day ->
            val on = i == picked
            val color by animateColorAsState(if (on) TsuyokuColors.Lime else Color.White.copy(alpha = 0.55f), tween(250), label = "weekBar")
            val h by animateFloatAsState(scores[i] / 100f, tsuSpring(), label = "weekH")
            val name = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
            Column(
                Modifier
                    .weight(1f)
                    .height(64.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onPick(i) }
                    .semantics { contentDescription = "$name: ${scores[i]} percent"; selected = on },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(h.coerceIn(0f, 1f)).background(color))
                }
                Text(name, style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.White, textAlign = TextAlign.Center)
            }
        }
    }
}
