package com.tsuyoku.ui.workout

import com.tsuyoku.ui.components.sharedSource
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Goals
import com.tsuyoku.data.Measure
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.data.plan
import com.tsuyoku.data.plans
import com.tsuyoku.muscleup.MuscleUpSteps
import com.tsuyoku.trainer.TrainerPlan
import com.tsuyoku.ui.components.ChartRange
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.GlassCard
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.NavClearance
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.RangeToggle
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.Stepper
import com.tsuyoku.ui.components.TabFrame
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.glass
import com.tsuyoku.ui.components.pressScale
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.home.RepChart
import com.tsuyoku.ui.home.RepPeriod
import com.tsuyoku.ui.theme.TsuyokuColors
import com.tsuyoku.ui.theme.tsuSpring
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt

private const val LEVELS = 12
private const val HOLD_MS = 600L

/**
 * The Workout tab (Reps.dc.html): your three favourite workouts as chips (hold one to change
 * it), a big rolling count, percent of today's goal, a block chart per period, stats and the
 * main action: the camera counter, or logging by hand. All numbers come from saved sets.
 */
@Composable
fun WorkoutScreen(
    /** Opens the camera counter for a workout (null, the hidden auto-detect counter, isn't offered now). */
    onStartCounter: (ExerciseType?) -> Unit,
    onHistory: () -> Unit,
    onBadges: () -> Unit = {},
    onMuscleUpSteps: () -> Unit,
    /** Opens the full-screen map for a walk or run route (running, briskwalk). */
    onOpenMap: (String) -> Unit = {},
    onOpenTimetable: () -> Unit = {},
) {
    val context = LocalContext.current
    val container = context.appContainer
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val reduce = rememberReduceMotion()
    val today = LocalDate.now()

    var slot by rememberSaveable { mutableIntStateOf(0) }
    var range by rememberSaveable { mutableStateOf(ChartRange.WEEK) }
    var editing by remember { mutableStateOf<Int?>(null) }
    // A workout picked with the plus button: shown without replacing one of the three chips.
    var chosen by rememberSaveable { mutableStateOf<ExerciseType?>(null) }
    var choosing by remember { mutableStateOf(false) }
    var showGoal by rememberSaveable { mutableStateOf(false) }
    var showLog by rememberSaveable { mutableStateOf(false) }
    // Opened from the "Start <workout>" shortcut for a hand-logged favourite: show its log dialog.
    val pending by container.pendingLog.collectAsStateWithLifecycle()
    LaunchedEffect(pending) {
        pending?.let { t ->
            if (t in settings.favourites) { slot = settings.favourites.indexOf(t); chosen = null } else chosen = t
            showLog = true
            container.pendingLog.value = null
        }
    }

    val favourites = settings.favourites
    val extra = chosen?.takeIf { it !in favourites }
    val type = extra ?: favourites.getOrElse(slot) { favourites.first() }
    var picked by rememberSaveable(range, type) { mutableStateOf(RepChart.defaultSelection(range)) }

    // Running and brisk walking minutes come from GPS walks/runs (moving time) plus any older
    // hand-logged minutes. Derived for this screen only, never saved.
    val runs by container.runs.log.collectAsStateWithLifecycle()
    val gpsKind = when (type) {
        ExerciseType.RUNNING -> com.tsuyoku.data.ActivityKind.RUN
        ExerciseType.BRISK_WALK -> com.tsuyoku.data.ActivityKind.BRISK_WALK
        else -> null
    }
    val sessions = if (gpsKind == null) log.sessions else log.sessions + runs.runs.filter { it.kind == gpsKind }.map {
        com.tsuyoku.data.WorkoutSession(
            id = "gps-${it.id}", type = type, startedAtMs = it.startedAtMs, endedAtMs = it.endedAtMs,
            reps = (((it.movingMs.takeIf { m -> m > 0 } ?: it.activeDurationMs) + 30_000) / 60_000).toInt(),
        )
    }
    val periods = RepChart.periods(sessions, type, range, today)
    val selected = picked?.takeIf { it in periods.indices }
    val value = selected?.let { periods[it].reps } ?: periods.sumOf { it.reps }
    val setsInView = selected?.let { periods[it].sets } ?: periods.sumOf { it.sets }
    val sets = sessions.filter { it.type == type }
    // Part 1e: the best at the depth you count at now (camera sets), so an easier depth never sets the bar.
    val best = (if (type.camera) WorkoutStats.bestSet(sessions, type, com.tsuyoku.data.RepDepths.keyFor(type, settings)) else 0)
        .takeIf { it > 0 } ?: WorkoutStats.bestSet(sessions.filter { it.byHand || !type.camera }, type)
    val streak = WorkoutStats.streakDays(sets.filter { it.reps > 0 }.map { WorkoutStats.localDate(it.startedAtMs) }.toSet(), today, settings.plan::isRest)
    val todayAmount = WorkoutStats.repsOn(sessions, type, today)
    val plan = progress.trainer.startedOnEpochDay?.let {
        val next = MuscleUpSteps.firstOrNull { s -> s.id !in progress.completedSteps }?.title
        TrainerPlan.weekPlan(progress.trainer, today, log.sessions, next).firstOrNull { p -> p.date == today }
    }
    val goal = Goals.daily(type, settings, plan, today)
    val planned = Goals.plannedReps(plan, type) != null

    // Clear and fill: switching workout or range drops lit blocks and numbers to zero at once,
    // then after 150 ms counts back up (8 steps over 520 ms, easing out) while blocks relight
    // from the bottom. Each switch restarts this, so quick switching never leaves stale values.
    var draining by remember { mutableStateOf(false) }
    var firstRun by remember { mutableStateOf(true) }
    LaunchedEffect(type, range) {
        if (firstRun || reduce) {
            firstRun = false
            return@LaunchedEffect
        }
        draining = true
        delay(150)
        draining = false
    }
    // Numbers go straight from old to new (RollingNumber animates each digit, so 1 to 14 never
    // passes through 6, 9, 0); only the bars drain and relight.
    fun scaled(n: Int) = n

    val whenText = if (selected == null || selected == RepChart.defaultSelection(range)) {
        if (range == ChartRange.MONTH) "this week" else "today"
    } else "on ${periods[selected].label}"

    Box(Modifier.fillMaxSize()) {
        TabFrame("Workout", trailing = { RangeToggle(range, onSelect = { range = it }) }) {
            // Favourites, with the hint and a way to History.
            Column {
                FavouriteChips(
                    favourites = favourites,
                    slot = if (extra != null) -1 else slot,
                    onSelect = { slot = it; chosen = null },
                    onHold = {
                        com.tsuyoku.ui.components.Haptics.heavy(view)
                        editing = it
                    },
                )
                // Hint (or the workout picked with +), History, then the + tucked at the end. The
                // hint gives way first on narrow screens or large text, so nothing overlaps.
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        if (extra != null) {
                            Text(
                                extra.chip,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                                color = TsuyokuColors.Ink,
                                maxLines = 1,
                                modifier = Modifier.background(TsuyokuColors.White, Corners.Chip).padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        } else {
                            Text("Hold a workout to change it", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .heightIn(min = 44.dp)
                            .clickable(role = Role.Button, onClick = onHistory),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "History",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                            color = TsuyokuColors.White,
                            maxLines = 1,
                            modifier = Modifier.glass(Corners.Chip).padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    // Badges (item 12), beside History.
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onBadges), contentAlignment = Alignment.Center) {
                        Text(
                            "Badges",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                            color = TsuyokuColors.White,
                            maxLines = 1,
                            modifier = Modifier.glass(Corners.Chip).padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    PlusButton(onClick = { choosing = true })
                }
            }

            // Count, caption and the lime goal box.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    RollingNumber(scaled(value).toString(), MaterialTheme.typography.displayLarge, color = TsuyokuColors.White)
                    Text("${type.unitPlural} $whenText", style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.White)
                    Text(if (type.camera) "Counted by camera" else if (gpsKind != null) "From your GPS ${gpsKind.noun}s" else "Logged by hand", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                }
                // Item 17: the goal box only for something planned today; nothing (no 0%) otherwise.
                val planned = settings.plan.plans(type, today)
                if (!planned && settings.plan.blocks.isEmpty()) {
                    SecondaryButton("Plan it", onClick = onOpenTimetable, height = 44.dp)
                }
                val boxInteraction = remember { MutableInteractionSource() }
                if (planned) Column(
                    Modifier
                        .pressScale(boxInteraction)
                        .clip(RoundedCorner16)
                        .background(TsuyokuColors.Lime)
                        .clickable(interactionSource = boxInteraction, indication = null, role = Role.Button) { showGoal = true }
                        .semantics { contentDescription = "${(todayAmount * 100 / max(1, goal))} percent of today's goal of $goal. Change goal" }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    RollingNumber("${scaled(todayAmount * 100 / max(1, goal))}%", MaterialTheme.typography.headlineSmall, color = TsuyokuColors.Ink)
                    Text("of daily goal", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Ink)
                }
            }

            if (type == ExerciseType.MUSCLE_UP) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("The muscle-up counter is in beta.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted, modifier = Modifier.weight(1f))
                    SecondaryButton("Muscle-up steps", onClick = onMuscleUpSteps, height = 44.dp)
                }
            }

            BlockChart(
                periods = periods,
                type = type,
                selected = selected,
                draining = draining,
                onSelect = { picked = if (picked == it && range == ChartRange.DAY) null else it },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )

            GlassCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatBlock(scaled(setsInView).toString(), if (setsInView == 1) "Set" else "Sets")
                    StatBlock(scaled(best).toString(), if (type.measure == Measure.MINUTES) "Longest" else "Best set")
                    StatBlock(streak.toString(), "Day streak")
                }
            }

            // Running and brisk walking are tracked on the map with GPS.
            val gpsRoute = when (type) {
                ExerciseType.RUNNING -> com.tsuyoku.data.ActivityKind.RUN.route
                ExerciseType.BRISK_WALK -> com.tsuyoku.data.ActivityKind.BRISK_WALK.route
                else -> null
            }
            if (gpsRoute != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    text = "Track with GPS",
                    onClick = { Haptics.tap(view); onOpenMap(gpsRoute) },
                    modifier = Modifier.weight(1f),
                )
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    text = when {
                        type.camera -> "Start set"
                        type.seconds -> "Log seconds"
                        type.measure == Measure.MINUTES -> "Log minutes"
                        else -> "Log reps"
                    },
                    onClick = { if (type.camera) onStartCounter(type) else showLog = true },
                    modifier = Modifier.weight(1f).then(if (type.camera) Modifier.sharedSource(com.tsuyoku.ui.components.SharedKeys.CAMERA, com.tsuyoku.ui.components.Corners.Button) else Modifier),
                )
                // Camera counting can always be skipped: log the set by hand instead.
                if (type.camera) SecondaryButton("Log by hand", onClick = { showLog = true }, height = 54.dp, modifier = Modifier.widthIn(min = 120.dp))
            }
            // Item 19: the "let the camera work out the exercise" link is hidden for now.
        }

        ChangeWorkoutSheet(
            slot = editing,
            favourites = favourites,
            onPick = { newType ->
                val s = editing ?: return@ChangeWorkoutSheet
                scope.launch { container.settings.replaceFavourite(s, newType) }
                slot = s
                chosen = null
                editing = null
            },
            onClose = { editing = null },
        )
        ChooseWorkoutSheet(
            shown = choosing,
            current = type,
            onPick = { picked ->
                val i = favourites.indexOf(picked)
                if (i >= 0) { slot = i; chosen = null } else chosen = picked
                Haptics.tick(view)
                choosing = false
            },
            onClose = { choosing = false },
        )
    }

    if (showGoal) {
        var draft by remember(type) { mutableIntStateOf(settings.goals[type] ?: type.defaultGoal) }
        TsuDialog(
            title = "Daily goal for ${type.label.lowercase()}",
            onDismiss = { showGoal = false },
            confirmText = "Save goal",
            dismissText = "Cancel",
            onConfirm = {
                scope.launch { container.settings.setGoal(type, draft) }
                Haptics.confirm(view)
                showGoal = false
            },
        ) {
            val goalValues = remember(type) { (Goals.step(type)..type.measure.max step Goals.step(type)).toList() }
            com.tsuyoku.ui.components.WheelPicker(
                values = goalValues,
                selected = goalValues.minByOrNull { kotlin.math.abs(it - draft) } ?: draft,
                onSelect = { draft = it },
                label = { it.toString() },
                unit = type.measure.short,
                description = "Daily goal",
            )
            if (planned) {
                Text(
                    "Today's trainer plan sets this goal ($goal). Yours applies on days the plan doesn't cover ${type.label.lowercase()}.",
                    style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted,
                )
            }
        }
    }

    if (showLog) {
        val m = type.measure
        var amount by remember(type) { mutableIntStateOf(m.logStart) }
        TsuDialog(
            title = "Log ${type.label.lowercase()}",
            onDismiss = { showLog = false },
            confirmText = "Save",
            dismissText = "Cancel",
            onConfirm = {
                val now = System.currentTimeMillis()
                val set = com.tsuyoku.data.WorkoutSession(type = type, startedAtMs = now, endedAtMs = now, reps = amount, byHand = true)
                scope.launch { container.workouts.add(set) }
                com.tsuyoku.ui.components.Notices.undo("Logged $amount ${type.measure.short}") {
                    container.appScope.launch { container.workouts.delete(set.id) }
                }
                Haptics.confirm(view)
                showLog = false
            },
        ) {
            if (type.seconds) com.tsuyoku.ui.components.HoldTimer(onTime = { if (it > 0) amount = it.coerceIn(1, m.max) })
            val logValues = remember(type) { (m.logStep..m.max step m.logStep).toList() }
            com.tsuyoku.ui.components.WheelPicker(
                values = logValues,
                selected = logValues.minByOrNull { kotlin.math.abs(it - amount) } ?: amount,
                onSelect = { amount = it },
                label = { it.toString() },
                unit = m.short,
                description = "Amount",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (add in m.quickAdds) {
                    SecondaryButton("+$add", onClick = { amount = minOf(m.max, amount + add) }, modifier = Modifier.weight(1f), height = 44.dp)
                }
            }
            Text("Saved as one set, like a counted one, and shown in History.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        }
    }
}

private val RoundedCorner16 = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)

@Composable
private fun StatBlock(value: String, label: String) {
    Column {
        RollingNumber(value, MaterialTheme.typography.headlineSmall.copy(fontSize = 23.sp), color = TsuyokuColors.White)
        Text(label, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
    }
}

/**
 * Three chips with a white highlight that slides to the selected one. A tap selects; holding
 * for 600 ms (a lime bar fills along the bottom) changes that slot's workout.
 */
@Composable
private fun FavouriteChips(
    favourites: List<ExerciseType>,
    slot: Int,
    onSelect: (Int) -> Unit,
    onHold: (Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxWidth().glass(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).padding(4.dp)) {
        val chipWidth = maxWidth / 3
        // slot is -1 while a workout from the plus button is shown: the highlight fades out in place.
        var lastSlot by remember { mutableIntStateOf(0) }
        if (slot >= 0) lastSlot = slot
        val x by animateDpAsState(chipWidth * lastSlot, tsuSpring(), label = "chipHighlight")
        val alpha by animateFloatAsState(if (slot >= 0) 1f else 0f, tween(250), label = "chipHighlightAlpha")
        Box(Modifier.offset(x = x).width(chipWidth).height(46.dp).graphicsLayer { this.alpha = alpha }.background(TsuyokuColors.White, Corners.Chip))
        Row {
            favourites.forEachIndexed { i, type ->
                val on = i == slot
                val fg by animateColorAsState(if (on) TsuyokuColors.Ink else TsuyokuColors.White, tween(300), label = "chipFg")
                val charge = remember { Animatable(0f) }
                var held by remember { mutableStateOf(false) }
                Box(
                    Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(Corners.Chip)
                        .pointerInput(i) {
                            detectTapGestures(
                                onPress = {
                                    held = false
                                    val hold = scope.launch {
                                        charge.snapTo(0f)
                                        charge.animateTo(1f, tween(HOLD_MS.toInt(), easing = LinearEasing))
                                        held = true
                                        onHold(i)
                                    }
                                    tryAwaitRelease()
                                    hold.cancel()
                                    scope.launch { charge.snapTo(0f) }
                                },
                                onTap = { if (!held) onSelect(i) },
                            )
                        }
                        .semantics {
                            role = Role.Tab
                            selected = on
                            contentDescription = type.label
                            onClick(label = "Select") { onSelect(i); true }
                            onLongClick(label = "Change workout") { onHold(i); true }
                            customActions = listOf(CustomAccessibilityAction("Change workout") { onHold(i); true })
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(type.chip, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp), color = fg, maxLines = 1)
                    if (charge.value > 0f) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(start = 12.dp, end = 12.dp, bottom = 4.dp)
                                .fillMaxWidth()
                                .height(3.dp)
                                .graphicsLayer {
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                    scaleX = charge.value
                                }
                                .background(TsuyokuColors.Lime, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)),
                        )
                    }
                }
            }
        }
    }
}

/**
 * One column per period, 12 rounded blocks each. Unlit blocks (white 13%) are always there; lit
 * ones are white, lime in the selected column. Clearing is fast (80 ms, all together); filling
 * runs bottom-up, 32 ms per level, 160 ms each.
 */
@Composable
private fun BlockChart(
    periods: List<RepPeriod>,
    type: ExerciseType,
    selected: Int?,
    draining: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val top = max(1, periods.maxOfOrNull { it.reps } ?: 0)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        periods.forEachIndexed { i, period ->
            val lit = if (period.reps > 0) max(1, (period.reps.toFloat() / top * LEVELS).roundToInt()) else 0
            val on = selected == null || selected == i
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onSelect(i) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${period.description}: ${period.reps} ${type.unitPlural}"
                        this.selected = selected == i
                    },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (row in 0 until LEVELS) {
                    val level = LEVELS - 1 - row // 0 is the bottom block
                    val isLit = !draining && level < lit
                    val target = when {
                        !isLit -> TsuyokuColors.Unlit
                        on -> TsuyokuColors.Lime
                        else -> TsuyokuColors.White
                    }
                    val color by animateColorAsState(
                        target,
                        if (draining) tween(80) else tween(160, delayMillis = level * 32),
                        label = "block",
                    )
                    Box(Modifier.weight(1f).fillMaxWidth().background(color, Corners.Block))
                }
                Text(
                    period.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = TsuyokuColors.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    maxLines = 1,
                )
            }
        }
    }
}

/** The sheet that replaces a favourite: every workout; picking one in another slot swaps them. */
@Composable
private fun ChangeWorkoutSheet(
    slot: Int?,
    favourites: List<ExerciseType>,
    onPick: (ExerciseType) -> Unit,
    onClose: () -> Unit,
) {
    var lastSlot by remember { mutableIntStateOf(0) }
    if (slot != null) lastSlot = slot
    WorkoutSheet(
        shown = slot != null,
        title = "Replace ${favourites.getOrNull(lastSlot)?.chip ?: ""}",
        isCurrent = { favourites.getOrNull(lastSlot) == it },
        isMarked = { it in favourites },
        markedNote = ", swaps with its slot",
        onPick = onPick,
        onClose = onClose,
    )
}

/** The plus button's sheet: pick any workout to see and log it, leaving the three chips as they are. */
@Composable
private fun ChooseWorkoutSheet(shown: Boolean, current: ExerciseType, onPick: (ExerciseType) -> Unit, onClose: () -> Unit) {
    WorkoutSheet(
        shown = shown,
        title = "Choose a workout",
        isCurrent = { it == current },
        isMarked = { false },
        markedNote = "",
        onPick = onPick,
        onClose = onClose,
    )
}

@Composable
private fun WorkoutSheet(
    shown: Boolean,
    title: String,
    isCurrent: (ExerciseType) -> Boolean,
    isMarked: (ExerciseType) -> Boolean,
    markedNote: String,
    onPick: (ExerciseType) -> Unit,
    onClose: () -> Unit,
) {
    AnimatedVisibility(shown, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xA6080628))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
                .semantics { contentDescription = "Close" },
        )
    }
    AnimatedVisibility(
        shown,
        enter = slideInVertically(tsuSpring()) { it / 3 } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(200)) { it / 3 } + fadeOut(tween(150)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier
                    .navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, bottom = NavClearance - 4.dp)
                    .fillMaxWidth()
                    .background(TsuyokuColors.Ink, Corners.Sheet)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp),
                    color = TsuyokuColors.White,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                // Scrolls once the list is longer than the space above the nav.
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExerciseType.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { type ->
                            val current = isCurrent(type)
                            val inOther = !current && isMarked(type)
                            val interaction = remember { MutableInteractionSource() }
                            Box(
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp)
                                    .pressScale(interaction)
                                    .clip(Corners.Chip)
                                    .background(
                                        when {
                                            current -> TsuyokuColors.Lime
                                            inOther -> Color(0xFF3A36A8)
                                            else -> Color(0xFF242060)
                                        },
                                    )
                                    .clickable(interactionSource = interaction, indication = null, role = Role.Button) { onPick(type) }
                                    .semantics { contentDescription = type.pickerLabel + ", " + type.trackLabel + if (inOther) markedNote else "" }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(type.chip, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp), color = if (current) TsuyokuColors.Ink else TsuyokuColors.White)
                                    Text(type.trackLabel, style = MaterialTheme.typography.labelSmall, color = (if (current) TsuyokuColors.Ink else TsuyokuColors.White).copy(alpha = 0.7f))
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

/** A small round plus, tucked at the end of the row under the chips; 44 dp to touch. */
@Composable
private fun PlusButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(44.dp)
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Choose another workout" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(30.dp).glass(androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.size(12.dp)) {
                val w = 1.8.dp.toPx()
                drawLine(TsuyokuColors.Lime, androidx.compose.ui.geometry.Offset(size.width / 2, 0f), androidx.compose.ui.geometry.Offset(size.width / 2, size.height), w, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(TsuyokuColors.Lime, androidx.compose.ui.geometry.Offset(0f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width, size.height / 2), w, androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
    }
}
