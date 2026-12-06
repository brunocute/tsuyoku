package com.tsuyoku.exercise

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tsuyoku.BuildConfig
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Strictness
import com.tsuyoku.muscleup.MuscleUpConfig
import com.tsuyoku.pullup.PullUpConfig
import com.tsuyoku.pushup.PushUpConfig
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.muscleup.MuscleUpTracker
import com.tsuyoku.pullup.PullUpTracker
import com.tsuyoku.pushup.PushUpTracker
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

data class ExerciseUiState(
    val type: ExerciseType,
    val setupHint: String,
    val betaNote: String?,
    /** The counting level this screen's sets use (Settings → Rep counting strictness). */
    val strictness: Strictness = Strictness.STANDARD,
    val update: TrackerUpdate? = null,
    val frame: PoseFrame? = null,
    val lastFeedback: String? = null,
    val fps: Double = 0.0,
    val muted: Boolean = false,
    val model: PoseModel = PoseModel.ACCURATE,
    /** "Detect it for me" mode, and what it detected (null while still working it out). */
    val auto: Boolean = false,
    val detected: ExerciseType? = null,
    /** Paused: frames are ignored and timers stop (item 15). */
    val paused: Boolean = false,
    /** The range check in progress (item 15/21), or null when counting normally. */
    val calibration: Calibration? = null,
    /** This exercise counts against your personal range. */
    val usesRange: Boolean = false,
    /** Part 1b: body parts out of frame, so the count may be off (and how to fix it). */
    val framingNote: String? = null,
    /** Part 1c: possible missed reps found in the last set's pose points, waiting for a decision. */
    val review: MissedReview? = null,
    /** The last saved set (Part 1d: add or remove up to 5 reps). */
    val lastSet: WorkoutSession? = null,
    /** This set's rep depth (Part 1e), for the live angle figure. */
    val depth: com.tsuyoku.data.RepDepth = com.tsuyoku.data.RepDepth(),
    /** NEXT2 9: "Paused. Your hips dropped." / "Resumed" during a hold, shown as text too. */
    val holdCue: String? = null,
) {
    val count: Int get() = update?.count ?: 0
}

/**
 * Range check progress: [reps] of 3 seen; [tooSmall] when the range was below the safe minimum.
 * [tooFast]: the last rep was quicker than [com.tsuyoku.data.RangeRecorder.MIN_REP_MS] and wasn't
 * taken. [timedOut]: 3 slow reps didn't come within [CALIBRATION_MAX_MS] (Redo or Skip).
 */
data class Calibration(val reps: Int = 0, val done: Boolean = false, val tooSmall: Boolean = false, val tooFast: Boolean = false, val timedOut: Boolean = false, val startedAtMs: Long = 0L)

/** The range check gives up after this long (Part 1f: max 2 minutes). */
const val CALIBRATION_MAX_MS = 120_000L

/**
 * Part 1c: what the after-set check found. [decided] holds the candidates' indices you
 * accepted (true) or rejected (false); [working] while it's still looking.
 */
data class MissedReview(
    val sessionId: String,
    val setStartMs: Long,
    val candidates: List<SetReview.Candidate> = emptyList(),
    val decided: Map<Int, Boolean> = emptyMap(),
    val working: Boolean = true,
    val openedAtMs: Long = System.currentTimeMillis(),
) {
    val accepted: Int get() = decided.count { it.value }
    val allDecided: Boolean get() = !working && decided.size == candidates.size
}

/** One-off moments the screen animates. Unlike [ExerciseUiState], none of these are dropped. */
sealed interface CounterSignal {
    data class Rep(val count: Int) : CounterSignal
    data object NotCounted : CounterSignal
    /** The start position was held: the screen flashes "Ready" and chimes. */
    data object Ready : CounterSignal
    data class Saved(val reps: Int) : CounterSignal
}

/**
 * The tracker for [type]. With a [range] (item 15) the depth threshold becomes your own: a set
 * margin inside your measured best, within safe limits. A custom [depth] (Part 1e) sets the start
 * and depth angles directly (inside their safe limits) and wins over the range.
 */
fun trackerFor(
    type: ExerciseType,
    strictness: Strictness = Strictness.STANDARD,
    range: com.tsuyoku.data.PersonalRange? = null,
    depth: com.tsuyoku.data.RepDepth? = null,
): ExerciseTracker {
    val spec = com.tsuyoku.data.RepDepths.specs[type]
    if (depth != null && depth.level == com.tsuyoku.data.DepthLevel.CUSTOM && spec != null) {
        val (st, tg) = spec.safe(depth.startDeg, depth.targetDeg)
        return customTracker(type, st, tg)
    }
    val d = range?.let { com.tsuyoku.data.PersonalRanges.threshold(type, it, strictness) }
    return when (type) {
        ExerciseType.PUSH_UP -> PushUpTracker(PushUpConfig.forLevel(strictness).let { if (d != null) it.copy(downThresholdDeg = d) else it })
        ExerciseType.SQUAT -> com.tsuyoku.bodyweight.SquatTracker(com.tsuyoku.bodyweight.SquatConfig.forLevel(strictness).let { if (d != null) it.copy(depthDeg = d) else it })
        ExerciseType.LUNGE -> com.tsuyoku.bodyweight.LungeTracker(com.tsuyoku.bodyweight.LungeConfig.forLevel(strictness).let { if (d != null) it.copy(depthDeg = d) else it })
        ExerciseType.DIP -> com.tsuyoku.bodyweight.DipTracker(com.tsuyoku.bodyweight.DipConfig.forLevel(strictness).let { if (d != null) it.copy(depthDeg = d) else it })
        ExerciseType.SIT_UP -> com.tsuyoku.bodyweight.SitUpTracker(com.tsuyoku.bodyweight.SitUpConfig.forLevel(strictness).let { if (d != null) it.copy(upDeg = d) else it })
        ExerciseType.GLUTE_BRIDGE -> com.tsuyoku.bodyweight.GluteBridgeTracker(com.tsuyoku.bodyweight.GluteBridgeConfig.forLevel(strictness).let { if (d != null) it.copy(upDeg = d) else it })
        else -> trackerStandard(type, strictness)
    }
}

/** Normal thresholds with the custom start [s] and depth [t] angles (already made safe by [com.tsuyoku.data.DepthSpec.safe]). */
private fun customTracker(type: ExerciseType, s: Double?, t: Double?): ExerciseTracker {
    val n = Strictness.STANDARD
    return when (type) {
        ExerciseType.PUSH_UP -> PushUpTracker(PushUpConfig.forLevel(n).let { c ->
            val up = s ?: c.upThresholdDeg
            c.copy(upThresholdDeg = up, downThresholdDeg = t ?: c.downThresholdDeg, startFloorDeg = minOf(c.startFloorDeg, up - 5))
        })
        ExerciseType.SQUAT -> com.tsuyoku.bodyweight.SquatTracker(com.tsuyoku.bodyweight.SquatConfig.forLevel(n).let { c ->
            val st = s ?: c.standDeg
            c.copy(standDeg = st, standFloorDeg = minOf(c.standFloorDeg, st - 5), depthDeg = t ?: c.depthDeg)
        })
        ExerciseType.LUNGE -> com.tsuyoku.bodyweight.LungeTracker(com.tsuyoku.bodyweight.LungeConfig.forLevel(n).let { c ->
            val st = s ?: c.standDeg
            c.copy(standDeg = st, standFloorDeg = minOf(c.standFloorDeg, st - 5), depthDeg = t ?: c.depthDeg)
        })
        ExerciseType.DIP -> com.tsuyoku.bodyweight.DipTracker(com.tsuyoku.bodyweight.DipConfig.forLevel(n).let { c ->
            val lo = s ?: c.lockoutDeg
            c.copy(lockoutDeg = lo, lockoutFloorDeg = minOf(c.lockoutFloorDeg, lo - 5), depthDeg = t ?: c.depthDeg)
        })
        ExerciseType.SIT_UP -> com.tsuyoku.bodyweight.SitUpTracker(com.tsuyoku.bodyweight.SitUpConfig.forLevel(n).let { c ->
            val dn = s ?: c.downDeg
            c.copy(downDeg = dn, downCeilingDeg = maxOf(c.downCeilingDeg, dn + 5), upDeg = t ?: c.upDeg)
        })
        ExerciseType.GLUTE_BRIDGE -> com.tsuyoku.bodyweight.GluteBridgeTracker(com.tsuyoku.bodyweight.GluteBridgeConfig.forLevel(n).let { c ->
            val dn = s ?: c.downDeg
            val up = t ?: c.upDeg
            c.copy(downDeg = dn, downCeilingDeg = maxOf(c.downCeilingDeg, dn + 5), upDeg = up, minUpDeg = minOf(c.minUpDeg, up))
        })
        ExerciseType.PULL_UP -> PullUpTracker(PullUpConfig.forLevel(n).let { c ->
            val ex = s ?: c.extendedDeg
            c.copy(extendedDeg = ex, extendedFloorDeg = minOf(c.extendedFloorDeg, ex - 5))
        })
        ExerciseType.WALL_SIT -> com.tsuyoku.bodyweight.WallSitTracker(com.tsuyoku.bodyweight.WallSitConfig.forLevel(n).let { c ->
            val mx = t ?: c.maxKneeDeg
            c.copy(maxKneeDeg = mx, minKneeDeg = minOf(c.minKneeDeg, mx - 20))
        })
        ExerciseType.PLANK -> com.tsuyoku.bodyweight.PlankTracker(com.tsuyoku.bodyweight.PlankConfig.forLevel(n).let { c -> c.copy(straightDeg = t ?: c.straightDeg) })
        ExerciseType.DEAD_HANG -> com.tsuyoku.pullup.DeadHangTracker(com.tsuyoku.pullup.DeadHangConfig.forLevel(n).let { c -> c.copy(straightDeg = t ?: c.straightDeg) })
        else -> trackerStandard(type, n)
    }
}

private fun trackerStandard(type: ExerciseType, strictness: Strictness): ExerciseTracker = when (type) {
    ExerciseType.PUSH_UP -> PushUpTracker(PushUpConfig.forLevel(strictness))
    ExerciseType.PULL_UP -> PullUpTracker(PullUpConfig.forLevel(strictness))
    ExerciseType.MUSCLE_UP -> MuscleUpTracker(MuscleUpConfig.forLevel(strictness))
    ExerciseType.SQUAT -> com.tsuyoku.bodyweight.SquatTracker(com.tsuyoku.bodyweight.SquatConfig.forLevel(strictness))
    ExerciseType.SIT_UP -> com.tsuyoku.bodyweight.SitUpTracker(com.tsuyoku.bodyweight.SitUpConfig.forLevel(strictness))
    ExerciseType.DIP -> com.tsuyoku.bodyweight.DipTracker(com.tsuyoku.bodyweight.DipConfig.forLevel(strictness))
    ExerciseType.LUNGE -> com.tsuyoku.bodyweight.LungeTracker(com.tsuyoku.bodyweight.LungeConfig.forLevel(strictness))
    ExerciseType.PLANK -> com.tsuyoku.bodyweight.PlankTracker(com.tsuyoku.bodyweight.PlankConfig.forLevel(strictness))
    ExerciseType.JUMPING_JACK -> com.tsuyoku.bodyweight.JumpingJackTracker(com.tsuyoku.bodyweight.JumpingJackConfig.forLevel(strictness))
    ExerciseType.GLUTE_BRIDGE -> com.tsuyoku.bodyweight.GluteBridgeTracker(com.tsuyoku.bodyweight.GluteBridgeConfig.forLevel(strictness))
    ExerciseType.WALL_SIT -> com.tsuyoku.bodyweight.WallSitTracker(com.tsuyoku.bodyweight.WallSitConfig.forLevel(strictness))
    ExerciseType.HIGH_KNEES -> com.tsuyoku.bodyweight.HighKneesTracker(com.tsuyoku.bodyweight.HighKneesConfig.forLevel(strictness))
    ExerciseType.DEAD_HANG -> com.tsuyoku.pullup.DeadHangTracker(com.tsuyoku.pullup.DeadHangConfig.forLevel(strictness))
    else -> error("${type.label} is logged by hand; there is no camera counter for it")
}

/**
 * Shared camera-counter logic for every exercise: pose analysis, the exercise's tracker,
 * spoken counts, and saving sets to history.
 */
class ExerciseViewModel(app: Application, initialType: ExerciseType, val auto: Boolean = false) : AndroidViewModel(app) {

    /** Single thread that owns the tracker: camera frames, ML Kit results and user actions. */
    val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    /** Read once: a set is counted at one depth from start to finish, and saved with it (Part 1e). */
    var depth: com.tsuyoku.data.RepDepth = com.tsuyoku.data.RepDepths.of(initialType, app.appContainer.settings.value)
        private set
    var strictness: Strictness = depth.level.strictness
        private set
    private var customDepth: String? = com.tsuyoku.data.RepDepths.customText(initialType, depth)
    private var range: com.tsuyoku.data.PersonalRange? = app.appContainer.settings.value.ranges[initialType]
    private var tracker: ExerciseTracker = if (auto) com.tsuyoku.detect.AutoTracker(strictness) else trackerFor(initialType, strictness, range, depth)
    /** Part 1c: this set's pose points (no images) and the times reps were counted. Tracker thread only. */
    private val setFrames = ArrayList<PoseFrame>()
    private val setCounts = ArrayList<Long>()
    private val framing = FramingWatch()
    /** NEXT2 3: this set's compact trace for the after-set AI. Tracker thread only. */
    private val setRepMs = ArrayList<Long>()
    private val setDepths = ArrayList<Double>()
    private val setNotes = HashMap<String, Int>()
    private var setTraceFrames = 0
    private var repExtreme: Double? = null
    private val deeperIsLower: Boolean? = com.tsuyoku.data.PersonalRanges.rules[initialType]?.deeperIsLower
    /** NEXT2 9: spoken reasons when a hold pauses. */
    private val holdVoice = HoldPauseVoice(muted = { muted })
    private val setAi = app.appContainer.setAi
    /** The set's target, from the screen (for the trace). */
    @Volatile var currentTarget: Int = 0
    @Volatile var currentRestSec: Int = 0
    private val settingsRepo = app.appContainer.settings
    @Volatile private var paused = false
    private var recorder: com.tsuyoku.data.RangeRecorder? = null
    /** The exercise being counted; in detect mode it changes once the camera works it out. */
    val type: ExerciseType get() = tracker.type
    private val speaker = RepSpeaker(app)
    private val workouts = app.appContainer.workouts
    private val appScope = app.appContainer.appScope

    /** Voice counts and cues off (the camera screen's mute button); remembered between workouts. */
    @Volatile
    private var muted = app.appContainer.settings.value.voiceMuted
    private var lastFrameMs: Long? = null
    private var fps = 0.0
    private var lastFeedback: String? = null

    /** Start time of the set in progress. Tracker thread only. */
    private val setClock = SetClock()

    /**
     * Set when a recording starts and cleared when it finishes. If the screen is closed mid-
     * recording, the recording's own callback saves the set (with the video), not onCleared.
     */
    @Volatile
    private var recordingInProgress = false

    @Volatile
    private var recordingStartedAtMs: Long? = null

    /** Latest count, readable off the tracker thread once that thread has been shut down. */
    @Volatile
    private var lastCount = 0

    private val _state = MutableStateFlow(ExerciseUiState(initialType, tracker.setupHint, tracker.betaNote, strictness, auto = auto, muted = muted,
        usesRange = range != null && depth.level != com.tsuyoku.data.DepthLevel.CUSTOM && com.tsuyoku.data.PersonalRanges.rules.containsKey(initialType),
        model = if (initialType in FAST_MOVES) PoseModel.FAST else PoseModel.ACCURATE, depth = depth))

    /** Whether [type] can be calibrated to a personal range (angle-based exercises). */
    val canCalibrate: Boolean get() = !auto && com.tsuyoku.data.PersonalRanges.rules.containsKey(type)

    /**
     * Changes this exercise's rep depth from the camera screen (between sets): saved like the
     * Settings choice, and the counter is rebuilt with it. The set in progress, if any, keeps
     * nothing half-counted.
     */
    fun changeDepth(d: com.tsuyoku.data.RepDepth?) {
        val t = type
        val next = d ?: com.tsuyoku.data.RepDepth(com.tsuyoku.data.DepthLevel.of(settingsRepo.value.strictness))
        appScope.launch { settingsRepo.setDepth(t, d) }
        onTracker {
            depth = next
            strictness = next.level.strictness
            customDepth = com.tsuyoku.data.RepDepths.customText(t, next)
            if (recorder == null) tracker = trackerFor(t, strictness, range, next)
            lastCount = 0
            _state.update { it.copy(depth = next, strictness = strictness, update = null,
                usesRange = range != null && next.level != com.tsuyoku.data.DepthLevel.CUSTOM && com.tsuyoku.data.PersonalRanges.rules.containsKey(t)) }
        }
    }

    /** Pause stops counting and timers; resuming drops any half rep and checks the start again. */
    fun setPaused(on: Boolean) {
        paused = on
        _state.update { if (on) it.copy(paused = true) else it.copy(paused = false, update = null) }
        if (!on) onTracker { tracker.resetTracking(); lastFrameMs = null }
    }

    /** Starts the 3-rep range check (first time, or Recalibrate). Nothing counted in it is saved. */
    fun startCalibration() = onTracker {
        val rule = com.tsuyoku.data.PersonalRanges.rules[type] ?: return@onTracker
        recorder = com.tsuyoku.data.RangeRecorder(rule.deeperIsLower)
        tracker = trackerStandard(type, strictness)
        lastCount = 0
        _state.update { it.copy(calibration = Calibration(), update = null) }
        calibrationStartMs = null
    }

    /** Leaves the range check without a result (Skip: keep the standard depth, or the old range). */
    fun skipCalibration() = onTracker {
        recorder = null
        tracker = trackerFor(type, strictness, range, depth)
        _state.update { it.copy(calibration = null, update = null) }
    }

    private fun finishCalibration(extremes: List<Double>) {
        val best = com.tsuyoku.data.PersonalRanges.median(extremes) ?: return
        recorder = null
        if (com.tsuyoku.data.PersonalRanges.tooSmall(type, best)) {
            _state.update { it.copy(calibration = Calibration(3, done = true, tooSmall = true)) }
            return
        }
        val r = com.tsuyoku.data.PersonalRange(best, java.time.LocalDate.now().toEpochDay())
        range = r
        val t = type
        appScope.launch { settingsRepo.update { s -> s.copy(ranges = s.ranges + (t to r), abilities = s.abilities + (t to com.tsuyoku.data.Ability.CAN)) } }
        tracker = trackerFor(type, strictness, r, depth).also { it.skipStartHold() } // still in position
        lastCount = 0
        _state.update { it.copy(calibration = Calibration(3, done = true), usesRange = true, update = null) }
    }

    /** "I can't do this one": remembered, so plans leave it out until a retest. */
    fun markCant() {
        val t = type
        appScope.launch { settingsRepo.update { s -> s.copy(abilities = s.abilities + (t to com.tsuyoku.data.Ability.CANT_YET)) } }
    }

    /** Clears the "done" calibration card once the screen has shown it. */
    fun clearCalibration() = _state.update { it.copy(calibration = null) }
    val state: StateFlow<ExerciseUiState> = _state.asStateFlow()

    private val _signals = MutableSharedFlow<CounterSignal>(extraBufferCapacity = 16)
    val signals: SharedFlow<CounterSignal> = _signals.asSharedFlow()

    val analyzer = PoseAnalyzer(analysisExecutor, ::onFrame).also { if (initialType in FAST_MOVES) it.model = PoseModel.FAST }

    /** Saves the current set (if it has any reps) to history and starts a fresh one. */
    fun newSet() = onTracker {
        val saved = saveCurrentSet()
        resetCount()
        _signals.tryEmit(CounterSignal.Saved(saved))
        lastFeedback = if (saved > 0) "Saved set of $saved" else null
        _state.update { it.copy(update = it.update?.copy(count = 0, event = null), lastFeedback = lastFeedback) }
    }

    /** Detect mode: count [t] instead, starting a fresh set (the current one is saved first). */
    fun chooseExercise(t: ExerciseType) = onTracker {
        val auto = tracker as? com.tsuyoku.detect.AutoTracker ?: return@onTracker
        saveCurrentSet()
        auto.choose(t)
        lastCount = 0
        _state.update { it.copy(type = t, detected = t, update = it.update?.copy(count = 0, event = null)) }
    }

    /** NEXT2 5: this set's rep times so far (for near-failure in the auto rest); read before newSet(). */
    @Volatile private var liveRepMs: List<Long> = emptyList()
    fun currentRepMs(): List<Long> = liveRepMs

    /** Speaks [text] unless muted (break countdown). */
    fun say(text: String) { if (!muted) speaker.speak(text) }

    fun toggleMute() {
        muted = !muted
        if (muted) speaker.stop()
        _state.update { it.copy(muted = muted) }
        val m = muted
        appScope.launch { settingsRepo.update { it.copy(voiceMuted = m) } }
    }

    fun toggleModel() {
        val next = if (analyzer.model == PoseModel.ACCURATE) PoseModel.FAST else PoseModel.ACCURATE
        analyzer.model = next
        _state.update { it.copy(model = next) }
    }

    /** Switching cameras breaks continuity of the pose stream, so drop any half-finished rep. */
    fun onCameraChanged() = onTracker {
        tracker.resetTracking()
        lastFrameMs = null
        _state.update { it.copy(frame = null) }
    }

    // Runs on analysisExecutor. Returns the number of reps saved.
    private fun saveCurrentSet(recording: String? = null): Int {
        val reps = tracker.count
        val frames = ArrayList(setFrames); val counts = ArrayList(setCounts)
        setFrames.clear(); setCounts.clear()
        if (reps > 0) setAi.add(SetTrace(type, currentTarget.takeIf { it > 0 } ?: reps, reps, ArrayList(setRepMs), ArrayList(setDepths), deeperIsLower,
            HashMap(setNotes), setTraceFrames, holdVoice.pauses.map { it.reason }, currentRestSec, System.currentTimeMillis()))
        liveRepMs = emptyList()
        setRepMs.clear(); setDepths.clear(); setNotes.clear(); setTraceFrames = 0; repExtreme = null; holdVoice.reset()
        val session = setClock.finish(type, reps, recording, System.currentTimeMillis(), strictness)
            ?.copy(personalRange = _state.value.usesRange, customDepth = customDepth) ?: return 0
        appScope.launch { workouts.add(session) }
        _state.update { it.copy(lastSet = session, review = null) }
        if (reps > 0) review(session, frames, counts)
        return reps
    }

    /**
     * Part 1c: looks for possible missed reps in the set's pose points, off the tracker thread,
     * for at most [SetReview.MAX_MS]. Nothing is shown when nothing is found.
     */
    private fun review(session: WorkoutSession, frames: List<PoseFrame>, counts: List<Long>) {
        val t = session.type
        val th = reviewThresholds(t) ?: return
        if (!SetReview.supports(t) || frames.size < 10) return
        _state.update { it.copy(review = MissedReview(session.id, frames.first().timestampMs)) }
        appScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val started = System.currentTimeMillis()
            val found = SetReview.findMissed(t, frames, counts, th, deadlineMs = started + SetReview.MAX_MS) { System.currentTimeMillis() }
            _state.update { s ->
                if (s.review?.sessionId != session.id) s
                else if (found.isEmpty()) s.copy(review = null)
                else s.copy(review = s.review.copy(candidates = found, working = false, openedAtMs = System.currentTimeMillis()))
            }
        }
    }

    /** The angles the after-set check judges by: this set's depth (the start a little lenient, as the live start is calibrated to you). */
    private fun reviewThresholds(t: ExerciseType): SetReview.Thresholds? {
        val spec = com.tsuyoku.data.RepDepths.specs[t] ?: return null
        val startAngle = spec.start ?: return null
        val start = spec.startAt(depth) ?: return null
        val rangeTarget = if (depth.level != com.tsuyoku.data.DepthLevel.CUSTOM) range?.let { com.tsuyoku.data.PersonalRanges.threshold(t, it, strictness) } else null
        val target = rangeTarget ?: spec.targetAt(depth) ?: when (strictness) {
            // Pull-ups: the top is chin to bar; from the pose points alone, a clearly bent elbow stands in for it.
            Strictness.RELAXED -> 110.0
            Strictness.STANDARD -> 100.0
            Strictness.STRICT -> 90.0
        }
        val lenient = if (startAngle.deeperIsLower) start + 8 else start - 8
        return SetReview.Thresholds(lenient, target, deeperIsLower = spec.target?.deeperIsLower ?: true)
    }

    /** Accept or reject one possible missed rep; once all are decided, the set is updated. */
    fun decideMissed(index: Int, accept: Boolean) {
        val r = _state.value.review ?: return
        val next = r.copy(decided = r.decided + (index to accept))
        _state.update { it.copy(review = next) }
        if (next.allDecided) finishReview(next)
    }

    /** Skip (or the 2-minute limit): undecided candidates are rejected. */
    fun skipReview() {
        val r = _state.value.review ?: return
        finishReview(r.copy(working = false, decided = r.candidates.indices.associateWith { r.decided[it] == true }))
    }

    private fun finishReview(r: MissedReview) {
        _state.update { it.copy(review = null) }
        val n = r.accepted
        if (n <= 0) return
        val last = _state.value.lastSet?.takeIf { it.id == r.sessionId } ?: return
        val updated = last.copy(reps = last.reps + n, estimated = last.estimated + n)
        _state.update { it.copy(lastSet = updated) }
        appScope.launch { workouts.replace(updated) }
    }

    /**
     * Part 1d: add or take away reps from the last set, 1 to 5 in total either way. Edited reps
     * never earn badges or bests ([WorkoutSession.verifiedReps]).
     */
    fun editLastSet(delta: Int) {
        val last = _state.value.lastSet ?: return
        val edited = (last.edited + delta).coerceIn(-MAX_EDIT, MAX_EDIT)
        val reps = (last.reps - last.edited + edited).coerceAtLeast(0)
        if (edited == last.edited) return
        val updated = last.copy(reps = reps, edited = reps - (last.reps - last.edited))
        _state.update { it.copy(lastSet = updated) }
        appScope.launch { workouts.replace(updated) }
    }

    private fun resetCount() {
        tracker.reset()
        lastCount = 0
        framing.reset()
    }

    /**
     * Runs [block] on the tracker thread. Camera and recording callbacks can arrive after the
     * screen is gone and the thread is shut down; those are dropped instead of crashing.
     */
    private fun onTracker(block: () -> Unit): Boolean = try {
        analysisExecutor.execute(block)
        true
    } catch (_: java.util.concurrent.RejectedExecutionException) {
        false
    }

    private val framesReceived = AtomicLong()

    /** Lets the screen detect a camera that stops delivering analysis frames while recording. */
    fun framesReceived(): Long = framesReceived.get()

    fun onRecordingStarted() {
        recordingInProgress = true
        recordingStartedAtMs = System.currentTimeMillis()
        onTracker { setClock.onRecordingStarted(System.currentTimeMillis()) }
    }

    /** Stopping a recording ends the set: it is saved with the video attached. */
    fun onRecordingSaved(fileName: String) {
        val queued = onTracker {
            recordingInProgress = false
            val reps = saveCurrentSet(recording = fileName)
            resetCount()
            _signals.tryEmit(CounterSignal.Saved(reps))
            lastFeedback = "Saved set of $reps with its video. Replay it from History."
            _state.update { it.copy(update = it.update?.copy(count = 0, event = null), lastFeedback = lastFeedback) }
        }
        if (!queued) {
            // The screen was closed while recording: the tracker thread is gone, so save here.
            // recordingInProgress stays true so onCleared's queued save can't save it twice.
            val now = System.currentTimeMillis()
            appScope.launch {
                workouts.add(WorkoutSession(type = type, startedAtMs = recordingStartedAtMs ?: now, endedAtMs = now, reps = lastCount, recording = fileName))
            }
        }
    }

    fun onRecordingFailed(message: String) {
        recordingInProgress = false
        onRecordingMessage(message)
    }

    fun onRecordingMessage(message: String) {
        onTracker {
            lastFeedback = message
            _state.update { it.copy(lastFeedback = message) }
        }
    }

    // Runs on analysisExecutor.
    private fun onFrame(frame: PoseFrame) {
        framesReceived.incrementAndGet()
        updateFps(frame.timestampMs)
        if (paused) return
        val update = tracker.onFrame(frame)
        // Range check: once in position, each rep's deepest point is kept; counts aren't used.
        recorder?.let { rec ->
            val v = update.gauge?.value
            val now = System.currentTimeMillis()
            // Part 1f: at most 2 minutes, counted from getting into position.
            if (update.startProgress == null && calibrationStartMs == null) calibrationStartMs = now
            val since = calibrationStartMs
            if (since != null && now - since > CALIBRATION_MAX_MS) {
                recorder = null
                _state.update { it.copy(calibration = Calibration(rec.extremes.size, timedOut = true), update = update.copy(count = 0, event = null)) }
                return
            }
            if (update.startProgress == null && v != null) when (rec.add(v, frame.timestampMs)) {
                com.tsuyoku.data.RangeRecorder.Result.REP -> {
                    _signals.tryEmit(CounterSignal.Rep(rec.extremes.size))
                    if (!muted) speaker.speak(rec.extremes.size.toString())
                    if (rec.extremes.size >= 3) finishCalibration(rec.extremes.toList())
                    else _state.update { it.copy(calibration = Calibration(rec.extremes.size)) }
                }
                com.tsuyoku.data.RangeRecorder.Result.TOO_FAST -> {
                    if (!muted) speaker.speak("Slower")
                    _state.update { it.copy(calibration = Calibration(rec.extremes.size, tooFast = true)) }
                }
                com.tsuyoku.data.RangeRecorder.Result.NONE -> Unit
            }
            _state.update { it.copy(update = update.copy(count = 0, event = null), frame = frame, fps = fps) }
            return
        }
        lastCount = tracker.count
        // Part 1c: keep the pose points (no image) for the after-set check, up to ~10 minutes.
        if (setFrames.size < MAX_SET_FRAMES) setFrames += frame.copy(sourceTransform = null)
        if (update.event is TrackerEvent.Counted) setCounts += frame.timestampMs
        val note = if (update.startProgress == null) framing.update(FramingNote.check(type, frame), frame.timestampMs) else framing.update(null, frame.timestampMs)
        // NEXT2 3: the compact trace (rep times, each rep's deepest angle, framing notes).
        setTraceFrames++
        note?.let { setNotes[it] = (setNotes[it] ?: 0) + 1 }
        update.gauge?.raw?.let { raw -> val e = repExtreme; repExtreme = if (e == null) raw else if (deeperIsLower != false) minOf(e, raw) else maxOf(e, raw) }
        val counted = update.event as? TrackerEvent.Counted
        if (counted != null && type.measure != com.tsuyoku.data.Measure.SECONDS) {
            setRepMs += counted.repDurationMs
            liveRepMs = ArrayList(setRepMs)
            repExtreme?.let { setDepths += it }
            repExtreme = null
        }
        // NEXT2 9: say why a hold paused (from the tracker's own status), then "Resumed".
        var holdCue = _state.value.holdCue
        if (type.measure == com.tsuyoku.data.Measure.SECONDS && update.startProgress == null) {
            val holding = update.phaseLabel == "HOLD" || update.phaseLabel == "HANG"
            holdVoice.onFrame(frame.timestampMs, holding, update.status.takeIf { !holding })?.let { cue ->
                holdCue = cue.text
                if (cue.speak) speaker.speak(cue.text)
            }
        }
        when (val event = update.event) {
            is TrackerEvent.Counted -> {
                if (!muted) speaker.speak(event.count.toString())
                setClock.onRep(System.currentTimeMillis(), event.repDurationMs)
                lastFeedback = event.message
                _signals.tryEmit(CounterSignal.Rep(event.count))
            }
            is TrackerEvent.Feedback -> {
                lastFeedback = event.message
                if (event.rejected) _signals.tryEmit(CounterSignal.NotCounted)
                if (event.ready) {
                    if (!muted) speaker.speak("Ready")
                    _signals.tryEmit(CounterSignal.Ready)
                }
            }
            null -> Unit
        }
        if (BuildConfig.DEBUG) {
            Log.d(TRACE_TAG, "t=${frame.timestampMs} $type ${frame.model} ${update.trace} fps=${"%.1f".format(fps)}" +
                (update.event?.let { " EVENT=$it" } ?: ""))
        }
        val detected = (tracker as? com.tsuyoku.detect.AutoTracker)?.detected
        _state.update { it.copy(update = update, frame = frame, lastFeedback = lastFeedback, fps = fps, type = detected ?: it.type, detected = detected, framingNote = note, holdCue = holdCue) }
    }

    private fun updateFps(timestampMs: Long) {
        val last = lastFrameMs
        lastFrameMs = timestampMs
        if (last == null || timestampMs <= last) return
        val instant = 1000.0 / (timestampMs - last)
        fps = if (fps == 0.0) instant else fps * 0.9 + instant * 0.1
    }

    // Part 3: the local AI never runs while the camera is open, and its memory is freed now.
    init {
        com.tsuyoku.trainer.AiCoach.cameraOpened()
        app.appContainer.setAi.cameraOpened()
        viewModelScope.launch { runCatching { app.appContainer.ai.release() } }
    }

    override fun onCleared() {
        com.tsuyoku.trainer.AiCoach.cameraClosed()
        // Leaving the screen saves the set; queued before shutdown so it runs after pending frames.
        // While recording, the recording's finish callback saves it instead, with the video.
        onTracker { if (!recordingInProgress) saveCurrentSet(); setAi.cameraClosed() }
        analyzer.close()
        analysisExecutor.shutdown()
        speaker.shutdown()
    }

    /** When the range check saw you in position (its 2-minute clock starts there). Tracker thread only. */
    private var calibrationStartMs: Long? = null

    companion object {
        const val TRACE_TAG = "ExerciseTrace"
        /** Fast movements get the fast pose model: more frames a second, so quick reps aren't missed (Part 1a). */
        val FAST_MOVES = setOf(ExerciseType.JUMPING_JACK, ExerciseType.HIGH_KNEES)
        /** Most reps added or taken away after a set (Part 1d). */
        const val MAX_EDIT = 5
        /** About 10 minutes at 30 frames a second. */
        const val MAX_SET_FRAMES = 18_000

        fun factory(type: ExerciseType, auto: Boolean = false): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ExerciseViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!, type, auto)
            }
        }
    }
}
