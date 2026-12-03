package com.tsuyoku.ui.setup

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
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
 * First-launch setup (Setup.dc.html): pick your top three workouts, then where steps come from.
 * The step permission is asked when you continue; if it's refused or unavailable you finish
 * anyway and the Steps tab offers to fix it. Saves picks, source and "setup done" locally.
 */
@Composable
fun SetupScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val settings = context.appContainer.settings
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var picks by rememberSaveable { mutableStateOf(listOf<ExerciseType>()) }
    var source by rememberSaveable { mutableStateOf(StepSource.HEALTH_CONNECT) }
    val hcProblem = remember { StepAccess.healthConnectProblem(context) }

    fun finish() {
        scope.launch {
            settings.completeSetup(picks, source)
            onDone()
        }
    }
    val healthLauncher = rememberLauncherForActivityResult(StepAccess.healthConnectContract()) { finish() }
    val activityLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { finish() }

    fun next() {
        if (picks.size < 3) return
        if (page == 0) {
            page = 1
            return
        }
        when (source) {
            StepSource.HEALTH_CONNECT ->
                if (hcProblem == null) runCatching { healthLauncher.launch(StepAccess.healthPermissions) }.onFailure { finish() } else finish()
            StepSource.PHONE -> {
                val perm = StepAccess.activityPermission
                if (perm != null && !StepAccess.hasActivityPermission(context)) activityLauncher.launch(perm) else finish()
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
            Text("${page + 1} of 2", style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.White)
        })

        // The two pages sit side by side (40 dp apart) and slide on a spring.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            val width = maxWidth
            val shift by animateFloatAsState(page.toFloat(), tsuSpring(), label = "setupPage")
            val stride = with(LocalDensity.current) { (width + 40.dp).toPx() }
            Box(Modifier.width(width).fillMaxSize().graphicsLayer { translationX = -shift * stride; alpha = if (shift < 0.98f) 1f else 0f }) {
                PickPage(picks) { type ->
                    picks = when {
                        type in picks -> picks - type
                        picks.size < 3 -> picks + type
                        else -> picks
                    }
                }
            }
            Box(Modifier.width(width).fillMaxSize().graphicsLayer { translationX = (1f - shift) * stride; alpha = if (shift > 0.02f) 1f else 0f }) {
                SourcePage(source, hcProblem) { source = it }
            }
        }

        if (page == 1) {
            Box(
                Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button) { page = 0 },
                contentAlignment = Alignment.Center,
            ) { Text("Back", style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), color = TsuyokuColors.White) }
        }
        PrimaryButton(
            text = when {
                page == 1 -> "Start training"
                picks.size < 3 -> "Pick ${3 - picks.size} more"
                else -> "Next"
            },
            onClick = ::next,
            enabled = picks.size == 3,
        )
    }
}

@Composable
private fun PickPage(picks: List<ExerciseType>, onToggle: (ExerciseType) -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        RiseIn(0) {
            Column {
                Text("Pick your top 3.", style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White)
                Text("The workouts you do most. Hold one later to change it.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
            }
        }
        ExerciseType.entries.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEachIndexed { col, type ->
                    val rank = picks.indexOf(type)
                    RiseIn(row * 2 + col, Modifier.weight(1f)) {
                        OptionCard(
                            title = type.pickerLabel,
                            subtitle = if (type.camera) "Camera counts" else "Log by hand",
                            badge = if (rank >= 0) "${rank + 1}" else null,
                            selected = rank >= 0,
                            selectedColor = TsuyokuColors.Lime,
                            height = 80,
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
            "You'll be asked for permission next. If you say no, you can still finish and fix it on the Steps tab.",
            style = MaterialTheme.typography.bodySmall,
            color = TsuyokuColors.Muted,
        )
    }
}

/** A setup card: glass until selected, then [selectedColor] with ink text. */
@Composable
private fun OptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    selectedColor: Color,
    height: Int,
    onClick: () -> Unit,
    badge: String? = null,
    titleSize: Int = 16,
) {
    val bg by animateColorAsState(if (selected) selectedColor else TsuyokuColors.GlassFaint, tween(300), label = "optBg")
    val fg by animateColorAsState(if (selected) TsuyokuColors.Ink else TsuyokuColors.White, tween(300), label = "optFg")
    val interaction = remember { MutableInteractionSource() }
    val shape = if (height > 85) Corners.CardLarge else Corners.Card
    Box(
        Modifier
            .fillMaxWidth()
            .height(height.dp)
            .pressScale(interaction)
            .clip(shape)
            .background(bg)
            .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
            .clickable(interactionSource = interaction, indication = null, role = Role.Checkbox, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = if (height > 85) 18.dp else 14.dp),
    ) {
        Column(Modifier.align(Alignment.CenterStart)) {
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
private fun RiseIn(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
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
