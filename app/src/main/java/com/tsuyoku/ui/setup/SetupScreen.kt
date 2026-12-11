package com.tsuyoku.ui.setup

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.StepSource
import com.tsuyoku.data.Strictness
import com.tsuyoku.data.SlotActivity
import com.tsuyoku.data.Timetable
import com.tsuyoku.ui.timetable.summary
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.glass
import androidx.compose.ui.semantics.contentDescription
import com.tsuyoku.steps.StepAccess
import com.tsuyoku.steps.StepProblem
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.TsuHeader
import com.tsuyoku.ui.components.pressScale
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.TsuyokuColors
import com.tsuyoku.ui.theme.appBackground
import com.tsuyoku.ui.theme.tsuSpring
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Rise = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)

/**
 * Setup (Setup.dc.html): pick your top three workouts, how strict rep counting is, where steps
 * come from, then the daily timetable (or Later). The step permission is asked when you leave the
 * steps page; if it's refused or unavailable you finish anyway and the Steps tab offers to fix it.
 * The first time, it ends by offering a real counted set of push-ups ([onOpen] gets its route).
 * Run again from Settings, it starts from your current choices and deletes nothing.
 */
@Composable
fun SetupScreen(onDone: () -> Unit, onOpen: (String) -> Unit = {}) {
    val context = LocalContext.current
    val settings = context.appContainer.settings
    val scope = rememberCoroutineScope()
    // Setup run again from Settings (a step source was chosen before) starts from what's saved.
    val saved = remember { settings.value }
    val again = saved.stepSource != null
    var page by rememberSaveable { mutableIntStateOf(0) }
    val pages = if (again) 5 else 6
    // Whether the timetable page's times are saved, remembered for the page after it.
    var saveTimetable by rememberSaveable { mutableStateOf(true) }
    var picks by rememberSaveable { mutableStateOf(if (again) saved.favourites else listOf<ExerciseType>()) }
    var strictness by rememberSaveable { mutableStateOf(saved.strictness) }
    var source by rememberSaveable { mutableStateOf(saved.stepSource ?: StepSource.HEALTH_CONNECT) }
    val hcProblem = remember { StepAccess.healthConnectProblem(context) }

    // Suggested times for the timetable page; nothing is saved unless you choose "Start training".
    var times by rememberSaveable {
        mutableStateOf(SlotActivity.entries.mapIndexed { i, a -> saved.slotMinutes[a] ?: SuggestedTimes[i] })
    }

    val customTimetable = saved.timetable?.let { it.blocks.isNotEmpty() && it != Timetable.fromSlots(saved.slotMinutes) } == true
    fun finish(saveTimes: Boolean) {
        scope.launch {
            settings.completeSetup(picks, source, strictness)
            // The times become one daily block per activity. A timetable made in the editor is kept.
            if (saveTimes && !customTimetable) {
                val slots = SlotActivity.entries.mapIndexed { i, a -> a to times[i] }.toMap()
                settings.update { it.copy(slotMinutes = slots, timetable = Timetable.fromSlots(slots)) }
            }
            onDone()
        }
    }
    val healthLauncher = rememberLauncherForActivityResult(StepAccess.healthConnectContract()) { page = 3 }
    val activityLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { page = 3 }
    val profile by context.appContainer.profile.state.collectAsState()

    fun next() {
        if (picks.size < 3) return
        when (page) {
            0 -> page = 1
            1 -> page = 2
            // Asking for the step permission now; whatever the answer, carry on to the timetable.
            2 -> when (source) {
                StepSource.HEALTH_CONNECT ->
                    if (hcProblem == null) runCatching { healthLauncher.launch(StepAccess.healthPermissions) }.onFailure { page = 3 } else page = 3
                StepSource.PHONE -> {
                    val perm = StepAccess.activityPermission
                    if (perm != null && !StepAccess.hasActivityPermission(context)) activityLauncher.launch(perm) else page = 3
                }
            }
            // About you is optional: leaving it either way counts as asked.
            3 -> { scope.launch { context.appContainer.profile.markAsked() }; page = 4 }
            4 -> if (again) finish(saveTimes = true) else { saveTimetable = true; page = 5 }
            else -> {
                onOpen(FIRST_SET_ROUTE)
                finish(saveTimetable)
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .appBackground()
            .safeDrawingPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TsuHeader("Tsuyoku", trailing = {
            Text("${page + 1} of $pages", style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.White)
        })

        // The pages sit side by side (40 dp apart) and slide on a spring.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            val width = maxWidth
            val shift by animateFloatAsState(page.toFloat(), tsuSpring(), label = "setupPage")
            val stride = with(LocalDensity.current) { (width + 40.dp).toPx() }
            @Composable
            fun Page(index: Int, content: @Composable () -> Unit) {
                Box(Modifier.width(width).fillMaxSize().graphicsLayer {
                    translationX = (index - shift) * stride
                    alpha = if (kotlin.math.abs(index - shift) < 0.98f) 1f else 0f
                }) { content() }
            }
            Page(0) {
                PickPage(picks) { type ->
                    picks = when {
                        type in picks -> picks - type
                        picks.size < 3 -> picks + type
                        else -> picks
                    }
                }
            }
            Page(1) { StrictnessPage(strictness) { strictness = it } }
            Page(2) { SourcePage(source, hcProblem) { source = it } }
            Page(3) { AboutYouPage() }
            Page(4) {
                if (customTimetable) KeptTimetablePage(saved.timetable!!)
                else TimetablePage(times) { i, minutes -> times = times.toMutableList().also { it[i] = minutes } }
            }
            if (!again) Page(5) { FirstSetPage() }
        }

        if (page > 0) {
            Row(Modifier.fillMaxWidth()) {
                Box(
                    Modifier.weight(1f).height(44.dp).clickable(role = Role.Button) { page -= 1 },
                    contentAlignment = Alignment.Center,
                ) { Text("Back", style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), color = TsuyokuColors.White) }
                if (page == 4) {
                    Box(
                        Modifier.weight(1f).height(44.dp).clickable(role = Role.Button) {
                            if (again) finish(saveTimes = false) else { saveTimetable = false; page = 5 }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Text("Later", style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), color = TsuyokuColors.White) }
                }
                if (page == 5) {
                    Box(
                        Modifier.weight(1f).height(44.dp).clickable(role = Role.Button) { finish(saveTimetable) },
                        contentAlignment = Alignment.Center,
                    ) { Text("Not now", style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), color = TsuyokuColors.White) }
                }
            }
        }
        PrimaryButton(
            text = when {
                page == 5 -> "Count my first set"
                page == 4 -> if (again) "Start training" else "Next"
                page == 3 && profile.missing().isNotEmpty() -> "Skip for now"
                page > 0 -> "Next"
                picks.size < 3 -> "Pick ${3 - picks.size} more"
                else -> "Next"
            },
            onClick = ::next,
            enabled = picks.size == 3,
        )
    }
}

/** One short set of push-ups, the best-tested counter, as the last step of the first setup. */
internal const val FIRST_SET_ROUTE = "coach/PUSH_UP/1/5"

@Composable
private fun FirstSetPage() {
    Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        RiseIn(0) {
            Column {
                Text("Try it now.", style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
                Text("Do a few push-ups and watch them count.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
            }
        }
        listOf(
            "Prop your phone on the floor about 2 m to your side." to "Your whole body in view, side-on.",
            "Start with straight arms." to "Hold still until the frame turns lime.",
            "Stop whenever you like." to "Stop at once if anything hurts or you feel dizzy.",
        ).forEachIndexed { i, (title, sub) ->
            RiseIn(i + 1) {
                Column(Modifier.fillMaxWidth().glass(Corners.Card).padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White)
                    Text(sub, style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                }
            }
        }
        Text("The camera picture is read on this phone and isn't saved or uploaded.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
    }
}

/** Suggested start times for walk, run, push-ups and pull-ups (minutes after midnight). */
internal val SuggestedTimes = listOf(8 * 60, 18 * 60, 7 * 60, 19 * 60)

/** Page 2: how clean a rep must be for the camera to count it. */
@Composable
private fun StrictnessPage(level: Strictness, onPick: (Strictness) -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        RiseIn(0) {
            Column {
                Text("How strict?", style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
                Text("How clean a rep must be for the camera to count it. Change it any time in Settings.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
            }
        }
        StrictnessOptions(level, onPick, cardHeight = 92, rise = true)
    }
}

/** The three strictness cards, shared by setup (92 dp) and Settings (66 dp). */
@Composable
internal fun StrictnessOptions(level: Strictness, onPick: (Strictness) -> Unit, cardHeight: Int, rise: Boolean = false) {
    Strictness.entries.forEachIndexed { i, l ->
        val card = @Composable {
            OptionCard(
                title = l.label,
                subtitle = l.about,
                selected = l == level,
                selectedColor = TsuyokuColors.White,
                height = cardHeight,
                titleSize = 17,
                role = Role.RadioButton,
                onClick = { onPick(l) },
            )
        }
        if (rise) RiseIn(i + 1) { card() } else card()
    }
}

/** Metric or imperial (item 25): Settings and the intro only, never on the water screens. */
@Composable
internal fun UnitOptions(cardHeight: Int = 66) {
    val container = LocalContext.current.appContainer
    val units = container.settings.state.collectAsStateWithLifecycle().value.units
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        com.tsuyoku.data.UnitSystem.entries.forEach { u ->
            Box(Modifier.weight(1f)) {
                OptionCard(
                    title = u.label, subtitle = u.about, selected = u == units, selectedColor = TsuyokuColors.White,
                    height = cardHeight, titleSize = 17, role = Role.RadioButton,
                    onClick = { scope.launch { container.settings.setUnits(u) } },
                )
            }
        }
    }
}

/** Page 4: age, height, weight and sex for calorie estimates; skippable. */
@Composable
private fun AboutYouPage() {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        RiseIn(0) {
            Column {
                Text("About you.", style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
                Text("For estimating calories burned. Stored only on this phone. Skip it if you like; you can add it in Settings.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
            }
        }
        RiseIn(1) { UnitOptions() }
        RiseIn(2) { com.tsuyoku.ui.settings.ProfileFields(showAge = false) }
    }
}

/** Page 5 when you've already built a timetable of blocks: it's kept as it is. */
@Composable
private fun KeptTimetablePage(t: Timetable) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Your timetable stays.", style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
        Text(t.summary() + ". Change it any time in Settings > Timetable.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
    }
}

/** Page 5: a daily time for each activity (saved as one daily block each), or "Later". */
@Composable
private fun TimetablePage(times: List<Int>, onChange: (Int, Int) -> Unit) {
    val is24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Text("Set your timetable.", style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
            Text("When you'd like to walk, run and train each day. Later, in Settings > Timetable, you can group them into blocks, add targets and rest days.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
        }
        SlotActivity.entries.forEachIndexed { i, a ->
            val t = java.time.LocalTime.of(times[i] / 60, times[i] % 60)
            Row(
                Modifier.fillMaxWidth().glass(Corners.Card).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(a.label, style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White)
                    Text("${a.minutes} min", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
                }
                SecondaryButton("−", onClick = { onChange(i, Math.floorMod(times[i] - 15, 24 * 60)) }, height = 44.dp, modifier = Modifier.width(48.dp).semantics { contentDescription = "Earlier" })
                Row(Modifier.width(110.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                    RollingNumber(t.format(java.time.format.DateTimeFormatter.ofPattern(if (is24) "H:mm" else "h:mm")), MaterialTheme.typography.headlineSmall, color = TsuyokuColors.White)
                    if (!is24) Text(if (t.hour < 12) " AM" else " PM", style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 4.dp))
                }
                SecondaryButton("+", onClick = { onChange(i, Math.floorMod(times[i] + 15, 24 * 60)) }, height = 44.dp, modifier = Modifier.width(48.dp).semantics { contentDescription = "Later" })
            }
        }
    }
}

@Composable
private fun PickPage(picks: List<ExerciseType>, onToggle: (ExerciseType) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        RiseIn(0) {
            Column {
                Text("Pick your top 3.", style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
                Text("The workouts you do most. Hold one later to change it, or tap + for any other.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
            }
        }
        ExerciseType.entries.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEachIndexed { col, type ->
                    val rank = picks.indexOf(type)
                    RiseIn(row * 2 + col, Modifier.weight(1f)) {
                        OptionCard(
                            title = type.pickerLabel,
                            subtitle = when {
                                type.camera -> "Camera counts"
                                type == ExerciseType.RUNNING || type == ExerciseType.BRISK_WALK -> "Tracked with GPS"
                                else -> "Log by hand"
                            },
                            badge = if (rank >= 0) "${rank + 1}" else null,
                            selected = rank >= 0,
                            selectedColor = TsuyokuColors.Lime,
                            height = 68,
                            onClick = { onToggle(type) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourcePage(source: StepSource, hcProblem: StepProblem?, onPick: (StepSource) -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            Text("Count your steps.", style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
            Text("Choose where they come from.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
        }
        OptionCard(
            title = "Health Connect",
            subtitle = when (hcProblem) {
                null -> "Your phone plus connected apps"
                StepProblem.NEEDS_INSTALL_OR_UPDATE -> "Needs installing or updating; the Steps tab can help"
                else -> "Not available on this phone"
            },
            selected = source == StepSource.HEALTH_CONNECT,
            selectedColor = TsuyokuColors.White,
            height = 92,
            titleSize = 18,
            onClick = { onPick(StepSource.HEALTH_CONNECT) },
        )
        OptionCard(
            title = "This phone",
            subtitle = "Uses the built-in step sensor",
            selected = source == StepSource.PHONE,
            selectedColor = TsuyokuColors.White,
            height = 92,
            titleSize = 18,
            onClick = { onPick(StepSource.PHONE) },
        )
        Text(
            "Next, you'll be asked to let Tsuyoku read your step counts, to show them against your daily goal. They stay on this phone. If you say no, you can still finish and fix it on the Steps tab.",
            style = MaterialTheme.typography.bodySmall,
            color = TsuyokuColors.Muted,
        )
    }
}

/** A setup card: glass until selected, then [selectedColor] with ink text. */
@Composable
internal fun OptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    selectedColor: Color,
    height: Int,
    onClick: () -> Unit,
    badge: String? = null,
    titleSize: Int = 16,
    role: Role = Role.Checkbox,
) {
    val bg by animateColorAsState(if (selected) selectedColor else TsuyokuColors.GlassFaint, tween(300), label = "optBg")
    val fg by animateColorAsState(if (selected) TsuyokuColors.Ink else TsuyokuColors.White, tween(300), label = "optFg")
    val interaction = remember { MutableInteractionSource() }
    val shape = if (height > 85) Corners.CardLarge else Corners.Card
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = height.dp)
            .pressScale(interaction)
            .clip(shape)
            .background(bg)
            .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
            .clickable(interactionSource = interaction, indication = null, role = role, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = if (height > 85) 18.dp else 14.dp, vertical = 10.dp),
    ) {
        Column(Modifier.align(Alignment.CenterStart).padding(end = if (badge != null) 20.dp else 0.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = titleSize.sp), color = fg)
            Text(subtitle, style = MaterialTheme.typography.labelSmall.copy(fontSize = if (height > 85) 13.sp else 12.sp), color = fg.copy(alpha = 0.8f))
        }
        badge?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = fg, textAlign = TextAlign.End, modifier = Modifier.align(Alignment.TopEnd).padding(top = 10.dp))
        }
    }
}

/** The mockup's `rise`: fades in while moving up 18 dp, each item 45 ms after the one before. */
@Composable
internal fun RiseIn(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val reduce = rememberReduceMotion()
    val t = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduce) {
            delay(index * 45L)
            t.animateTo(1f, tween(600, easing = Rise))
        }
    }
    Box(modifier.graphicsLayer {
        alpha = t.value
        translationY = (1f - t.value) * 18.dp.toPx()
    }) { content() }
}
