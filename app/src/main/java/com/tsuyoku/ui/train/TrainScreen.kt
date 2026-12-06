package com.tsuyoku.ui.train

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ActivityKind
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Measure
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.data.plan
import com.tsuyoku.run.RunMath
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.OutlinePill
import com.tsuyoku.ui.components.V3Header
import com.tsuyoku.ui.components.V3IconButton
import com.tsuyoku.ui.components.V3Stats
import com.tsuyoku.ui.components.pressScale
import com.tsuyoku.ui.theme.V3
import com.tsuyoku.ui.theme.V3Glyph
import com.tsuyoku.ui.theme.V3Icon
import com.tsuyoku.ui.theme.V3Icons
import com.tsuyoku.ui.workout.LogSetDialog
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** One thing Train can start: a workout, or a GPS walk or run. */
sealed class TrainPick(val key: String, val name: String, val kind: String) {
    class Exercise(val type: ExerciseType) : TrainPick("ex:${type.name}", type.label, type.trackLabel)
    class Gps(val activity: ActivityKind) : TrainPick("gps:${activity.name}", activity.label, "GPS")

    companion object {
        val all: List<TrainPick> =
            ExerciseType.entries.filter { it != ExerciseType.RUNNING && it != ExerciseType.BRISK_WALK }.map { Exercise(it) } +
                listOf(ActivityKind.RUN, ActivityKind.WALK, ActivityKind.BRISK_WALK).map { Gps(it) }

        fun of(key: String?): TrainPick? = all.firstOrNull { it.key == key }

        /** Older favourites: running and brisk walking are the GPS ones now. */
        fun forType(t: ExerciseType): TrainPick = when (t) {
            ExerciseType.RUNNING -> Gps(ActivityKind.RUN)
            ExerciseType.BRISK_WALK -> Gps(ActivityKind.BRISK_WALK)
            else -> Exercise(t)
        }
    }
}

/** How to set the phone up, per workout (the Train screen's hint). */
fun framingHint(t: ExerciseType): String = when (t) {
    ExerciseType.PUSH_UP, ExerciseType.PLANK, ExerciseType.SIT_UP, ExerciseType.GLUTE_BRIDGE -> "Side view, phone on the floor"
    ExerciseType.PULL_UP, ExerciseType.MUSCLE_UP -> "Bar and arms in view"
    ExerciseType.DEAD_HANG -> "Bar, arms and shoulders in view"
    ExerciseType.SQUAT, ExerciseType.LUNGE, ExerciseType.HIGH_KNEES -> "Whole body in view"
    ExerciseType.WALL_SIT -> "Side view, whole body in view"
    ExerciseType.DIP -> "Side view, bars and arms in view"
    ExerciseType.JUMPING_JACK -> "Face the camera, step back"
    ExerciseType.RUNNING, ExerciseType.BRISK_WALK -> ""
}

/**
 * The Train tab (Train.dc.html): what you'll do, how it's tracked and one big Start, always in
 * the same place. Change picks another activity; Coach points to today's plan.
 */
@Composable
fun TrainScreen(
    onOpenSettings: () -> Unit,
    onOpenRoute: (String) -> Unit,
) {
    val container = LocalContext.current.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val runs by container.runs.log.collectAsStateWithLifecycle()
    val coach by container.coach.saved.collectAsStateWithLifecycle()
    val view = androidx.compose.ui.platform.LocalView.current
    val today = LocalDate.now()

    var pickKey by rememberSaveable { mutableStateOf(TrainPick.forType(settings.favourites.first()).key) }
    val pick = TrainPick.of(pickKey) ?: TrainPick.all.first()
    var sheet by remember { mutableStateOf(false) }
    var coachTip by remember { mutableStateOf(false) }
    var logging by remember { mutableStateOf<ExerciseType?>(null) }

    // Opened from a "Start <workout>" shortcut or link for a hand log: show its log dialog here.
    val pending by container.pendingLog.collectAsStateWithLifecycle()
    LaunchedEffect(pending) {
        pending?.let { t -> pickKey = TrainPick.forType(t).key; if (t != ExerciseType.RUNNING && t != ExerciseType.BRISK_WALK) logging = t; container.pendingLog.value = null }
    }

    // Today's coach move for this workout, if any: its sets, amount and rest show and Start uses them.
    val move = (pick as? TrainPick.Exercise)?.let { p ->
        coach.accepted?.takeIf { com.tsuyoku.ui.Features.coachOn() }?.days?.firstOrNull { it.date == today }?.session?.moves?.firstOrNull { it.exercise == p.type && it.unit == com.tsuyoku.coach.StepUnit.REPS || it.exercise == p.type && it.unit == com.tsuyoku.coach.StepUnit.SECONDS }
    }

    val stats: List<Pair<String, String>> = when (pick) {
        is TrainPick.Exercise -> {
            val t = pick.type
            val u = if (t.measure == Measure.REPS) "" else " ${t.measure.short}"
            if (move != null) listOf("Sets" to "${move.sets}", (if (t.seconds) "Hold" else "Reps") to "${move.amount}$u", "Rest" to "${move.restSec} s")
            else {
                val sets = log.sessions.filter { it.type == t && it.reps > 0 }
                val streak = WorkoutStats.streakDays(sets.map { WorkoutStats.localDate(it.startedAtMs) }.toSet(), today) { d -> container.settings.value.plan.isRest(d) }
                listOf(
                    "Today" to "${WorkoutStats.repsOn(log.sessions, t, today)}$u",
                    (if (t.seconds) "Longest" else "Best set") to "${WorkoutStats.bestSet(log.sessions, t)}$u",
                    "Streak" to "$streak ${if (streak == 1) "day" else "days"}",
                )
            }
        }
        is TrainPick.Gps -> {
            val monday = today.with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
            val mine = runs.runs.filter { it.kind == pick.activity }
            val week = mine.filter { !WorkoutStats.localDate(it.startedAtMs).isBefore(monday) }
            val unit = com.tsuyoku.data.Units.distUnit
            listOf(
                "This week" to "${RunMath.formatKm(week.sumOf { it.distanceM })} $unit",
                "Longest" to "${RunMath.formatKm(mine.maxOfOrNull { it.distanceM } ?: 0.0)} $unit",
                "${pick.activity.label}s" to "${week.size}",
            )
        }
    }

    fun start() {
        Haptics.tap(view)
        when (pick) {
            is TrainPick.Gps -> onOpenRoute(pick.activity.route)
            is TrainPick.Exercise -> {
                val t = pick.type
                if (!t.camera) { logging = t; return }
                if (move != null) onOpenRoute("coach/${t.name}/${move.sets}/${move.amount}")
                else com.tsuyoku.ui.counterRoute(t)?.let(onOpenRoute)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            V3Header(
                pick.name,
                left = {
                    if (pick is TrainPick.Exercise) V3IconButton(V3Icons.Plus, "Log ${pick.name.lowercase()} by hand", onClick = { logging = pick.type })
                },
                right = { V3IconButton(V3Icons.Settings, "Settings", onClick = onOpenSettings) },
            )
            // What the phone will do: the camera frame, or GPS.
            Box(Modifier.weight(1f).fillMaxWidth().background(Brush.radialGradient(listOf(Color(0xFF26282D), Color(0xFF0C0D0F)), radius = 900f))) {
                if (pick is TrainPick.Exercise && pick.type.camera) Corners()
                Column(
                    Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val (glyph, head, hint) = when (pick) {
                        is TrainPick.Gps -> Triple(V3Icons.Train, "GPS tracks your ${pick.activity.noun}", "Distance, pace and your route, with the screen off")
                        is TrainPick.Exercise -> if (pick.type.camera) Triple(
                            V3Icons.Camera,
                            if (pick.type.seconds) "Camera times your hold" else "Camera counts your reps",
                            framingHint(pick.type),
                        ) else Triple(V3Icons.Plus, "You log this one", "Tap Start to save a set")
                    }
                    V3Icon(glyph, V3.Text, size = 40.dp)
                    Text(head, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), color = V3.Text, textAlign = TextAlign.Center)
                    if (hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.bodyMedium, color = V3.Muted, textAlign = TextAlign.Center)
                }
                // NEXT2 3: the after-set AI, once the camera is closed.
                Box(Modifier.align(Alignment.TopCenter).padding(12.dp).verticalScroll(rememberScrollState())) { com.tsuyoku.ui.components.AfterSetCard(onlyFor = (pick as? TrainPick.Exercise)?.type ?: ExerciseType.RUNNING) }
            }
            Column(
                Modifier.fillMaxWidth().background(V3.Section).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                V3Stats(stats, valueSize = 24)
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    RoundAction(V3Icons.Swap, "Change", 56) { sheet = true; coachTip = false }
                    RoundAction(if (pick is TrainPick.Exercise && pick.type.camera) V3Icons.Camera else V3Icons.Play, "Start", 88, lime = true, lift = true) { start() }
                    if (com.tsuyoku.ui.Features.coachOn()) RoundAction(V3Icons.Calendar, "Coach", 56) { coachTip = !coachTip }
                    else RoundAction(V3Icons.Progress, "Goals", 56) { onOpenRoute("goals") }
                }
            }
        }

        // NEXT2 7: asked once, after the first saved set.
        if (container.workouts.log.collectAsStateWithLifecycle().value.sessions.isNotEmpty()) com.tsuyoku.ui.settings.UsageAsk()

        AnimatedVisibility(coachTip, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 210.dp)) {
            Column(Modifier.fillMaxWidth().background(V3.Sheet, RoundedCornerShape(16.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (coach.state == null) "Not sure what to do?" else "Your coach plan", style = MaterialTheme.typography.titleSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold), color = V3.Text)
                OutlinePill(if (coach.state == null) "Set up my coach" else "Open my coach plan", onClick = { coachTip = false; onOpenRoute(if (coach.state == null) "coach/setup" else "coach") }, modifier = Modifier.fillMaxWidth())
            }
        }

        if (sheet) {
            Box(
                Modifier.fillMaxSize().background(Color(0xB3000000))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { sheet = false },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 560.dp).background(V3.Sheet, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
                ) {
                    Text("Choose activity", style = MaterialTheme.typography.titleLarge, color = V3.Text, modifier = Modifier.padding(bottom = 6.dp))
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        TrainPick.all.forEach { p ->
                            val on = p.key == pick.key
                            Box(Modifier.fillMaxWidth().background(V3.Divider).padding(top = 1.dp))
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                    .clickable(role = Role.Button) { pickKey = p.key; sheet = false; Haptics.tick(view) }
                                    .semantics { selected = on },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(p.name, style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp), color = if (on) V3.Lime else V3.Text, modifier = Modifier.weight(1f))
                                Text(p.kind, style = MaterialTheme.typography.bodySmall, color = V3.Muted)
                            }
                        }
                    }
                }
            }
            androidx.activity.compose.BackHandler { sheet = false }
        }
    }

    logging?.let { t -> LogSetDialog(t, onDismiss = { logging = null }) }
}

/** The four lime corner marks of the camera frame. */
@Composable
private fun Corners() {
    Canvas(Modifier.fillMaxSize().padding(28.dp)) {
        val l = 30.dp.toPx(); val w = 3.dp.toPx()
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(V3.Lime, Offset(x, y), Offset(x + dx * l, y), w)
            drawLine(V3.Lime, Offset(x, y), Offset(x, y + dy * l), w)
        }
        corner(0f, 0f, 1f, 1f); corner(size.width, 0f, -1f, 1f)
        corner(0f, size.height, 1f, -1f); corner(size.width, size.height, -1f, -1f)
    }
}

@Composable
private fun RoundAction(glyph: V3Glyph, label: String, sizeDp: Int, lime: Boolean = false, lift: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier.width(88.dp).then(if (lift) Modifier.offset(y = (-10).dp) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(sizeDp.dp).pressScale(interaction).clip(CircleShape)
                .then(if (lime) Modifier.background(V3.Lime) else Modifier.border(1.5.dp, V3.Outline, CircleShape)),
            contentAlignment = Alignment.Center,
        ) { V3Icon(glyph, if (lime) V3.Black else V3.Text, size = if (lime) 32.dp else 24.dp) }
        Text(label, style = MaterialTheme.typography.labelMedium, color = V3.Text)
    }
}
