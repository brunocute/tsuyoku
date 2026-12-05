package com.tsuyoku.ui.steps

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.AppSettings
import com.tsuyoku.data.StepSource
import com.tsuyoku.steps.StepAccess
import com.tsuyoku.steps.StepChart
import com.tsuyoku.steps.StepMath
import com.tsuyoku.steps.StepProblem
import com.tsuyoku.steps.StepState
import com.tsuyoku.steps.StepsRepository
import com.tsuyoku.ui.components.BarChart
import com.tsuyoku.ui.components.ChartBar
import com.tsuyoku.ui.components.ChartRange
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.GlassCard
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.RangeToggle
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.Stepper
import com.tsuyoku.ui.components.TabFrame
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.pressScale
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.TsuyokuColors
import com.tsuyoku.ui.theme.tsuSpring
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

/**
 * Steps for [source], reloaded when the screen comes back and every 30 s while it's visible.
 * Shared by the Steps and Home tabs. Null until the first read finishes.
 */
@Composable
fun rememberStepState(source: StepSource?, refresh: Int = 0): StepState? {
    val context = LocalContext.current
    val repo = context.appContainer.steps
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var state by remember(source) { mutableStateOf<StepState?>(null) }
    LaunchedEffect(source, refresh, lifecycle) {
        if (source == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                state = repo.load(source)
                delay(30_000)
            }
        }
    }
    return state
}

private fun Int.withCommas(): String = String.format(Locale.getDefault(), "%,d", this)

private val Swap = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)

/**
 * The Steps tab (Steps.dc.html): step source, a rolling count, progress towards the step goal,
 * D / W / M bars that grow from the bottom and estimated distance, energy and active time.
 */
@Composable
fun StepsScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val container = context.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val profile by container.profile.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val reduce = rememberReduceMotion()
    val source = settings.stepSource ?: StepSource.HEALTH_CONNECT
    var refresh by remember { mutableIntStateOf(0) }
    val state = rememberStepState(source, refresh)
    val today = LocalDate.now()

    var range by rememberSaveable { mutableStateOf(ChartRange.WEEK) }
    var picked by rememberSaveable(range) { mutableStateOf(StepChart.defaultSelection(range)) }
    var showGoal by rememberSaveable { mutableStateOf(false) }
    var asked by rememberSaveable { mutableStateOf(false) }

    fun reload() {
        refresh++
        StepsRepository.schedule(context, source)
    }
    val healthLauncher = rememberLauncherForActivityResult(StepAccess.healthConnectContract()) { asked = true; reload() }
    val activityLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { asked = true; reload() }

    val history = state?.history
    val periods = history?.let { StepChart.periods(it, range, today) }.orEmpty()
    val selected = picked?.takeIf { it in periods.indices }
    val value = selected?.let { periods[it].steps } ?: periods.sumOf { it.steps }
    val isDefault = selected == null || selected == StepChart.defaultSelection(range)
    val caption = "steps " + if (isDefault) (if (range == ChartRange.MONTH) "this week" else "today") else "on ${periods[selected!!].label}"
    // Item 18: D is today; W is the picked day against that day's goal; M is the picked week
    // against the goals of its 7 days. Each day uses the goal that applied then.
    val pickedDay: java.time.LocalDate = when (range) {
        ChartRange.WEEK -> today.minusDays((6 - (selected ?: 6)).toLong())
        else -> today
    }
    val weekEnd = today.minusDays(7L * (3 - (selected ?: 3)))
    val goal = when (range) {
        ChartRange.MONTH -> (0..6).sumOf { com.tsuyoku.data.StepGoals.on(settings, weekEnd.minusDays(it.toLong())) }
        else -> com.tsuyoku.data.StepGoals.on(settings, pickedDay)
    }
    val goalTotal = when (range) {
        ChartRange.MONTH -> periods.getOrNull(selected ?: 3)?.steps ?: 0
        ChartRange.WEEK -> history?.on(pickedDay) ?: 0
        ChartRange.DAY -> history?.on(today) ?: 0
    }
    val pct = (goalTotal * 100 / maxOf(1, goal)).coerceAtMost(100)
    val pctFor = when (range) {
        ChartRange.DAY -> "of today's goal"
        ChartRange.WEEK -> if (pickedDay == today) "of today's goal" else "of the goal on ${periods.getOrNull(selected ?: 6)?.description ?: ""}"
        ChartRange.MONTH -> if ((selected ?: 3) == 3) "of this week's goal" else "of the goal ${periods.getOrNull(selected ?: 3)?.description?.lowercase() ?: ""}"
    }

    // Switching D / W / M slides the content in (mockup: swap .45s).
    val swap = remember { Animatable(1f) }
    var firstRange by remember { mutableStateOf(true) }
    LaunchedEffect(range) {
        if (firstRange || reduce) {
            firstRange = false
            return@LaunchedEffect
        }
        swap.snapTo(0f)
        swap.animateTo(1f, tween(450, easing = Swap))
    }
    val swapModifier = Modifier.graphicsLayer {
        alpha = swap.value
        translationX = (1f - swap.value) * 28.dp.toPx()
        scaleX = 0.97f + 0.03f * swap.value
        scaleY = 0.97f + 0.03f * swap.value
    }

    TabFrame("Steps", onBack = onBack, trailing = { RangeToggle(range, onSelect = { range = it }) }) {
        // Source selector, the one-line explanation and any fix.
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SourceButton("Health Connect", source == StepSource.HEALTH_CONNECT, Modifier.weight(1f)) {
                    scope.launch { container.settings.setStepSource(StepSource.HEALTH_CONNECT) }
                }
                SourceButton("This phone", source == StepSource.PHONE, Modifier.weight(1f)) {
                    scope.launch { container.settings.setStepSource(StepSource.PHONE) }
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    note(source, state),
                    style = MaterialTheme.typography.labelSmall,
                    color = TsuyokuColors.Muted,
                    modifier = Modifier.weight(1f),
                )
                fixAction(context, source, state?.problem, asked)?.let { (label, action) ->
                    SecondaryButton(label, height = 36.dp, onClick = {
                        when (action) {
                            FixAction.ASK_HEALTH -> runCatching { healthLauncher.launch(StepAccess.healthPermissions) }
                            FixAction.ASK_ACTIVITY -> StepAccess.activityPermission?.let { activityLauncher.launch(it) }
                            FixAction.INSTALL -> runCatching { context.startActivity(StepAccess.installHealthConnectIntent()) }
                            FixAction.HEALTH_SETTINGS -> runCatching {
                                context.startActivity(Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"))
                            }.onFailure { openAppSettings(context) }
                            FixAction.APP_SETTINGS -> openAppSettings(context)
                        }
                    })
                }
            }
        }

        Column(swapModifier) {
            RollingNumber(if (history == null) "–" else value.withCommas(), MaterialTheme.typography.displayMedium, color = TsuyokuColors.White)
            Text(caption, style = MaterialTheme.typography.bodyLarge, color = TsuyokuColors.White)
        }

        StripedProgress(if (history == null) 0f else pct / 100f, "$pct%", height = 40.dp)
        Text(pctFor, style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)

        Box(Modifier.weight(1f).fillMaxWidth().then(swapModifier)) {
            if (history != null) {
                androidx.compose.runtime.key(range) {
                    BarChart(
                        bars = periods.map { ChartBar(it.label, it.steps, "${it.description}: ${it.steps} steps") },
                        selected = selected,
                        onSelect = { picked = if (picked == it && range == ChartRange.DAY) null else it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                Text(
                    if (state == null) "Reading steps…" else "Steps appear here once ${if (source == StepSource.PHONE) "the step sensor" else "Health Connect"} is set up.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TsuyokuColors.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp),
                )
            }
        }

        GlassCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                EstimateStat(if (history == null) "–" else String.format(Locale.getDefault(), "%.1f", StepMath.km(value)), "km")
                // Same estimate as the Calories screen; needs your details rather than guessing.
                val kcal = if (history == null) null else com.tsuyoku.data.Calories.forSteps(value, profile)
                EstimateStat(kcal?.let { "${Math.round(it)}" } ?: "–", if (kcal == null && history != null) "kcal (add details)" else "kcal")
                EstimateStat(if (history == null) "–" else StepMath.activeMinutes(value).toString(), "active min")
            }
            Text("Estimated from steps", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TsuyokuColors.Muted)
        }

        PrimaryButton("Set step goal", onClick = { showGoal = true })
    }

    if (showGoal) {
        var draft by remember { mutableIntStateOf(settings.stepGoal) }
        val view = androidx.compose.ui.platform.LocalView.current
        TsuDialog(
            title = "Daily step goal",
            onDismiss = { showGoal = false },
            confirmText = "Save goal",
            dismissText = "Cancel",
            onConfirm = {
                scope.launch { container.settings.setStepGoal(draft) }
                Haptics.confirm(view)
                showGoal = false
            },
        ) {
            Stepper(
                value = draft.withCommas(),
                unit = "steps",
                onMinus = { draft = (draft - 500).coerceAtLeast(1_000) },
                onPlus = { draft = (draft + 500).coerceAtMost(50_000) },
            )
            if (draft != AppSettings.DEFAULT_STEP_GOAL) {
                Text("The usual goal is 10,000.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            }
        }
    }
}

private enum class FixAction { ASK_HEALTH, ASK_ACTIVITY, INSTALL, HEALTH_SETTINGS, APP_SETTINGS }

/** One line saying where steps come from, or what's missing. */
private fun note(source: StepSource, state: StepState?): String = when {
    state?.error != null -> state.error
    source == StepSource.HEALTH_CONNECT -> when (state?.problem) {
        StepProblem.UNAVAILABLE -> "Health Connect isn't available on this phone. Try This phone instead."
        StepProblem.NEEDS_INSTALL_OR_UPDATE -> "Health Connect needs installing or updating."
        StepProblem.NO_PERMISSION -> "Tsuyoku needs permission to read your steps in Health Connect."
        else -> "Reads steps from Health Connect, including connected apps."
    }
    else -> when (state?.problem) {
        StepProblem.NO_SENSOR -> "This phone has no step sensor. Try Health Connect instead."
        StepProblem.NO_PERMISSION -> "Tsuyoku needs Physical activity permission to count steps."
        else -> "Counts with this phone's step sensor, checked every 15 minutes."
    }
}

/** The button that fixes what's missing, if anything can be fixed here. */
private fun fixAction(context: Context, source: StepSource, problem: StepProblem?, asked: Boolean): Pair<String, FixAction>? = when (problem) {
    StepProblem.NEEDS_INSTALL_OR_UPDATE -> "Install" to FixAction.INSTALL
    StepProblem.NO_PERMISSION -> when {
        // After a refusal the system may not ask again; then settings is the only way.
        asked && source == StepSource.HEALTH_CONNECT -> "Open settings" to FixAction.HEALTH_SETTINGS
        asked -> "Open settings" to FixAction.APP_SETTINGS
        source == StepSource.HEALTH_CONNECT -> "Allow" to FixAction.ASK_HEALTH
        else -> "Allow" to FixAction.ASK_ACTIVITY
    }
    else -> null
}

private fun openAppSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
}

@Composable
private fun SourceButton(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) TsuyokuColors.White else Color.Transparent, tween(300), label = "srcBg")
    val fg by animateColorAsState(if (on) TsuyokuColors.Ink else TsuyokuColors.White, tween(300), label = "srcFg")
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .height(46.dp)
            .pressScale(interaction)
            .clip(Corners.Chip)
            .background(bg)
            .border(1.dp, Color.White.copy(alpha = 0.22f), Corners.Chip)
            .clickable(interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics { selected = on },
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp), color = fg) }
}

@Composable
private fun EstimateStat(value: String, label: String) {
    Column {
        RollingNumber(value, MaterialTheme.typography.headlineSmall.copy(fontSize = 23.sp), color = TsuyokuColors.White)
        Text(label, style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
    }
}

/**
 * A striped track (thin white lines) with a lime fill that springs to [progress], its percent
 * written inside the fill's right end. Shared with Home's plan target.
 */
@Composable
fun StripedProgress(progress: Float, label: String, modifier: Modifier = Modifier, height: Dp = 46.dp) {
    val fill by animateFloatAsState(progress.coerceIn(0f, 1f), tsuSpring(), label = "stripe")
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(height / 2)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .semantics { contentDescription = label },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color.White.copy(alpha = 0.08f))
            var x = 0f
            val step = 7.dp.toPx()
            val w = 2.dp.toPx()
            while (x < size.width) {
                drawRect(Color.White.copy(alpha = 0.32f), topLeft = Offset(x, 0f), size = androidx.compose.ui.geometry.Size(w, size.height))
                x += step
            }
        }
        val width = maxOf(56.dp, maxWidth * fill)
        Box(
            Modifier.width(width).fillMaxSize().clip(shape).background(TsuyokuColors.Lime).padding(end = 14.dp),
            contentAlignment = Alignment.CenterEnd,
        ) { Text(label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), color = TsuyokuColors.Ink) }
    }
}
