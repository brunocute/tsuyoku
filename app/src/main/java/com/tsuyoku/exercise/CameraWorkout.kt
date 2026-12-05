package com.tsuyoku.exercise

import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import androidx.compose.foundation.layout.BoxWithConstraints
import com.tsuyoku.ui.components.TsuyoMoods
import com.tsuyoku.ui.components.Tsuyo
import com.tsuyoku.data.Ability
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Measure
import com.tsuyoku.data.PersonalRanges
import com.tsuyoku.data.TimetableProgress
import com.tsuyoku.data.plan
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Changing the target during a set (item 32): "+2 reps" (or "+10 seconds" for holds) raises this
 * set's target, never past the under-18 caps; "I'm done" ends the set and the next sets use the
 * number managed (at least 1).
 */
object SetAdjust {
    fun step(seconds: Boolean): Int = if (seconds) 10 else 2
    fun cap(seconds: Boolean, teen: Boolean): Int = when {
        teen && seconds -> com.tsuyoku.trainer.Coach.TEEN_MAX_SECONDS
        teen -> com.tsuyoku.trainer.Coach.TEEN_MAX_REPS
        seconds -> 600
        else -> 200
    }
    /** The raised target; unchanged when already at (or past) the cap. Never lowers it. */
    fun plus(target: Int, seconds: Boolean, teen: Boolean): Int = maxOf(target, minOf(target + step(seconds), cap(seconds, teen)))
    fun canPlus(target: Int, seconds: Boolean, teen: Boolean): Boolean = plus(target, seconds, teen) > target
    /** The target for the sets after "I'm done". */
    fun afterDone(managed: Int): Int = maxOf(1, managed)
}

/** Sets, reps (or seconds) per set and the break, for one camera workout (item 26). */
data class SetPlan(val sets: Int, val perSet: Int, val restSec: Int) {
    companion object {
        /**
         * Today's timetable target split into sets, else your daily goal split into three. Sets
         * of at least 1; holds use seconds. [restSec] is the break (longer for under-18s, item 23).
         */
        fun forToday(total: Int, restSec: Int = 45, sets: Int = 3): SetPlan {
            val n = sets.coerceIn(1, 10)
            return SetPlan(n, max(1, ceil(total / n.toDouble()).toInt()), restSec)
        }
    }
}

/** Reps for the first set right after a first range check. */
const val AFTER_RANGE_REPS = 5

/** Where the camera workout is: setup, range check, can't-do, counting, break, summary. */
enum class Phase { SETUP, CALIBRATE, CANT, COUNT, REST, DONE }

private val Sheet = Brush.verticalGradient(listOf(Color(0xFF2F27E0), Color(0xFF4A45F5)))
private val ScreenBg = Brush.linearGradient(listOf(Color(0xFF2A1FC9), Color(0xFF2F27E0), Color(0xFF4A45F5)))
private val Glass = Color(0x730A0828)
private val RingInk = Color(0xFF1D159C)
private val SoftText = Color(0xFFD5D6FF)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@androidx.annotation.OptIn(androidx.camera.view.TransformExperimental::class)
@Composable
internal fun CameraWorkoutScreen(viewModel: ExerciseViewModel, onBack: () -> Unit, onVideoTest: (() -> Unit)?, onClassic: () -> Unit, preset: SetPlan? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val container = context.appContainer
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val profile by container.profile.state.collectAsStateWithLifecycle()
    val view = LocalView.current
    val reduce = rememberReduceMotion()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var lensFacing by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_FRONT) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    val controller = rememberExerciseCameraController(lensFacing)
    val type = state.type
    val seconds = type.measure == Measure.SECONDS
    val unit = if (seconds) "SECONDS" else "REPS"
    val today = java.time.LocalDate.now()

    // The plan: today's timetable target, else the daily goal; editable before the first set.
    val planTotal = TimetableProgress.targetFor(type, settings.plan, today) ?: settings.goals[type] ?: type.defaultGoal
    // From the trainer (item 22) when it opened this, else the timetable or goal.
    val coached = preset != null
    var sets by rememberSaveable { mutableIntStateOf(preset?.sets ?: 3) }
    var perSet by rememberSaveable { mutableIntStateOf(preset?.perSet ?: SetPlan.forToday(planTotal).perSet) }
    var restSec by rememberSaveable { mutableIntStateOf(com.tsuyoku.data.AgeRules.restSeconds(profile)) }
    // Item 14: playing block stack in the break (stays on for the next break once picked).
    var stacking by rememberSaveable { mutableStateOf(false) }
    // Time and improvement (summary): when this workout's first set began, and when it ended.
    var workoutStartMs by rememberSaveable { mutableLongStateOf(0L) }
    var workoutEndMs by rememberSaveable { mutableLongStateOf(0L) }
    /** When breaks come: after every set (1), every 2 sets, ... The last set never has one. */
    var breakEvery by rememberSaveable { mutableIntStateOf(1) }
    var editingPlan by remember { mutableStateOf(false) }
    /** When the last set ended: Tsuyo cheers for a moment (item 29). */
    var justFinishedAt by remember { mutableLongStateOf(0L) }
    var cheering by remember { mutableStateOf(false) }
    LaunchedEffect(justFinishedAt) { if (justFinishedAt > 0) { cheering = true; delay(2_200); cheering = false } }
    /** "TARGET 12" in the status line for a moment after +2 (text, not only the ring). */
    var targetNote by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(targetNote) { if (targetNote != null) { delay(1_600); targetNote = null } }

    val needsCheck = viewModel.canCalibrate && PersonalRanges.needsCheck(type, settings)
    val log by container.workouts.log.collectAsStateWithLifecycle()
    val retest = settings.ranges[type]?.let { r -> PersonalRanges.retestDue(r, log.sessions.count { it.type == type && it.startedAtMs / 86_400_000L >= r.epochDay }, today.toEpochDay()) } == true
    var phase by rememberSaveable { mutableStateOf(if (needsCheck) Phase.CALIBRATE else Phase.SETUP) }
    var setIndex by rememberSaveable { mutableIntStateOf(1) }
    var done by rememberSaveable { mutableStateOf(listOf<Int>()) }
    /** Each finished set's own target, so its card reads "12/12" even after +2 or "I'm done". */
    var doneTargets by rememberSaveable { mutableStateOf(listOf<Int>()) }
    /** "+2 reps" / "+10 sec" was used: the coach raises the next target (item 31). */
    var plusUsed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(phase) {
        if (phase == Phase.COUNT && workoutStartMs == 0L) workoutStartMs = System.currentTimeMillis()
        if (phase == Phase.DONE && workoutEndMs == 0L) {
            workoutEndMs = System.currentTimeMillis()
            // Item 31: the coach learns from this workout, on the phone only (goals.json).
            // A set ended at 0 never got going (or was a stray tap), so it isn't learned from.
            val kept = done.indices.filter { done[it] > 0 }
            if (kept.isNotEmpty()) {
                val r = com.tsuyoku.data.GoalResult(type, today.toEpochDay(), workoutEndMs, kept.map { doneTargets.getOrElse(it) { done[it] } }, kept.map { done[it] }, plusUsed)
                val dateText = today.format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))
                container.appScope.launch {
                    container.goals.record(r, com.tsuyoku.trainer.GoalCoach.learnCanDo(container.goals.value.goalFor(type), r, dateText))
                }
            }
        }
    }
    // Part 1c/1d: when the last set is changed after saving (added missed reps, or fixed by hand), its card follows.
    var seenSetId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.lastSet) {
        val ls = state.lastSet ?: return@LaunchedEffect
        if (ls.id == seenSetId && done.isNotEmpty() && done.last() != ls.reps) done = done.dropLast(1) + ls.reps
        seenSetId = ls.id
    }
    var fixingCount by remember { mutableStateOf(false) }
    var editingDepth by remember { mutableStateOf(false) }
    // Part 2: Tsuyo Flight with your reps (nothing saved). [flightNote] says why a game ended.
    var flying by rememberSaveable { mutableStateOf(false) }
    var flightStartMs by remember { mutableLongStateOf(0L) }
    var flightNote by remember { mutableStateOf<String?>(null) }
    val flightSpec = com.tsuyoku.data.RepDepths.specs[type]
    val canFly = !state.auto && !seconds && flightSpec?.start != null
    fun stopFlying(note: String? = null) {
        flying = false; flightNote = note
        viewModel.setPractice(false)
        phase = Phase.SETUP
    }
    var restEndsAt by rememberSaveable { mutableLongStateOf(0L) }
    var debug by rememberSaveable { mutableStateOf(false) }
    var recalibrating by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { if (phase == Phase.CALIBRATE) viewModel.startCalibration() }
    val update = state.update
    val inPosition = update != null && update.startProgress == null

    // Setup ends by itself once the start position is held.
    LaunchedEffect(phase, inPosition) {
        if (phase == Phase.SETUP && inPosition) phase = Phase.COUNT
    }
    // Range check finished: show "Got it", then count from there.
    LaunchedEffect(state.calibration) {
        val c = state.calibration ?: return@LaunchedEffect
        if (c.done && !c.tooSmall) {
            Haptics.success(view)
            delay(1_400)
            viewModel.clearCalibration()
            // A gentle first set right after a first range check: 5 reps (the trainer's plan wins).
            if (!recalibrating && preset == null && !seconds) perSet = AFTER_RANGE_REPS
            recalibrating = false
            phase = Phase.COUNT
        }
    }
    // Reaching the target ends the set by itself and opens the break (or the summary).
    fun finishSet() {
        justFinishedAt = System.currentTimeMillis()
        val reps = state.count
        viewModel.newSet()
        done = done + reps
        doneTargets = doneTargets + perSet
        Haptics.success(view)
        if (setIndex >= sets) phase = Phase.DONE
        else if (setIndex % breakEvery != 0) {
            // No break after this set: straight into the next (start position checked again).
            setIndex += 1
            viewModel.setPaused(false)
            phase = Phase.SETUP
        } else {
            viewModel.setPaused(true)
            restEndsAt = System.currentTimeMillis() + restSec * 1000L
            phase = Phase.REST
        }
    }
    LaunchedEffect(phase, state.count, perSet) {
        if (phase == Phase.COUNT && !flying && !state.paused && state.count >= perSet) finishSet()
    }
    // Item 18, kanji stamp: the 100th push-up of the day (saved sets today plus this set).
    var stamp by remember { mutableStateOf(false) }
    var lastCount by remember { mutableIntStateOf(0) }
    val pushUpsBefore = remember(log.sessions.size) {
        log.sessions.filter { it.type == com.tsuyoku.data.ExerciseType.PUSH_UP && com.tsuyoku.data.WorkoutStats.localDate(it.startedAtMs) == java.time.LocalDate.now() }.sumOf { it.reps }
    }
    LaunchedEffect(state.count) {
        if (type == com.tsuyoku.data.ExerciseType.PUSH_UP && phase == Phase.COUNT && !flying && state.count > lastCount &&
            com.tsuyoku.ui.eggs.Eggs.hundredth(pushUpsBefore, state.count, lastCount)) stamp = true
        lastCount = state.count
    }
    // Break: wall-clock countdown (keeps time with the screen off), 3-2-1 voice and ticks.
    var restLeft by remember { mutableIntStateOf(0) }
    LaunchedEffect(phase, restEndsAt) {
        if (phase != Phase.REST) return@LaunchedEffect
        var lastSaid = -1
        while (true) {
            val left = ((restEndsAt - System.currentTimeMillis() + 999) / 1000).toInt().coerceAtLeast(0)
            restLeft = left
            if (left in 1..3 && left != lastSaid) { lastSaid = left; viewModel.say(left.toString()); Haptics.tick(view) }
            if (left <= 0) {
                Haptics.warning(view)
                setIndex += 1
                viewModel.setPaused(false) // start position checked again before counting
                phase = Phase.SETUP
                break
            }
            delay(200)
        }
    }

    // Struggle cues (item 22, beta), only in a trainer session: compared with this set's first reps.
    val rule = PersonalRanges.rules[type]
    var detector by remember { mutableStateOf(com.tsuyoku.trainer.StruggleDetector(rule?.deeperIsLower)) }
    var cue by rememberSaveable { mutableStateOf<com.tsuyoku.trainer.StruggleCue?>(null) }
    var repExtreme by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(phase, setIndex) {
        if (phase == Phase.COUNT) { detector = com.tsuyoku.trainer.StruggleDetector(rule?.deeperIsLower).also { it.start(System.currentTimeMillis()) }; cue = null; repExtreme = null }
    }
    LaunchedEffect(update?.gauge?.raw) {
        val raw = update?.gauge?.raw ?: return@LaunchedEffect
        val r = rule ?: return@LaunchedEffect
        val e = repExtreme
        repExtreme = if (e == null) raw else if (r.deeperIsLower) minOf(e, raw) else maxOf(e, raw)
    }
    fun onCue(c: com.tsuyoku.trainer.StruggleCue?) {
        if (c == null || !coached) return
        cue = c
        viewModel.say(com.tsuyoku.trainer.RuleWriter.struggle(c).substringBefore(" Rest,"))
    }
    LaunchedEffect(phase, state.paused, coached) {
        while (coached && phase == Phase.COUNT && !state.paused) { delay(1_000); onCue(detector.onTick(System.currentTimeMillis())) }
    }

    // Count pops and ring swell.
    val pop = remember { Animatable(1f) }
    LaunchedEffect(viewModel) {
        viewModel.signals.collect { s ->
            if (s is CounterSignal.Rep && coached && phase == Phase.COUNT) { onCue(detector.onRep(System.currentTimeMillis(), repExtreme)); repExtreme = null }
            if (s is CounterSignal.NotCounted && coached && phase == Phase.COUNT) onCue(detector.onFailed(System.currentTimeMillis()))
            if (s is CounterSignal.Rep && !reduce) launch { pop.snapTo(1.12f); pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 500f)) }
            if (s is CounterSignal.Ready && !state.muted) ReadyChime.play()
        }
    }
    val goodDepth = phase == Phase.COUNT && update?.phaseTone == Tone.TARGET && !state.paused
    val swell by animateFloatAsState(if (goodDepth && !reduce) 1.06f else 1f, spring(dampingRatio = 0.4f, stiffness = 400f), label = "swell")
    val glow by animateFloatAsState(if (goodDepth) 1f else 0f, tween(350), label = "glow")

    val title = when (phase) {
        Phase.COUNT, Phase.SETUP -> if (sets > 1) "${type.label} · Set $setIndex of $sets" else type.label
        else -> type.label
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF141329))) {
        CameraPreview(
            controller = controller,
            lensFacing = lensFacing,
            analyzer = viewModel.analyzer,
            analyzerExecutor = viewModel.analysisExecutor,
            onLensUnavailable = { lensFacing = it },
            onPreviewView = { previewView = it },
            modifier = Modifier.fillMaxSize(),
        )
        // Skeleton, angles and gauges only behind the hidden debug switch (hold the title).
        if (debug) SkeletonOverlay(
            frame = state.frame, highlight = update?.highlight,
            mirrored = lensFacing == CameraSelector.LENS_FACING_FRONT,
            previewTransform = { previewView?.outputTransform }, modifier = Modifier.fillMaxSize(),
        )
        val settingUp = phase == Phase.SETUP || (phase == Phase.CALIBRATE && !inPosition)
        if (settingUp) {
            StartGuide(type = type, progress = update?.startProgress ?: 0f, mirrored = lensFacing == CameraSelector.LENS_FACING_FRONT, modifier = Modifier.statusBarsPadding())
            CornerBrackets(reduce)
        }

        // Top: close, title (hold for debug), flip.
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassCircle("✕", "Close", onBack)
            Text(
                title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Glass)
                    .combinedClickable(onClick = {}, onLongClick = { debug = !debug; Haptics.tick(view) })
                    .padding(horizontal = 22.dp, vertical = 13.dp),
            )
            GlassCircle("⟲", "Flip camera") {
                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) CameraSelector.LENS_FACING_BACK else CameraSelector.LENS_FACING_FRONT
                viewModel.onCameraChanged()
            }
        }
        if (debug) Column(Modifier.statusBarsPadding().padding(top = 76.dp, start = 12.dp)) {
            DebugPanel(state)
            FlowRow(Modifier.padding(top = 8.dp).width(300.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DebugChip(if (state.muted) "Unmute" else "Mute") { viewModel.toggleMute() }
                DebugChip(if (state.model == PoseModel.ACCURATE) "Accurate model" else "Fast model") { viewModel.toggleModel() }
                onVideoTest?.let { DebugChip("Test with a video", it) }
                DebugChip("Old screen (Record)", onClassic)
                if (viewModel.canCalibrate) DebugChip("Recalibrate") { recalibrating = true; viewModel.startCalibration(); phase = Phase.CALIBRATE }
                // Debug builds only: see the counting screen without a body in frame (nothing is saved).
                if (com.tsuyoku.BuildConfig.DEBUG) DebugChip("Debug: skip to counting") { viewModel.clearCalibration(); phase = Phase.COUNT }
            }
        }

        // Range check overlays: "I can't do this one" and the live cue.
        if (phase == Phase.CALIBRATE) {
            Box(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 82.dp), contentAlignment = Alignment.Center) {
                Text(
                    "I can't do this one", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(22.dp)).background(Glass).clickable {
                        viewModel.markCant(); viewModel.skipCalibration(); phase = Phase.CANT
                    }.padding(horizontal = 20.dp, vertical = 13.dp),
                )
            }
        }

        // The blue sheet: 254 dp, taller when its content needs it (large font on a small screen).
        val density = androidx.compose.ui.platform.LocalDensity.current
        var sheetContent by remember { mutableStateOf(0.dp) }
        val sheetH by androidx.compose.animation.core.animateDpAsState(maxOf(254.dp, sheetContent + 26.dp), label = "sheet")
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(sheetH)
                .shadow(24.dp, RoundedCornerShape(topStart = 48.dp, topEnd = 48.dp))
                .clip(RoundedCornerShape(topStart = 48.dp, topEnd = 48.dp)).background(Sheet),
        )
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .onSizeChanged { sheetContent = with(density) { it.height.toDp() } }
                .navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(targetState = phase, transitionSpec = {
                (fadeIn(tween(if (reduce) 0 else 300)) + slideInVertically(tween(if (reduce) 0 else 420)) { it / 6 }) togetherWith fadeOut(tween(if (reduce) 0 else 160))
            }, label = "sheet") { p ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    when (p) {
                        Phase.SETUP -> {
                            SheetText(if (setIndex > 1) "Set $setIndex: back in position" else "Fit in the frame", update?.status ?: state.setupHint)
                            if (retest && setIndex == 1) Text("You've been getting stronger. Retest your range", color = TsuyokuColors.Lime, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 10.dp).clickable { recalibrating = true; viewModel.startCalibration(); phase = Phase.CALIBRATE })
                            else if (setIndex == 1 && viewModel.canCalibrate && state.usesRange) Text("Redo my range check", color = SoftText, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { recalibrating = true; viewModel.startCalibration(); phase = Phase.CALIBRATE }.padding(4.dp))
                            BigButton("$sets × $perSet ${if (seconds) "s" else "reps"} · ${restSec}s break${if (breakEvery > 1) " every $breakEvery" else ""} · Edit") { editingPlan = true }
                            if (canFly) Text(if (flying) "Stop flying" else "Play Tsuyo Flight with your reps", color = TsuyokuColors.Lime, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) {
                                    if (flying) stopFlying() else { flying = true; flightNote = null; flightStartMs = System.currentTimeMillis(); viewModel.setPractice(true) }
                                }.padding(6.dp))
                            flightNote?.let { Text(it, color = SoftText, fontSize = 13.sp, textAlign = TextAlign.Center) }
                            // Change the rep angle right here (same figure and sliders as Settings).
                            if (!state.auto) Text("Depth: ${com.tsuyoku.data.RepDepths.describe(type, state.depth)} · Change", color = SoftText, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { editingDepth = true }.padding(6.dp))
                        }
                        Phase.CALIBRATE -> {
                            val c = state.calibration ?: Calibration()
                            when {
                                c.tooSmall -> {
                                    SheetText("A small range for now", "Too small to count safely. Try ${PersonalRanges.easierVariation(type) ?: "an easier version"} (logged by hand) and retest later.")
                                    BigButton("Use the standard depth") { viewModel.skipCalibration(); phase = Phase.SETUP }
                                }
                                c.timedOut -> {
                                    // Part 1f: the check stops after 2 minutes; nothing was saved.
                                    SheetText("Out of time", "I saw ${c.reps} of 3 slow reps in 2 minutes. Redo it, or skip and count at your chosen depth.")
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        BigButton("Redo", modifier = Modifier.weight(1f)) { viewModel.startCalibration() }
                                        BigButton("Skip", lime = false, modifier = Modifier.weight(1f)) {
                                            if (!recalibrating) scope.launch { container.settings.skipAbilityCheck(type) }
                                            viewModel.skipCalibration(); recalibrating = false; phase = Phase.SETUP
                                        }
                                    }
                                }
                                else -> {
                                    Text(if (c.done) "Got it" else if (!inPosition) "Fit in the frame" else "Show me your range", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        repeat(3) { i ->
                                            val lit = i < c.reps
                                            Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(14.dp)).background(if (lit) TsuyokuColors.Lime else Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                                                if (lit) Text("✓", color = TsuyokuColors.Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    Text(
                                        if (c.done) "Reps count just inside your best point." else if (!inPosition) (update?.status ?: state.setupHint)
                                        else if (c.tooFast) "A bit slower: that one was too quick to measure. About 2 seconds down and up."
                                        else "3 slow, comfortable reps. No need to force it. Stop if it hurts.",
                                        color = SoftText, fontSize = 14.sp, textAlign = TextAlign.Center,
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    BigButton(if (recalibrating) "Cancel, keep my range" else "Skip, use the standard depth", lime = false) {
                                        if (!recalibrating) scope.launch { container.settings.skipAbilityCheck(type) }
                                        viewModel.skipCalibration(); recalibrating = false; phase = Phase.SETUP
                                    }
                                }
                            }
                        }
                        Phase.COUNT -> {
                            Spacer(Modifier.height(132.dp)) // under the ring
                            val cue = when {
                                state.paused -> "PAUSED"
                                targetNote != null -> targetNote!!
                                update?.startProgress != null -> "GET IN POSITION"
                                goodDepth -> if (seconds) "HOLD" else "GOOD DEPTH"
                                else -> (update?.phaseLabel ?: "GO").uppercase()
                            }
                            Text(cue, color = TsuyokuColors.Lime, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            Spacer(Modifier.height(18.dp))
                            if (!state.paused) {
                                // Item 32: end the set now, pause, or raise this set's target.
                                val teen = profile.isMinor()
                                val canPlus = SetAdjust.canPlus(perSet, seconds, teen)
                                val plusLabel = if (seconds) "+10 sec" else "+2 reps"
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    BigButton("I'm done", lime = false, modifier = Modifier.weight(1f).semantics { contentDescription = "I'm done: end this set at ${state.count}" }) {
                                        val managed = state.count
                                        viewModel.say("Set done")
                                        finishSet()
                                        perSet = SetAdjust.afterDone(managed)
                                    }
                                    BigButton("Pause", lime = false, modifier = Modifier.weight(1.4f)) { viewModel.setPaused(true) }
                                    BigButton(if (canPlus) plusLabel else "Max", lime = false, enabled = canPlus,
                                        modifier = Modifier.weight(1f).semantics { contentDescription = if (canPlus) "$plusLabel: raise this set's target" else "Target is at the most for now" }) {
                                        perSet = SetAdjust.plus(perSet, seconds, teen)
                                        plusUsed = true
                                        viewModel.say(if (seconds) "Ten more seconds" else "Two more")
                                        targetNote = "TARGET $perSet"
                                    }
                                }
                            } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                BigButton("Resume", lime = false, modifier = Modifier.weight(1f)) { viewModel.setPaused(false) }
                                BigButton("Finish", modifier = Modifier.weight(1f)) {
                                    val reps = state.count
                                    viewModel.newSet()
                                    if (reps > 0) { done = done + reps; doneTargets = doneTargets + perSet }
                                    phase = Phase.DONE
                                }
                            }
                        }
                        else -> Spacer(Modifier.height(1.dp))
                    }
                }
            }
        }

        // Part 2: Tsuyo Flight, steered by your rep angle within your own range. Stop is always there;
        // teen limits end it sooner; nothing here is saved or counts towards bests.
        if (flying && phase == Phase.COUNT && flightSpec != null) {
            val start = flightSpec.startAt(state.depth) ?: 160.0
            val full = settings.ranges[type]?.takeIf { state.usesRange }?.bestDeg ?: flightSpec.targetAt(state.depth) ?: 100.0
            val angle = update?.gauge?.value
            val h = angle?.let { com.tsuyoku.ui.games.TsuyoFlight.repHeight(it, start, full) } ?: 0f
            val teen = profile.isMinor()
            LaunchedEffect(flying) {
                while (flying) {
                    delay(1_000)
                    if (System.currentTimeMillis() - flightStartMs >= com.tsuyoku.ui.games.FlightLimits.maxSeconds(teen) * 1000L) stopFlying("That's plenty of flying for now. Nothing was saved as a set.")
                }
            }
            LaunchedEffect(state.count) {
                if (state.count >= com.tsuyoku.ui.games.FlightLimits.maxReps(teen)) stopFlying("${state.count} reps of flying: time for a rest. Nothing was saved as a set.")
            }
            com.tsuyoku.ui.games.TsuyoFlightGame(
                com.tsuyoku.ui.games.TsuyoFlight.Mode.REP, repHeight = h, onStop = { stopFlying() },
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.62f).statusBarsPadding().padding(top = 72.dp, start = 12.dp, end = 12.dp)
                    .clip(RoundedCornerShape(28.dp)).background(TsuyokuColors.Ink.copy(alpha = 0.78f)),
            )
        }
        if (flying && phase == Phase.SETUP) Text(
            "Get into your start position to fly", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 80.dp).clip(RoundedCornerShape(20.dp)).background(Glass).padding(horizontal = 16.dp, vertical = 10.dp),
        )

        if (stamp) com.tsuyoku.ui.eggs.KanjiStamp(onDone = { stamp = false })

        // Part 1b and 1e: framing warning and the live angle, small, under the top bar while counting.
        if (phase == Phase.COUNT && !flying && cue == null && !state.paused) Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(top = 80.dp, start = 18.dp, end = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            androidx.compose.animation.AnimatedVisibility(state.framingNote != null, enter = fadeIn(tween(if (reduce) 0 else 250)), exit = fadeOut(tween(if (reduce) 0 else 250))) {
                var note by remember { mutableStateOf("") }
                state.framingNote?.let { note = it }
                Text(note, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(com.tsuyoku.ui.components.RefreshFailed.copy(alpha = 0.9f)).padding(horizontal = 14.dp, vertical = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (settings.liveAngle && update?.startProgress == null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                LiveAngleChip(type, update?.gauge?.value, state.depth)
            }
        }

        // One short struggle cue, then the choice: rest now, easier, or end.
        val c = cue
        if (c != null && phase == Phase.COUNT) Column(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 80.dp, start = 18.dp, end = 18.dp)
                .clip(RoundedCornerShape(26.dp)).background(Glass).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("BETA · " + com.tsuyoku.trainer.RuleWriter.struggle(c), color = Color.White, fontSize = 15.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Rest now", lime = false, modifier = Modifier.weight(1f)) {
                    cue = null; if (state.count > 0) finishSet() else viewModel.setPaused(true)
                }
                BigButton("Easier", lime = false, modifier = Modifier.weight(1f)) {
                    cue = null; perSet = (perSet * 0.7).toInt().coerceAtLeast(state.count + 1) // this set and the rest
                }
                BigButton("End", modifier = Modifier.weight(1f)) {
                    cue = null; val reps = state.count; viewModel.newSet(); if (reps > 0) { done = done + reps; doneTargets = doneTargets + perSet }; phase = Phase.DONE
                }
            }
        }

        // Tsuyo (item 29): one fixed spot, left of the rep ring, standing on the sheet's top edge.
        // It never covers anything: it shrinks to fit narrow screens, or hides if there's no room.
        val hour = remember { java.time.LocalTime.now().hour }
        val moment = when {
            phase == Phase.REST -> TsuyoMoods.Moment.BREAK
            phase == Phase.DONE -> TsuyoMoods.Moment.SUMMARY
            cheering -> TsuyoMoods.Moment.JUST_FINISHED
            phase == Phase.COUNT && !state.paused && update?.startProgress == null -> TsuyoMoods.Moment.COUNTING
            else -> TsuyoMoods.Moment.BEFORE
        }
        val mood = TsuyoMoods.forMoment(moment, hour)
        if (settings.tsuyo && phase == Phase.COUNT) BoxWithConstraints(Modifier.fillMaxSize()) {
            val ringLeft = (maxWidth - 224.dp) / 2
            val w = minOf(64.dp, ringLeft - 8.dp)
            if (w >= 40.dp) Tsuyo(
                mood,
                width = w,
                idle = true,
                // The sheet is 254 dp tall from the screen's bottom edge: feet 1 dp into its top.
                modifier = Modifier.align(Alignment.BottomStart).padding(start = ringLeft - w - 4.dp, bottom = 254.dp - 1.dp),
            )
        }

        // The ring, half over the sheet, while counting.
        if (phase == Phase.COUNT) {
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 254.dp - 112.dp).size(224.dp)
                .graphicsLayer { scaleX = swell * pop.value; scaleY = swell * pop.value }
                .shadow((18 + 28 * glow).dp, CircleShape, ambientColor = TsuyokuColors.Lime.copy(alpha = 0.55f * glow), spotColor = TsuyokuColors.Lime.copy(alpha = 0.55f * glow))
                .clip(CircleShape).background(RingInk)
                .semantics { contentDescription = "${state.count} of $perSet ${unit.lowercase()}" },
                contentAlignment = Alignment.Center,
            ) {
                SegmentRing(state.count, perSet, Modifier.fillMaxSize())
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${state.count}/$perSet", color = Color.White, fontSize = if (perSet >= 100) 54.sp else 68.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    Text(unit, color = Color(0xFFC9CAFF), fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                }
            }
        }

        // Full-screen states: can't do, break, summary.
        if (phase == Phase.CANT) FullScreen {
            Column(Modifier.align(Alignment.Center).padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("No problem", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                Text("We'll start easier and leave ${type.label.lowercase()} out of your plans for now. You can retest any time in Settings > My abilities.", color = SoftText, fontSize = 16.sp, textAlign = TextAlign.Center, lineHeight = 24.sp)
                PersonalRanges.easierVariation(type)?.let { v ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.12f)).border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(24.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("TRY THIS FIRST", color = SoftText, fontSize = 13.sp, letterSpacing = 2.sp)
                        Text(v, color = TsuyokuColors.Lime, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text("The camera can't judge this one yet: log it by hand.", color = SoftText, fontSize = 13.sp, textAlign = TextAlign.Center)
                    }
                }
            }
            BigButton("Done", modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp)) { onBack() }
        }
        if (phase == Phase.REST) FullScreen {
            val full = max(1, restSec)
            val left by animateFloatAsState(restLeft.toFloat() / full, tween(if (reduce) 0 else 900), label = "rest")
            if (stacking) {
                // Item 14: block stack for the break; the timer shrinks to the top and the game ends with the break.
                Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = 24.dp, bottom = 120.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.fillMaxSize()) {
                                val sw = 6.dp.toPx()
                                drawCircle(Color.White.copy(alpha = 0.16f), size.minDimension / 2 - sw / 2, style = Stroke(sw))
                                drawArc(TsuyokuColors.Lime, -90f, 360f * left.coerceIn(0f, 1f), false, Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Round))
                            }
                            Text("$restLeft", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Break", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("Next: set ${setIndex + 1} of $sets", color = SoftText, fontSize = 14.sp)
                        }
                        Text("Timer", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).clickable(role = Role.Button) { stacking = false }.padding(horizontal = 16.dp, vertical = 10.dp))
                    }
                    com.tsuyoku.ui.games.BlockStackGame(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 24.dp))
                }
            } else
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(26.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (settings.tsuyo) Tsuyo(mood, width = 52.dp, idle = true)
                    Text("Break", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val sw = 13.dp.toPx()
                        drawCircle(RingInk, size.minDimension / 2 - sw / 2)
                        drawCircle(Color.White.copy(alpha = 0.16f), size.minDimension / 2 - sw / 2, style = Stroke(sw))
                        drawArc(TsuyokuColors.Lime, -90f, 360f * left.coerceIn(0f, 1f), false, Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Round))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$restLeft", color = Color.White, fontSize = 92.sp, lineHeight = 96.sp, fontWeight = FontWeight.Bold)
                        Text("SECONDS", color = Color(0xFFC9CAFF), fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    }
                }
                Text("Next: set ${setIndex + 1} of $sets · $perSet ${if (seconds) "seconds" else if (perSet == 1) "rep" else "reps"}", color = SoftText, fontSize = 17.sp)
                SetCards(sets, perSet, done, doneTargets, nextIndex = setIndex + 1)
                FixCountLink(state.lastSet, seconds) { fixingCount = true }
                Text("Stack blocks while you rest", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).clickable(role = Role.Button) { stacking = true }.padding(horizontal = 20.dp, vertical = 12.dp))
            }
            Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("+15 seconds", lime = false, modifier = Modifier.weight(1f)) { restEndsAt += 15_000; restSec += 0 }
                BigButton("Skip break", modifier = Modifier.weight(1f)) { restEndsAt = System.currentTimeMillis() }
            }
        }
        if (phase == Phase.DONE) FullScreen {
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 72.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (settings.tsuyo) Tsuyo(mood, width = 52.dp, idle = true)
                    Text(if (done.size == 1) "1 set done" else "${done.size} sets done", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Text("${done.sum()}", color = TsuyokuColors.Lime, fontSize = 120.sp, lineHeight = 120.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${type.unitPlural}" + if (state.usesRange && !seconds) " at your depth" else "",
                    color = SoftText, fontSize = 16.sp,
                )
                if (done.isNotEmpty()) SetCards(done.size, perSet, done, doneTargets, nextIndex = -1)
                FixCountLink(state.lastSet, seconds) { fixingCount = true }
                if (workoutStartMs > 0 && done.sum() > 0) {
                    val log by container.workouts.log.collectAsStateWithLifecycle()
                    val took = (workoutEndMs.takeIf { it > 0 } ?: System.currentTimeMillis()) - workoutStartMs
                    // Part 1e: only workouts at this same depth are compared, so an easier depth never looks like progress.
                    val depthKey = remember(settings, type) { com.tsuyoku.data.RepDepths.keyFor(type, settings) }
                    val past = remember(workoutStartMs, log, depthKey) { com.tsuyoku.data.WorkoutHistory.before(log.sessions, type, workoutStartMs, depthKey) }
                    // Part 1d: reps added after a set can't make a new best.
                    val verified = remember(log, workoutStartMs) { log.sessions.filter { it.type == type && it.startedAtMs >= workoutStartMs }.sumOf { it.verifiedReps } }
                    // Slider: which earlier workout to compare with (rightmost = last time).
                    var pick by remember(past.size) { mutableIntStateOf(past.lastIndex) }
                    val against = past.getOrNull(pick)
                    val whenText = if (pick == past.lastIndex) "last time" else against?.let {
                        java.time.Instant.ofEpochMilli(it.startMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                            .format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))
                    } ?: "last time"
                    val lines = com.tsuyoku.data.WorkoutHistory.compare(done.sum(), took, past, seconds, against, whenText, verified = verified)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.1f)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Time ${com.tsuyoku.ui.components.formatDuration(took)}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        lines.forEachIndexed { i, l -> Text(l, color = if (i == 0 && l.startsWith("+") || l.startsWith("Your best")) TsuyokuColors.Lime else SoftText, fontSize = 15.sp) }
                        if (past.size >= 2) {
                            Text("Compare with: ${if (pick == past.lastIndex) "last time" else whenText}", color = SoftText, fontSize = 13.sp)
                            androidx.compose.material3.Slider(
                                value = pick.toFloat(), onValueChange = { pick = it.roundToInt().coerceIn(0, past.lastIndex) },
                                valueRange = 0f..past.lastIndex.toFloat(), steps = (past.size - 2).coerceAtLeast(0),
                                colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = TsuyokuColors.Lime, activeTrackColor = TsuyokuColors.Lime, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
                            )
                        }
                    }
                }
            }
            BigButton("Done", modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp)) { onBack() }
        }
    }

    // Part 1c: possible missed reps, offered at the break or the summary (never over counting).
    val review = state.review
    if (review != null && !review.working && review.candidates.isNotEmpty() && (phase == Phase.REST || phase == Phase.DONE)) {
        MissedRepsDialog(review, type, onDecide = { i, a -> viewModel.decideMissed(i, a); Haptics.tick(view) }, onSkip = { viewModel.skipReview() })
    }
    val last = state.lastSet
    if (fixingCount && last != null) FixCountDialog(last, onEdit = { viewModel.editLastSet(it); Haptics.tick(view) }, onDismiss = { fixingCount = false })

    if (editingDepth) TsuDialog(title = "${type.label}: rep depth", onDismiss = { editingDepth = false }) {
        DepthEditor(type, state.depth) { d -> viewModel.changeDepth(d); Haptics.tick(view) }
    }

    if (editingPlan) TsuDialog(title = "Sets and breaks", onDismiss = { editingPlan = false }, confirmText = "Done") {
        // The same drag wheels as age, height and weight in setup.
        val minRest = com.tsuyoku.data.AgeRules.minRestSeconds(profile)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PlanWheel("Sets", (1..10).toList(), sets, { "$it" }, "sets") { sets = it }
            if (seconds) PlanWheel("Seconds each set", (5..600 step 5).toList(), perSet - perSet % 5, { "$it" }, "s") { perSet = it }
            else PlanWheel("Reps each set", (1..200).toList(), perSet, { "$it" }, "reps") { perSet = it }
            val rests = (0..300 step 15).filter { it >= minRest }
            PlanWheel("Break", rests, rests.minBy { abs(it - restSec) }, { "$it" }, "s") { restSec = it }
            PlanWheel("Break after every", (1..10).toList(), breakEvery, { "$it" }, if (breakEvery == 1) "set" else "sets") { breakEvery = it }
        }
    }
}

/** "Last set 12 · Fix count" under the set cards (reps only; timed sets are timed, not counted). */
@Composable
private fun FixCountLink(last: com.tsuyoku.data.WorkoutSession?, seconds: Boolean, onClick: () -> Unit) {
    if (last == null || seconds || last.byHand) return
    Text(
        "Last set ${last.reps}${if (last.adjusted) " (changed)" else ""} · Fix count", color = SoftText, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/**
 * One evenly sized segment per rep of the set (10 reps: 10 segments, 5 lit after 5 reps), with
 * equal gaps, rounded like the design when there are 16 or fewer. Long timed sets (over 40) use 40 segments lit in proportion. When the target
 * changes (+2, +10 s, I'm done) the segments slide apart and the new ones grow in smoothly.
 */
@Composable
private fun SegmentRing(done: Int, target: Int, modifier: Modifier) {
    val n = target.coerceIn(1, 40)
    val lit = if (target <= 40) done.coerceIn(0, n) else (done.toFloat() / target * n).toInt().coerceIn(0, n)
    val reduce = rememberReduceMotion()
    val nAnim by animateFloatAsState(n.toFloat(), if (reduce) snap() else tween(450, easing = FastOutSlowInEasing), label = "segments")
    Canvas(modifier) {
        val sw = 13.dp.toPx()
        val r = size.minDimension / 2 - sw
        val count = nAnim.coerceAtLeast(1f)
        val step = 360f / count
        // Soft pills with round ends, as in Camera.dc.html: the drawn gap leaves room for both caps
        // plus a visible 4.5 degree break (12 reps: about the design's 13 degrees). When the pills
        // would get too short (about 30+ segments), flat ends and a 3 degree break instead.
        // One full circle when there is only one segment.
        val capDeg = (sw / 2) / r * 180f / PI.toFloat()
        val roundGap = 2 * capDeg + 4.5f
        val round = step - roundGap >= capDeg * 0.5f
        val gap = if (count <= 1f) 0f else if (round) roundGap else 3f.coerceAtMost(step * 0.5f)
        val whole = kotlin.math.floor(count).toInt()
        val part = count - whole
        for (i in 0 until whole + if (part > 0.01f) 1 else 0) {
            val sweep = (step - gap) * (if (i < whole) 1f else part)
            if (sweep <= 0f) continue
            drawArc(
                if (i < lit) TsuyokuColors.Lime else Color.White.copy(alpha = 0.18f), -90f + i * step + gap / 2, sweep, false,
                Offset(center.x - r, center.y - r), Size(r * 2, r * 2), style = Stroke(sw, cap = if (round && count > 1f) StrokeCap.Round else StrokeCap.Butt),
            )
        }
    }
}

@Composable
private fun SetCards(count: Int, perSet: Int, done: List<Int>, targets: List<Int>, nextIndex: Int) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (n in 1..count.coerceAtMost(6)) {
            val real = done.getOrNull(n - 1)
            val next = n == nextIndex
            Column(
                Modifier.weight(1f).height(84.dp).clip(RoundedCornerShape(22.dp))
                    .background(if (real != null) TsuyokuColors.Lime else Color.White.copy(alpha = 0.1f))
                    .border(2.dp, if (next) TsuyokuColors.Lime else Color.Transparent, RoundedCornerShape(22.dp)),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                val fg = if (real != null) TsuyokuColors.Ink else Color.White
                // Only the reps, done of target ("5/10"), one line, the same size in every card.
                val shown = count.coerceAtMost(6)
                Text("${real ?: 0}/${if (real != null) targets.getOrNull(n - 1) ?: perSet else perSet}", color = fg, fontSize = (if (shown <= 3) 24 else if (shown <= 4) 19 else 15).sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun CornerBrackets(reduce: Boolean) {
    val breathe = if (reduce) 1f else rememberInfiniteTransition(label = "brackets").animateFloat(0.4f, 1f, infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "b").value
    Canvas(Modifier.fillMaxSize().padding(horizontal = 50.dp).padding(top = 190.dp, bottom = 300.dp).graphicsLayer { alpha = breathe }) {
        val s = 5.dp.toPx(); val l = 40.dp.toPx(); val r = 24.dp.toPx()
        val w = size.width; val h = size.height
        val st = Stroke(s, cap = StrokeCap.Round)
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(x, y + dy * l); lineTo(x, y + dy * r); quadraticTo(x, y, x + dx * r, y); lineTo(x + dx * l, y)
            }
            drawPath(p, TsuyokuColors.Lime, style = st)
        }
        corner(0f, 0f, 1f, 1f); corner(w, 0f, -1f, 1f); corner(w, h, -1f, -1f); corner(0f, h, 1f, -1f)
    }
}

@Composable
private fun GlassCircle(glyph: String, label: String, onClick: () -> Unit) {
    val view = LocalView.current
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Glass).clickable { Haptics.tap(view); onClick() }.semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Text(glyph, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun SheetText(title: String, note: String) {
    Column(Modifier.fillMaxWidth().heightIn(min = 122.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        Text(title, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(note, color = SoftText, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    Spacer(Modifier.height(18.dp))
}

@Composable
private fun BigButton(text: String, lime: Boolean = true, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    com.tsuyoku.ui.components.PressHaptic(interaction)
    Box(
        modifier.height(58.dp).graphicsLayer { alpha = if (enabled) 1f else 0.45f }.clip(RoundedCornerShape(29.dp))
            .background(if (lime) TsuyokuColors.Lime else Color.White.copy(alpha = 0.16f))
            .then(if (lime) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(29.dp)))
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (lime) TsuyokuColors.Ink else Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
private fun DebugChip(text: String, onClick: () -> Unit) {
    Text(text, color = Color.White, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp))
}

@Composable
private fun FullScreen(content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(ScreenBg).clickable(enabled = true, onClick = {}, indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }), content = content)
}

/** One labelled drag wheel in the sets dialog. */
@Composable
private fun PlanWheel(title: String, values: List<Int>, selected: Int, label: (Int) -> String, unit: String, onSelect: (Int) -> Unit) {
    Column {
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        com.tsuyoku.ui.components.WheelPicker(values = values, selected = selected.coerceIn(values.first(), values.last()), onSelect = onSelect, label = label, unit = unit, itemWidth = 64.dp, height = 68.dp, description = title)
    }
}
