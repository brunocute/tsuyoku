package com.tsuyoku.exercise

import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Measure
import com.tsuyoku.data.PersonalRanges
import com.tsuyoku.data.TimetableProgress
import com.tsuyoku.data.plan
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.Tsuyo
import com.tsuyoku.ui.components.TsuyoMoods
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.V3
import com.tsuyoku.ui.theme.V3Glyph
import com.tsuyoku.ui.theme.V3Icon
import com.tsuyoku.ui.theme.V3Icons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Changing the target during a set (item 32): "+2 reps" (or "+10 seconds" for holds) raises this
 * set's target, never past the under-18 caps; "Done" ends the set and the next sets use the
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
    /** The target for the sets after "Done". */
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

/**
 * The rep ring's segments (Camera.dc.html): one per rep with a 5-unit gap in a 360-unit circle,
 * so 12 reps are 12 arcs of 25 units. Long sets (over [MAX]) and timed holds are one smooth arc.
 */
object RingSegments {
    const val MAX = 40
    const val GAP = 5f
    /** How many separate segments to draw for [target]; 1 means one continuous ring. */
    fun count(target: Int, seconds: Boolean): Int = if (seconds || target > MAX) 1 else target.coerceAtLeast(1)
    /** Degrees each segment sweeps (gap left out), for [n] segments. */
    fun sweep(n: Int): Float = if (n <= 1) 360f else 360f / n - GAP
}

/** Sizes from the mockups: the bottom box, the ring, and the side column in landscape. */
private val BoxH = 120.dp
private val RingPortrait = 166.dp
private val RingLandscape = 150.dp
private val SideW = 150.dp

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
    val today = java.time.LocalDate.now()

    // The plan: today's timetable target, else the daily goal; editable at any time.
    val planTotal = TimetableProgress.targetFor(type, settings.plan, today) ?: settings.goals[type] ?: type.defaultGoal
    // From the coach (item 22) when it opened this, else the timetable or goal.
    val coached = preset != null
    var sets by rememberSaveable { mutableIntStateOf(preset?.sets ?: 3) }
    var perSet by rememberSaveable { mutableIntStateOf(preset?.perSet ?: container.setAi.nextTarget(type) ?: SetPlan.forToday(planTotal).perSet) }
    var restSec by rememberSaveable { mutableIntStateOf(preset?.restSec?.let { maxOf(it, com.tsuyoku.data.AgeRules.minRestSeconds(profile)) } ?: com.tsuyoku.data.AgeRules.restSeconds(profile)) }
    /** NEXT2 5: the break is the auto formula unless the plan wheel or a coach preset set it. */
    var restAuto by rememberSaveable { mutableStateOf(preset == null || preset.restSec <= 0) }
    var restEdited by rememberSaveable { mutableStateOf(false) }
    var restStartedAt by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(perSet, restSec) { viewModel.currentTarget = perSet; viewModel.currentRestSec = restSec }
    // Time and improvement (summary): when this workout's first set began, and when it ended.
    var workoutStartMs by rememberSaveable { mutableLongStateOf(0L) }
    var workoutEndMs by rememberSaveable { mutableLongStateOf(0L) }
    /** When breaks come: after every set (1), every 2 sets, ... The last set never has one. */
    var breakEvery by rememberSaveable { mutableIntStateOf(1) }
    var editingPlan by remember { mutableStateOf(false) }
    /** When the last set ended: Tsuyo cheers for a moment on the break screen (item 29). */
    var justFinishedAt by remember { mutableLongStateOf(0L) }
    var cheering by remember { mutableStateOf(false) }
    LaunchedEffect(justFinishedAt) { if (justFinishedAt > 0) { cheering = true; delay(2_200); cheering = false } }
    /** "Target 14" under the ring for a moment after +2 (text, not only the ring). */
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
        val repMs = viewModel.currentRepMs()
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
            if (restAuto) restSec = AutoRest.seconds(type, reps, perSet, repMs, adjust = settings.restAdjust[type] ?: 0, minRest = com.tsuyoku.data.AgeRules.minRestSeconds(profile))
            restEdited = false
            restStartedAt = System.currentTimeMillis()
            restEndsAt = restStartedAt + restSec * 1000L
            phase = Phase.REST
        }
        // NEXT2 7: written to the local log only when the user said yes (nothing is sent).
        val share = com.tsuyoku.data.UsageConsent.active(settings.usageShare, profile.isMinor())
        if (share && reps > 0) container.appScope.launch {
            container.usage.record(com.tsuyoku.data.UsageRecord(type.name.lowercase(), reps, perSet, restSec, restEdited, plusUsed, com.tsuyoku.data.UsageRecord.deviceClass(container.ai.deviceRamGb())), true)
        }
    }
    LaunchedEffect(phase, state.count, perSet) {
        if (phase == Phase.COUNT && !state.paused && state.count >= perSet) finishSet()
    }
    // Item 18, kanji stamp: the 100th push-up of the day (saved sets today plus this set).
    var stamp by remember { mutableStateOf(false) }
    var lastCount by remember { mutableIntStateOf(0) }
    val pushUpsBefore = remember(log.sessions.size) {
        log.sessions.filter { it.type == com.tsuyoku.data.ExerciseType.PUSH_UP && com.tsuyoku.data.WorkoutStats.localDate(it.startedAtMs) == java.time.LocalDate.now() }.sumOf { it.reps }
    }
    LaunchedEffect(state.count) {
        if (type == com.tsuyoku.data.ExerciseType.PUSH_UP && phase == Phase.COUNT && state.count > lastCount &&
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

    /** NEXT2 5: ±15 on the break, remembered for this exercise as the user's own change. */
    fun changeRest(delta: Int) {
        val min = maxOf(AutoRest.MIN, com.tsuyoku.data.AgeRules.minRestSeconds(profile))
        val next = (restSec + delta).coerceIn(min, AutoRest.MAX_PULL)
        if (next == restSec) return
        restEndsAt += (next - restSec) * 1000L
        restSec = next
        restEdited = true
        if (restAuto) container.appScope.launch { container.settings.setRestAdjust(type, (settings.restAdjust[type] ?: 0) + delta) }
        Haptics.tick(view)
    }

    // NEXT2 8: offline voice commands, only on the break screen and only when turned on.
    var voiceOn by remember { mutableStateOf(false) }
    var voiceListening by remember { mutableStateOf(false) }
    var voiceNote by remember { mutableStateOf<String?>(null) }
    var voiceUndo by remember { mutableStateOf<(() -> Unit)?>(null) }
    var voiceMissed by remember { mutableStateOf(false) }
    val voiceAvailable = remember { VoiceListener.available(context) }
    val micOk = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
    fun onHeard(text: String) {
        val lim = VoiceCommands.Limits(maxOf(AutoRest.MIN, com.tsuyoku.data.AgeRules.minRestSeconds(profile)), AutoRest.MAX_PULL, 1, SetAdjust.cap(seconds, profile.isMinor()))
        val c = VoiceCommands.parse(text, VoiceCommands.Context(hold = seconds))
        if (c == null) {
            if (!voiceMissed) { voiceMissed = true; voiceNote = VoiceCommands.NOT_UNDERSTOOD; viewModel.say(VoiceCommands.NOT_UNDERSTOOD) }
            return
        }
        if (c == VoiceCommand.Undo) { voiceUndo?.invoke(); voiceUndo = null; voiceNote = "Undone"; viewModel.say("Undone"); return }
        val left = ((restEndsAt - System.currentTimeMillis()) / 1000).toInt().coerceAtLeast(0)
        val r = VoiceCommands.apply(c, rest = restSec, target = perSet, lim = lim, hold = seconds)
        voiceNote = r.said
        viewModel.say(r.said)
        if (!r.changed) return
        when (c) {
            is VoiceCommand.Rest -> { val old = restSec; changeRest(r.rest - restSec); voiceUndo = { changeRest(old - restSec) } }
            is VoiceCommand.Target -> { val old = perSet; perSet = r.target; voiceUndo = { perSet = old } }
            VoiceCommand.SkipRest, VoiceCommand.Start -> { val ends = restEndsAt; restEndsAt = System.currentTimeMillis(); voiceUndo = null; if (left < 0) restEndsAt = ends }
            VoiceCommand.Undo -> Unit
        }
    }
    val listener = remember { VoiceListener(context, onHeard = { t -> onHeard(t) }, onState = { voiceListening = it }) }
    LaunchedEffect(phase, settings.voiceCommands, micOk) {
        voiceOn = phase == Phase.REST && settings.voiceCommands && micOk && voiceAvailable
        voiceMissed = false
        if (phase != Phase.REST) { voiceNote = null; voiceUndo = null }
    }
    LaunchedEffect(voiceOn) { if (voiceOn) listener.start() else listener.stop() }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { listener.stop() } }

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

    // Count pops on each rep.
    val pop = remember { Animatable(1f) }
    // After a break the rep ring grows in at its spot (no jump from the middle of the screen).
    val ringIn = remember { Animatable(1f) }
    LaunchedEffect(phase) {
        if (phase == Phase.SETUP && setIndex > 1 && !reduce) { ringIn.snapTo(0f); ringIn.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 260f)) }
    }
    LaunchedEffect(viewModel) {
        viewModel.signals.collect { s ->
            if (s is CounterSignal.Rep && coached && phase == Phase.COUNT) { onCue(detector.onRep(System.currentTimeMillis(), repExtreme)); repExtreme = null }
            if (s is CounterSignal.NotCounted && coached && phase == Phase.COUNT) onCue(detector.onFailed(System.currentTimeMillis()))
            if (s is CounterSignal.Rep && !reduce) launch { pop.snapTo(1.08f); pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 500f)) }
            if (s is CounterSignal.Ready && !state.muted) ReadyChime.play()
        }
    }
    val teen = profile.isMinor()
    val mirrored = lensFacing == CameraSelector.LENS_FACING_FRONT
    val holdProgress = if (phase == Phase.SETUP || (phase == Phase.CALIBRATE && !inPosition)) (update?.startProgress ?: 0f) else 1f
    val canPlus = SetAdjust.canPlus(perSet, seconds, teen)
    val plusLabel = if (seconds) "+10 s" else "+2 reps"
    fun plus() {
        if (!canPlus) return
        perSet = SetAdjust.plus(perSet, seconds, teen)
        plusUsed = true
        viewModel.say(if (seconds) "Ten more seconds" else "Two more")
        targetNote = "Target $perSet"
        Haptics.tick(view)
    }
    /** Done: ends this set now (the next sets aim for what you managed); while paused it ends the workout. */
    fun done() {
        if (phase == Phase.COUNT && state.paused) {
            val reps = state.count
            viewModel.newSet()
            if (reps > 0) { done = done + reps; doneTargets = doneTargets + perSet }
            phase = Phase.DONE
        } else if (phase == Phase.COUNT) {
            val managed = state.count
            viewModel.say("Set done")
            finishSet()
            perSet = SetAdjust.afterDone(managed)
        } else if (done.isNotEmpty()) phase = Phase.DONE else onBack()
    }
    fun flip() {
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) CameraSelector.LENS_FACING_BACK else CameraSelector.LENS_FACING_FRONT
        viewModel.onCameraChanged()
        Haptics.tap(view)
    }

    // What the ring and the note over the camera say in each phase.
    val calib = state.calibration
    val ringCount = if (phase == Phase.CALIBRATE) (calib?.reps ?: 0) else state.count
    val ringTarget = if (phase == Phase.CALIBRATE) 3 else perSet
    val ringTop = when (phase) {
        Phase.CALIBRATE -> "Range check"
        else -> if (sets > 1) "Set $setIndex of $sets" else type.label
    }
    val ringBottom = when {
        phase == Phase.CALIBRATE -> "slow reps"
        targetNote != null -> targetNote!!
        state.paused -> "Paused"
        phase == Phase.SETUP && holdProgress > 0f -> "Hold still"
        phase == Phase.SETUP -> "Get in frame"
        else -> "$restSec s rest"
    }
    val status: String? = when {
        phase == Phase.SETUP -> (if (setIndex > 1) "Set $setIndex: back in position. " else "Fit in the frame. ") + (update?.status ?: state.setupHint)
        phase == Phase.COUNT && update?.startProgress != null && !state.paused -> "Get back in position: " + (update.status ?: state.setupHint)
        else -> null
    }
    val holdPausedText = state.holdCue?.takeIf { update?.phaseLabel == "PAUSED" }
    val warning = if (phase == Phase.COUNT && !state.paused && cue == null) holdPausedText ?: state.framingNote else null

    Box(Modifier.fillMaxSize().background(V3.Black)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val landscape = maxWidth > maxHeight
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val ringSize = if (landscape) RingLandscape else RingPortrait

            // 1. The camera, with the frame guide on it. In portrait it runs 24 dp under the box's rounded top.
            val previewMod = if (landscape) Modifier.fillMaxHeight().width(maxWidth - SideW) else Modifier.fillMaxWidth().height(maxHeight - BoxH - navBottom + 24.dp)
            Box(previewMod.background(Brush.radialGradient(listOf(V3.CameraTop, V3.CameraBottom)))) {
                CameraPreview(
                    controller = controller, lensFacing = lensFacing, analyzer = viewModel.analyzer, analyzerExecutor = viewModel.analysisExecutor,
                    onLensUnavailable = { lensFacing = it }, onPreviewView = { previewView = it }, modifier = Modifier.fillMaxSize(),
                )
                // Pose lines only behind the hidden debug switch (hold the title); never in normal use.
                if (debug) SkeletonOverlay(frame = state.frame, highlight = update?.highlight, mirrored = mirrored, previewTransform = { previewView?.outputTransform }, modifier = Modifier.fillMaxSize())
                // The one frame guide: four corner brackets, white until the start position is held, then lime.
                FrameBrackets(
                    progress = holdProgress,
                    modifier = Modifier.fillMaxSize().statusBarsPadding().padding(
                        start = if (landscape) 22.dp else 24.dp, end = if (landscape) 22.dp else 24.dp,
                        top = if (landscape) 54.dp else 60.dp, bottom = if (landscape) 22.dp else 84.dp + 24.dp,
                    ),
                )
            }
            // 2. The solid black box: portrait at the bottom, landscape a column on the right.
            if (landscape) Column(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(SideW).background(V3.Black).navigationBarsPadding(),
                verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.End,
            ) {
                Box(Modifier.width(76.dp), contentAlignment = Alignment.Center) {
                    RoundControl(plusLabel, V3Icons.Plus, ControlStyle.OUTLINE, enabled = canPlus && phase != Phase.CALIBRATE,
                        description = if (canPlus) "$plusLabel: raise this set's target" else "Target is at the most for now") { plus() }
                }
                Box(Modifier.width(76.dp), contentAlignment = Alignment.Center) { PauseControl(phase, state.paused) { viewModel.setPaused(!state.paused); Haptics.tap(view) } }
                Box(Modifier.width(76.dp), contentAlignment = Alignment.Center) { DoneControl(phase, state.paused, state.count) { done() } }
            } else Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(BoxH + navBottom)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(V3.Black),
            ) {
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 16.dp + navBottom),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    DoneControl(phase, state.paused, state.count) { done() }
                    PauseControl(phase, state.paused) { viewModel.setPaused(!state.paused); Haptics.tap(view) }
                }
            }

            // 3. On the camera: top bar, mute, the note, and the pills above the box.
            val previewW = if (landscape) maxWidth - SideW else maxWidth
            val previewBottom = if (landscape) 0.dp else BoxH + navBottom
            Box(Modifier.width(previewW).fillMaxHeight().padding(bottom = previewBottom)) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    ScrimButton(V3Icons.Close, null, "Close") { onBack() }
                    // A dark pill behind both lines, like the buttons, so a bright picture can't hide them.
                    Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        Column(
                            Modifier.clip(RoundedCornerShape(50)).background(V3.Scrim)
                                .combinedClickable(onClick = {}, onLongClick = { debug = !debug; Haptics.tick(view) })
                                .padding(horizontal = 18.dp, vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(type.label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, textAlign = TextAlign.Center)
                            // What counts as a rep here (Settings > Range of motion).
                            Text(
                                "${state.strictness.label} counting", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1,
                                modifier = Modifier.semantics { contentDescription = "${state.strictness.label} counting. ${state.strictness.about}" },
                            )
                        }
                    }
                    ScrimButton(V3Icons.Flip, "Flip", "Flip camera") { flip() }
                }
                ScrimButton(
                    if (state.muted) V3Icons.Muted else V3Icons.Voice, null, if (state.muted) "Voice off, tap to turn on" else "Voice on, tap to mute",
                    modifier = Modifier.align(if (landscape) Alignment.TopStart else Alignment.TopEnd).statusBarsPadding()
                        .padding(top = if (landscape) 72.dp else 74.dp, start = if (landscape) 40.dp else 0.dp, end = if (landscape) 0.dp else 34.dp),
                ) { viewModel.toggleMute(); Haptics.tick(view) }
                if (settings.liveAngle && phase == Phase.COUNT && update?.startProgress == null) LiveAngleChip(
                    type, update?.gauge?.value, state.depth,
                    Modifier.align(if (landscape) Alignment.TopStart else Alignment.TopEnd).statusBarsPadding()
                        .padding(top = 126.dp, start = if (landscape) 40.dp else 0.dp, end = if (landscape) 0.dp else 24.dp),
                )
                if (debug) Column(Modifier.statusBarsPadding().padding(top = 76.dp, start = 12.dp)) {
                    DebugPanel(state)
                    FlowRow(Modifier.padding(top = 8.dp).width(300.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DebugChip(if (state.model == PoseModel.ACCURATE) "Accurate model" else "Fast model") { viewModel.toggleModel() }
                        onVideoTest?.let { DebugChip("Test with a video", it) }
                        DebugChip("Old screen (Record)", onClassic)
                        if (viewModel.canCalibrate) DebugChip("Recalibrate") { recalibrating = true; viewModel.startCalibration(); phase = Phase.CALIBRATE }
                        // Debug builds only: see the counting screen without a body in frame (nothing is saved).
                        if (com.tsuyoku.BuildConfig.DEBUG) DebugChip("Debug: skip to counting") { viewModel.clearCalibration(); phase = Phase.COUNT }
                    }
                }

                // The setup status, a framing warning or the coach's cue: one place, above the pills and ring.
                val noteMod = if (landscape) Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 60.dp, start = 110.dp, end = 110.dp)
                else Modifier.align(Alignment.BottomCenter).padding(start = 36.dp, end = 36.dp, bottom = ringSize / 2 + 12.dp)
                val c = cue
                when {
                    phase == Phase.CALIBRATE -> CalibrationCard(
                        calib ?: Calibration(), inPosition, update?.status ?: state.setupHint, recalibrating, type,
                        onCant = { viewModel.markCant(); viewModel.skipCalibration(); phase = Phase.CANT },
                        onRedo = { viewModel.startCalibration() },
                        onSkip = {
                            if (!recalibrating) scope.launch { container.settings.skipAbilityCheck(type) }
                            viewModel.skipCalibration(); recalibrating = false; phase = Phase.SETUP
                        },
                        onStandard = { viewModel.skipCalibration(); phase = Phase.SETUP },
                        modifier = if (landscape) Modifier.align(Alignment.Center).widthIn(max = 420.dp).padding(horizontal = 24.dp)
                        else Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = ringSize / 2 + 12.dp),
                    )
                    c != null && phase == Phase.COUNT -> CueCard(
                        com.tsuyoku.trainer.RuleWriter.struggle(c), noteMod.fillMaxWidth(),
                        onRest = { cue = null; if (state.count > 0) finishSet() else viewModel.setPaused(true) },
                        onEasier = { cue = null; perSet = (perSet * 0.7).toInt().coerceAtLeast(state.count + 1) },
                        onEnd = { cue = null; val reps = state.count; viewModel.newSet(); if (reps > 0) { done = done + reps; doneTargets = doneTargets + perSet }; phase = Phase.DONE },
                    )
                    warning != null -> Note(warning, warn = true, modifier = noteMod.fillMaxWidth())
                    status != null -> Note(status, warn = false, modifier = noteMod.fillMaxWidth())
                }

                // "Sets, range" and "+2 reps" (portrait: either side just above the box; landscape: Sets, range bottom left).
                if (phase != Phase.CALIBRATE) {
                    if (landscape) PillButton("Sets, range", "Edit sets, break and range of motion", Modifier.align(Alignment.BottomStart).padding(start = 40.dp, bottom = 24.dp)) { editingPlan = true }
                    else Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        PillButton("Sets, range", "Edit sets, break and range of motion") { editingPlan = true }
                        PillButton(if (canPlus) plusLabel else "At the most", if (canPlus) "$plusLabel: raise this set's target" else "Target is at the most for now", enabled = canPlus, wide = true) { plus() }
                    }
                }
            }

            // 4. The rep ring: half over the camera, half in the box (landscape: across the column's edge, next to Pause).
            val ringMod = if (landscape) Modifier.align(Alignment.CenterEnd).padding(end = SideW - ringSize / 2)
            else Modifier.align(Alignment.BottomCenter).padding(bottom = BoxH + navBottom - ringSize / 2)
            if (phase == Phase.SETUP || phase == Phase.COUNT || phase == Phase.CALIBRATE) RepRing(
                count = ringCount, target = ringTarget, seconds = seconds && phase != Phase.CALIBRATE,
                top = ringTop, bottom = ringBottom, size = ringSize, countSp = if (landscape) 58f else 66f,
                modifier = ringMod.graphicsLayer { val k = pop.value * (0.6f + 0.4f * ringIn.value); scaleX = k; scaleY = k; alpha = ringIn.value.coerceIn(0f, 1f) }
                    .semantics { contentDescription = "$ringTop. $ringCount of $ringTarget ${if (seconds) "seconds" else "reps"}. $ringBottom"; liveRegion = LiveRegionMode.Polite },
            )
        }

        if (stamp) com.tsuyoku.ui.eggs.KanjiStamp(onDone = { stamp = false })

        // Full-screen states: can't do, break, summary. Plain screens: no games.
        val hour = remember { java.time.LocalTime.now().hour }
        val mood = TsuyoMoods.forMoment(
            when {
                phase == Phase.REST && cheering -> TsuyoMoods.Moment.JUST_FINISHED
                phase == Phase.REST -> TsuyoMoods.Moment.BREAK
                else -> TsuyoMoods.Moment.SUMMARY
            }, hour,
        )
        if (phase == Phase.CANT) FullScreen(bottom = { LimeButton("Done", Modifier.fillMaxWidth()) { onBack() } }) {
            Text("No problem", color = V3.Text, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
            Text("We'll start easier and leave ${type.label.lowercase()} out of your plans for now. You can retest any time in Settings, My abilities.", color = V3.Muted, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
            PersonalRanges.easierVariation(type)?.let { v ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(V3.Section).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("TRY THIS FIRST", color = V3.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(v, color = V3.Lime, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    Text("The camera can't judge this one yet: log it by hand.", color = V3.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                }
            }
        }
        // The break fades and shrinks toward the rep ring when it ends, instead of vanishing.
        AnimatedVisibility(
            phase == Phase.REST,
            enter = fadeIn(tween(250)),
            exit = if (reduce) fadeOut(tween(150)) else fadeOut(tween(450)) + androidx.compose.animation.scaleOut(tween(450, easing = FastOutSlowInEasing), targetScale = 0.85f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.8f)),
        ) { FullScreen(bottom = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlineButton("−15 s", Modifier.weight(1f)) { changeRest(-15) }
                OutlineButton("+15 s", Modifier.weight(1f)) { changeRest(15) }
                LimeButton("Skip", Modifier.weight(1f)) { restEndsAt = System.currentTimeMillis() }
            }
        }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (settings.tsuyo) Tsuyo(mood, width = 48.dp, idle = true)
                Text("Break", color = V3.Text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            }
            val full = max(1, restSec)
            val left by animateFloatAsState(restLeft.toFloat() / full, tween(if (reduce) 0 else 900), label = "rest")
            Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val sw = 12.dp.toPx()
                    drawCircle(V3.Track, size.minDimension / 2 - sw / 2, style = Stroke(sw))
                    drawArc(V3.Lime, -90f, 360f * left.coerceIn(0f, 1f), false, Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Butt))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$restLeft", color = V3.Text, fontSize = fixedSp(72f), lineHeight = fixedSp(76f), fontWeight = FontWeight.ExtraBold)
                    Text("seconds", color = V3.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(if (restAuto) AutoRest.label(restSec) else "Rest $restSec s", color = V3.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
            Text("Next: set ${setIndex + 1} of $sets · $perSet ${if (seconds) "seconds" else if (perSet == 1) "rep" else "reps"}", color = V3.Text, fontSize = 16.sp, textAlign = TextAlign.Center)
            if (settings.voiceCommands) VoiceLine(voiceAvailable, voiceListening, voiceNote, onUndo = voiceUndo?.let { u -> { u(); voiceUndo = null; voiceNote = "Undone" } })
            SetCards(sets, perSet, done, doneTargets, nextIndex = setIndex + 1)
            FixCountLink(state.lastSet, seconds) { fixingCount = true }
        }
        }
        if (phase == Phase.DONE) FullScreen(bottom = { LimeButton("Done", Modifier.fillMaxWidth()) { onBack() } }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (settings.tsuyo) Tsuyo(mood, width = 48.dp, idle = true)
                Text(if (done.size == 1) "1 set done" else "${done.size} sets done", color = V3.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text("${done.sum()}", color = V3.Lime, fontSize = fixedSp(96f), lineHeight = fixedSp(100f), fontWeight = FontWeight.ExtraBold)
            Text(type.unitPlural + if (state.usesRange && !seconds) " at your range" else "", color = V3.Muted, fontSize = 15.sp)
            if (done.isNotEmpty()) SetCards(done.size, perSet, done, doneTargets, nextIndex = -1)
            FixCountLink(state.lastSet, seconds) { fixingCount = true }
            if (workoutStartMs > 0 && done.sum() > 0) {
                val took = (workoutEndMs.takeIf { it > 0 } ?: System.currentTimeMillis()) - workoutStartMs
                // Part 1e: only workouts at this same range are compared, so an easier range never looks like progress.
                val depthKey = remember(settings, type) { com.tsuyoku.data.RepDepths.keyFor(type, settings) }
                val past = remember(workoutStartMs, log, depthKey) { com.tsuyoku.data.WorkoutHistory.before(log.sessions, type, workoutStartMs, depthKey) }
                // Part 1d: reps added after a set can't make a new best.
                val verified = remember(log, workoutStartMs) { log.sessions.filter { it.type == type && it.startedAtMs >= workoutStartMs }.sumOf { it.verifiedReps } }
                var pick by remember(past.size) { mutableIntStateOf(past.lastIndex) }
                val against = past.getOrNull(pick)
                val whenText = if (pick == past.lastIndex) "last time" else against?.let {
                    java.time.Instant.ofEpochMilli(it.startMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))
                } ?: "last time"
                val lines = com.tsuyoku.data.WorkoutHistory.compare(done.sum(), took, past, seconds, against, whenText, verified = verified)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(V3.Section).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Time ${com.tsuyoku.ui.components.formatDuration(took)}", color = V3.Text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    lines.forEachIndexed { i, l -> Text(l, color = if (i == 0 && l.startsWith("+") || l.startsWith("Your best")) V3.Lime else V3.Muted, fontSize = 14.sp) }
                    if (past.size >= 2) {
                        Text("Compare with: ${if (pick == past.lastIndex) "last time" else whenText}", color = V3.Muted, fontSize = 12.sp)
                        androidx.compose.material3.Slider(
                            value = pick.toFloat(), onValueChange = { pick = it.roundToInt().coerceIn(0, past.lastIndex) },
                            valueRange = 0f..past.lastIndex.toFloat(), steps = (past.size - 2).coerceAtLeast(0),
                            colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = V3.Lime, activeTrackColor = V3.Lime, inactiveTrackColor = V3.Track),
                        )
                    }
                }
            }
        }
    }

    // Part 1c: possible missed reps, offered at the break or the summary (never over counting).
    val review = state.review
    if (review != null && !review.working && review.candidates.isNotEmpty() && (phase == Phase.REST || phase == Phase.DONE)) {
        MissedRepsDialog(review, type, onDecide = { i, a -> viewModel.decideMissed(i, a); Haptics.tick(view) }, onSkip = { viewModel.skipReview() })
    }
    val last = state.lastSet
    if (fixingCount && last != null) FixCountDialog(last, onEdit = { viewModel.editLastSet(it); Haptics.tick(view) }, onDismiss = { fixingCount = false })

    if (editingDepth) TsuDialog(title = "${type.label}: range of motion", onDismiss = { editingDepth = false }) {
        DepthEditor(type, state.depth) { d -> viewModel.changeDepth(d); Haptics.tick(view) }
    }

    if (editingPlan) TsuDialog(title = "Sets and range", onDismiss = { editingPlan = false }, confirmText = "Done") {
        // The same drag wheels as age, height and weight in setup.
        val minRest = com.tsuyoku.data.AgeRules.minRestSeconds(profile)
        val repCap = SetAdjust.cap(false, teen)
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PlanWheel("Sets", (1..10).toList(), sets, { "$it" }, "sets") { sets = it }
            if (seconds) PlanWheel("Seconds each set", (5..SetAdjust.cap(true, teen) step 5).toList(), perSet - perSet % 5, { "$it" }, "s") { perSet = it }
            else PlanWheel("Reps each set", (1..repCap).toList(), perSet.coerceAtMost(repCap), { "$it" }, "reps") { perSet = it }
            val rests = (0..300 step 15).filter { it >= minRest }
            PlanWheel("Break", rests, rests.minBy { abs(it - restSec) }, { "$it" }, "s") { restSec = it; restAuto = false }
            PlanWheel("Break after every", (1..10).toList(), breakEvery, { "$it" }, if (breakEvery == 1) "set" else "sets") { breakEvery = it }
            if (!state.auto && com.tsuyoku.data.RepDepths.specs[type] != null) {
                SettingRow("Range of motion", com.tsuyoku.data.RepDepths.describe(type, state.depth), "Change") { editingPlan = false; editingDepth = true }
            }
            if (viewModel.canCalibrate && setIndex == 1 && phase != Phase.COUNT) {
                SettingRow(
                    if (retest) "You've been getting stronger" else "Range check",
                    if (retest) "Retest your range so it counts your new depth." else "3 slow reps so it counts at your own range.",
                    if (retest) "Retest" else "Redo",
                ) { editingPlan = false; recalibrating = true; viewModel.startCalibration(); phase = Phase.CALIBRATE }
            }
        }
    }
}

/** Text size that ignores the phone's font scale: the ring and big numbers are already large and must fit their circle. */
@Composable
private fun fixedSp(v: Float): TextUnit = with(LocalDensity.current) { (v / fontScale.coerceAtLeast(1f)).sp }

/** The one frame guide (Camera.dc.html): four 30 dp corner brackets, white until the start position is held, then lime. */
@Composable
private fun FrameBrackets(progress: Float, modifier: Modifier) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(120), label = "frame")
    val color = lerp(Color.White, V3.Lime, p)
    Canvas(modifier.semantics { contentDescription = "Frame guide: fit inside the corners" }) {
        val l = 30.dp.toPx(); val s = 3.dp.toPx()
        val w = size.width; val h = size.height
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(color, Offset(x, y + s / 2 * dy), Offset(x + dx * l, y + s / 2 * dy), s)
            drawLine(color, Offset(x + s / 2 * dx, y), Offset(x + s / 2 * dx, y + dy * l), s)
        }
        corner(0f, 0f, 1f, 1f); corner(w, 0f, -1f, 1f); corner(0f, h, 1f, -1f); corner(w, h, -1f, -1f)
    }
}

/**
 * The round segmented rep ring (Camera.dc.html): black disc, one segment per rep (a smooth arc
 * for holds and long sets), with set, count, target and rest inside. Text ignores font scale so
 * it always fits; the count is the biggest thing on screen.
 */
@Composable
private fun RepRing(count: Int, target: Int, seconds: Boolean, top: String, bottom: String, size: Dp, countSp: Float, modifier: Modifier) {
    val reduce = rememberReduceMotion()
    val n = RingSegments.count(target, seconds)
    val frac = (count.toFloat() / target.coerceAtLeast(1)).coerceIn(0f, 1f)
    val fracAnim by animateFloatAsState(frac, if (reduce) snap() else tween(250, easing = FastOutSlowInEasing), label = "fill")
    Box(modifier.size(size).clip(CircleShape).background(V3.RingDisc), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            // The mockup's viewBox 240, radius 110, stroke 12.
            val k = this.size.minDimension / 240f
            val sw = 12f * k
            val r = 110f * k
            val tl = Offset(center.x - r, center.y - r); val sz = Size(r * 2, r * 2)
            if (n <= 1) {
                drawArc(V3.Track, -90f, 360f, false, tl, sz, style = Stroke(sw))
                if (fracAnim > 0f) drawArc(V3.Lime, -90f, 360f * fracAnim, false, tl, sz, style = Stroke(sw))
            } else {
                val step = 360f / n
                val sweep = RingSegments.sweep(n)
                for (i in 0 until n) drawArc(if (i < count) V3.Lime else V3.Track, -90f + i * step, sweep, false, tl, sz, style = Stroke(sw))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(top, color = V3.Muted, fontSize = fixedSp(10f), fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text("$count", color = Color.White, fontSize = fixedSp(if (count >= 100) countSp * 0.8f else countSp), lineHeight = fixedSp(countSp), fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
            Text(if (seconds) "of $target s" else "of $target", color = V3.Lime, fontSize = fixedSp(15f), fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(bottom, color = V3.Muted, fontSize = fixedSp(10f), fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

private enum class ControlStyle { OUTLINE, WHITE, LIME }

/** A 56 dp round control with its label under it (the mockups' Done, Pause, Resume, +2 reps). */
@Composable
private fun RoundControl(label: String, glyph: V3Glyph, style: ControlStyle, enabled: Boolean = true, description: String = label, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    com.tsuyoku.ui.components.PressHaptic(interaction)
    Column(
        Modifier.width(84.dp).graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val bg = when (style) { ControlStyle.OUTLINE -> Color.Transparent; ControlStyle.WHITE -> V3.Text; ControlStyle.LIME -> V3.Lime }
        val fg = if (style == ControlStyle.OUTLINE) V3.Text else Color.Black
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(bg)
                .then(if (style == ControlStyle.OUTLINE) Modifier.border(1.5.dp, V3.Outline, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) { V3Icon(glyph, fg) }
        Text(label, color = V3.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** NEXT2 8: mic indicator, what was heard and Undo, on the break screen. */
@Composable
private fun VoiceLine(available: Boolean, listening: Boolean, note: String?, onUndo: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (listening) V3.Lime else V3.Track))
        Text(
            when {
                !available -> "Voice commands need this phone's offline speech recognition."
                note != null -> note
                listening -> "Listening: try \"add 10 seconds\" or \"skip rest\""
                else -> "Mic starting…"
            },
            color = if (listening) V3.Text else V3.Muted, fontSize = 13.sp,
        )
        if (onUndo != null) Text("Undo", color = V3.Lime, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(onClick = onUndo).padding(6.dp))
    }
}

@Composable
private fun PauseControl(phase: Phase, paused: Boolean, onClick: () -> Unit) {
    val live = phase == Phase.SETUP || phase == Phase.COUNT
    if (paused) RoundControl("Resume", V3Icons.Play, ControlStyle.LIME, enabled = live, description = "Resume counting", onClick = onClick)
    else RoundControl("Pause", V3Icons.Pause, ControlStyle.WHITE, enabled = live, description = "Pause counting", onClick = onClick)
}

@Composable
private fun DoneControl(phase: Phase, paused: Boolean, count: Int, onClick: () -> Unit) {
    val description = when {
        phase == Phase.COUNT && paused -> "Done: end the workout"
        phase == Phase.COUNT -> "Done: end this set at $count"
        else -> "Done: close"
    }
    RoundControl("Done", V3Icons.Stop, ControlStyle.OUTLINE, description = description, onClick = onClick)
}

/** A 44 dp round button (or a pill, with [label]) on the camera: black at 65%. */
@Composable
private fun ScrimButton(glyph: V3Glyph, label: String?, description: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(44.dp).then(if (label == null) Modifier.width(44.dp) else Modifier).clip(RoundedCornerShape(22.dp)).background(V3.Scrim)
            .clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = description }
            .padding(horizontal = if (label == null) 0.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        V3Icon(glyph, Color.White, size = if (label == null) 20.dp else 18.dp)
        if (label != null) Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** "Sets, range" and "+2 reps" over the camera. */
@Composable
private fun PillButton(text: String, description: String, modifier: Modifier = Modifier, enabled: Boolean = true, wide: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(V3.Scrim).graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = description }
            .padding(horizontal = if (wide) 22.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/** A short line over the camera: the setup status (plain) or a framing warning (orange edge). */
@Composable
private fun Note(text: String, warn: Boolean, modifier: Modifier) {
    Text(
        text, color = if (warn) V3.WarnText else V3.Text, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
        modifier = modifier.clip(RoundedCornerShape(12.dp)).background(V3.Black)
            .border(1.5.dp, if (warn) V3.Warn else V3.Divider, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** The coach's struggle cue during a set (coach sessions only): rest now, easier, or end. */
@Composable
private fun CueCard(text: String, modifier: Modifier, onRest: () -> Unit, onEasier: () -> Unit, onEnd: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(V3.Black).border(1.5.dp, V3.Divider, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text, color = V3.Text, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineButton("Rest now", Modifier.weight(1f), height = 44.dp, onClick = onRest)
            OutlineButton("Easier", Modifier.weight(1f), height = 44.dp, onClick = onEasier)
            LimeButton("End", Modifier.weight(1f), height = 44.dp, onClick = onEnd)
        }
    }
}

/** The range check (item 15/21): 3 slow reps, with "I can't do this" as a normal choice. */
@Composable
private fun CalibrationCard(
    c: Calibration, inPosition: Boolean, hint: String, recalibrating: Boolean, type: ExerciseType,
    onCant: () -> Unit, onRedo: () -> Unit, onSkip: () -> Unit, onStandard: () -> Unit, modifier: Modifier,
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(V3.Black).border(1.5.dp, V3.Divider, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            c.tooSmall -> {
                Text("A small range for now", color = V3.Text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text("Too small to count safely. Try ${PersonalRanges.easierVariation(type) ?: "an easier version"} (logged by hand) and retest later.", color = V3.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                LimeButton("Use the standard range", Modifier.fillMaxWidth(), height = 46.dp, onClick = onStandard)
            }
            c.timedOut -> {
                // Part 1f: the check stops after 2 minutes; nothing was saved.
                Text("Out of time", color = V3.Text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text("I saw ${c.reps} of 3 slow reps in 2 minutes. Redo it, or skip and count at your chosen range.", color = V3.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LimeButton("Redo", Modifier.weight(1f), height = 46.dp, onClick = onRedo)
                    OutlineButton("Skip", Modifier.weight(1f), height = 46.dp, onClick = onSkip)
                }
            }
            else -> {
                Text(if (c.done) "Got it" else if (!inPosition) "Fit in the frame" else "Show me your range", color = V3.Text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    if (c.done) "Reps count just inside your best point." else if (!inPosition) hint
                    else if (c.tooFast) "A bit slower: that one was too quick to measure. About 2 seconds down and up."
                    else "3 slow, comfortable reps. Stop with about 2 left. Stop if it hurts.",
                    color = V3.Muted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (!c.done) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineButton("I can't do this", Modifier.weight(1f), height = 46.dp, onClick = onCant)
                    OutlineButton(if (recalibrating) "Keep my range" else "Skip", Modifier.weight(1f), height = 46.dp, onClick = onSkip)
                }
            }
        }
    }
}

/** "Last set 12 · Fix count" under the set cards (reps only; timed sets are timed, not counted). */
@Composable
private fun FixCountLink(last: com.tsuyoku.data.WorkoutSession?, seconds: Boolean, onClick: () -> Unit) {
    if (last == null || seconds || last.byHand) return
    Text(
        "Last set ${last.reps}${if (last.adjusted) " (changed)" else ""} · Fix count", color = V3.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
private fun SetCards(count: Int, perSet: Int, done: List<Int>, targets: List<Int>, nextIndex: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val shown = count.coerceAtMost(6)
        for (n in 1..shown) {
            val real = done.getOrNull(n - 1)
            val next = n == nextIndex
            Box(
                Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (real != null) V3.Lime else V3.Section)
                    .border(2.dp, if (next) V3.Lime else Color.Transparent, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                // Only the reps, done of target ("5/10"), one line, the same size in every card.
                Text("${real ?: 0}/${if (real != null) targets.getOrNull(n - 1) ?: perSet else perSet}", color = if (real != null) Color.Black else V3.Text,
                    fontSize = (if (shown <= 3) 22 else if (shown <= 4) 18 else 14).sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun LimeButton(text: String, modifier: Modifier = Modifier, height: Dp = 52.dp, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    com.tsuyoku.ui.components.PressHaptic(interaction)
    Box(
        modifier.heightIn(min = height).clip(RoundedCornerShape(height / 2)).background(V3.Lime)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1) }
}

@Composable
private fun OutlineButton(text: String, modifier: Modifier = Modifier, height: Dp = 52.dp, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    com.tsuyoku.ui.components.PressHaptic(interaction)
    Box(
        modifier.heightIn(min = height).clip(RoundedCornerShape(height / 2)).border(1.5.dp, V3.Outline, RoundedCornerShape(height / 2))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = V3.Text, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1) }
}

/** A row in the sets dialog: what it is, its value, and a lime action. */
@Composable
private fun SettingRow(title: String, value: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(V3.Section).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = V3.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(value, color = V3.Muted, fontSize = 13.sp)
        }
        Text(action, color = V3.Lime, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun DebugChip(text: String, onClick: () -> Unit) {
    Text(text, color = Color.White, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp))
}

/** Break, summary and can't-do: black, scrollable (landscape and large text), the main button pinned at the bottom. */
@Composable
private fun FullScreen(bottom: @Composable () -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(V3.Black)
            .clickable(enabled = true, onClick = {}, indication = null, interactionSource = remember { MutableInteractionSource() })
            .safeDrawingPadding(),
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { content() }
        Box(Modifier.fillMaxWidth().background(V3.Section).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)) { bottom() }
    }
}

/** One labelled drag wheel in the sets dialog. */
@Composable
private fun PlanWheel(title: String, values: List<Int>, selected: Int, label: (Int) -> String, unit: String, onSelect: (Int) -> Unit) {
    Column {
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        com.tsuyoku.ui.components.WheelPicker(values = values, selected = selected.coerceIn(values.first(), values.last()), onSelect = onSelect, label = label, unit = unit, itemWidth = 64.dp, height = 68.dp, description = title)
    }
}
