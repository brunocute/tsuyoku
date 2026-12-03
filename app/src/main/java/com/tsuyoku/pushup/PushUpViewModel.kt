package com.tsuyoku.pushup

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import com.tsuyoku.BuildConfig
import com.tsuyoku.appContainer
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.WorkoutSession
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.roundToInt

data class PushUpUiState(
    val count: Int = 0,
    val phase: RepPhase = RepPhase.WAITING_FOR_TOP,
    val rawAngleDeg: Double? = null,
    val smoothedAngleDeg: Double? = null,
    val repBottomDeg: Double? = null,
    val side: BodySide? = null,
    val torsoTiltDeg: Double? = null,
    val bodyHorizontal: Boolean? = null,
    val status: String = "Starting camera…",
    val lastFeedback: String? = null,
    val fps: Double = 0.0,
    val frame: PoseFrame? = null,
    val muted: Boolean = false,
    val model: PoseModel = PoseModel.ACCURATE,
    val upThresholdDeg: Double,
    val downThresholdDeg: Double,
)

class PushUpViewModel(app: Application) : AndroidViewModel(app) {

    private val config = PushUpConfig()

    /** Single thread that owns the counter: camera frames, ML Kit results and user actions. */
    val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private val counter = PushUpCounter(config)
    private val extractor = PushUpFeatureExtractor()
    private val postureGate = PostureGate()
    private val speaker = RepSpeaker(app)

    /** When true, an arm angle only counts if the torso is roughly horizontal (push-up position). */
    private val requireHorizontalBody = true

    @Volatile
    private var muted = false
    private var lastFrameMs: Long? = null
    private var fps = 0.0
    private var lastFeedback: String? = null

    private val _state = MutableStateFlow(
        PushUpUiState(upThresholdDeg = config.upThresholdDeg, downThresholdDeg = config.downThresholdDeg)
    )
    val state: StateFlow<PushUpUiState> = _state.asStateFlow()

    val analyzer = PoseAnalyzer(analysisExecutor, ::onFrame)

    private val workouts = app.appContainer.workouts
    private val appScope = app.appContainer.appScope

    /** Wall-clock start of the set in progress: when the first counted rep began. */
    private var setStartedAtMs: Long? = null

    /** Saves the current set (if it has any reps) to history and starts a fresh one. */
    fun newSet() = analysisExecutor.execute {
        val saved = saveCurrentSet()
        counter.reset()
        extractor.reset()
        postureGate.reset()
        lastFeedback = if (saved > 0) "Saved set of $saved" else null
        _state.update { it.copy(count = 0, phase = counter.phase, lastFeedback = lastFeedback, repBottomDeg = null) }
    }

    // Runs on analysisExecutor. Returns the number of reps saved.
    private fun saveCurrentSet(): Int {
        val reps = counter.count
        val start = setStartedAtMs
        setStartedAtMs = null
        if (reps <= 0 || start == null) return 0
        val session = WorkoutSession(
            type = ExerciseType.PUSH_UP,
            startedAtMs = start,
            endedAtMs = System.currentTimeMillis(),
            reps = reps,
        )
        appScope.launch { workouts.add(session) }
        return reps
    }

    fun toggleMute() {
        muted = !muted
        _state.update { it.copy(muted = muted) }
    }

    fun toggleModel() {
        val next = if (analyzer.model == PoseModel.ACCURATE) PoseModel.FAST else PoseModel.ACCURATE
        analyzer.model = next
        _state.update { it.copy(model = next) }
    }

    /** Switching cameras breaks continuity of the pose stream, so drop any half-finished rep. */
    fun onCameraChanged() = analysisExecutor.execute {
        counter.resetTracking()
        extractor.reset()
        postureGate.reset()
        lastFrameMs = null
        _state.update { it.copy(frame = null, phase = counter.phase) }
    }

    // Runs on analysisExecutor.
    private fun onFrame(frame: PoseFrame) {
        updateFps(frame.timestampMs)

        val features = extractor.extract(frame.keypoints)
        val inPosition = postureGate.update(features.bodyHorizontal, frame.timestampMs)
        val postureOk = !requireHorizontalBody || inPosition
        val angle = features.arm?.elbowAngleDeg?.takeIf { postureOk }

        val event = counter.update(angle, frame.timestampMs)
        if (BuildConfig.DEBUG) trace(frame, features, event)
        when (event) {
            is RepEvent.Counted -> {
                if (!muted) speaker.speak(event.count.toString())
                if (setStartedAtMs == null) setStartedAtMs = System.currentTimeMillis() - event.durationMs
                lastFeedback = "Rep ${event.count} · bottom ${event.bottomAngleDeg.roundToInt()}°"
            }
            is RepEvent.TooShallow -> lastFeedback =
                "Not counted: reached ${event.bottomAngleDeg.roundToInt()}°, go below ${config.downThresholdDeg.roundToInt()}°"
            RepEvent.TrackingLost -> lastFeedback = "Tracking lost, rep in progress discarded"
            null -> Unit
        }

        _state.update {
            it.copy(
                count = counter.count,
                phase = counter.phase,
                rawAngleDeg = features.arm?.elbowAngleDeg,
                smoothedAngleDeg = counter.smoothedAngleDeg,
                repBottomDeg = counter.currentRepBottomDeg,
                side = features.arm?.side,
                torsoTiltDeg = features.torsoTiltDeg,
                bodyHorizontal = features.bodyHorizontal,
                status = statusFor(frame, features),
                lastFeedback = lastFeedback,
                fps = fps,
                frame = frame,
            )
        }
    }

    private fun statusFor(frame: PoseFrame, features: FrameFeatures): String = when {
        frame.keypoints.isEmpty() -> "No person detected"
        features.arm == null -> "Turn side-on so your near arm is visible"
        requireHorizontalBody && !postureGate.inPosition && features.bodyHorizontal == null ->
            "Move back so your hips are in view"
        requireHorizontalBody && !postureGate.inPosition -> "Get into push-up position"
        counter.phase == RepPhase.WAITING_FOR_TOP -> "Lock out your arms to start"
        counter.phase == RepPhase.DOWN -> "Good depth, push up"
        else -> "Go down"
    }

    /** One line per frame for tuning: `adb logcat -s PushUpTrace`. */
    private fun trace(frame: PoseFrame, features: FrameFeatures, event: RepEvent?) {
        fun Double?.f() = this?.let { "%.0f".format(it) } ?: "-"
        fun sideInfo(side: BodySide): String {
            val joints = listOf(Landmarks.shoulder(side), Landmarks.elbow(side), Landmarks.wrist(side))
                .mapNotNull { frame.keypoints[it] }
            if (joints.size < 3) return "-"
            val lk = joints.minOf { it.likelihood }
            val z = joints.map { it.z.toDouble() }.average()
            val angle = angleDegrees(joints[0], joints[1], joints[2])
            return "lk=%.2f z=%.0f a=%s".format(lk, z, angle.f())
        }
        Log.d(
            TRACE_TAG,
            "t=${frame.timestampMs} ${frame.model} ${frame.imageWidth}x${frame.imageHeight} " +
                "side=${features.arm?.side ?: "-"} raw=${features.arm?.elbowAngleDeg.f()} " +
                "smooth=${counter.smoothedAngleDeg.f()} phase=${counter.phase} n=${counter.count} " +
                "tilt=${features.torsoTiltDeg.f()} horiz=${features.bodyHorizontal} gate=${postureGate.inPosition} " +
                "L[${sideInfo(BodySide.LEFT)}] R[${sideInfo(BodySide.RIGHT)}] " +
                "fps=${"%.1f".format(fps)}" + (event?.let { " EVENT=$it" } ?: ""),
        )
    }

    private fun updateFps(timestampMs: Long) {
        val last = lastFrameMs
        lastFrameMs = timestampMs
        if (last == null || timestampMs <= last) return
        val instant = 1000.0 / (timestampMs - last)
        fps = if (fps == 0.0) instant else fps * 0.9 + instant * 0.1
    }

    private companion object {
        const val TRACE_TAG = "PushUpTrace"
    }

    override fun onCleared() {
        // Leaving the screen saves the set; queued before shutdown so it runs after pending frames.
        analysisExecutor.execute { saveCurrentSet() }
        analyzer.close()
        analysisExecutor.shutdown()
        speaker.shutdown()
    }
}
