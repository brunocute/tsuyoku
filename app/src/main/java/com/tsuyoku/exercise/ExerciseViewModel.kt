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
import com.tsuyoku.data.WorkoutSession
import com.tsuyoku.muscleup.MuscleUpTracker
import com.tsuyoku.pullup.PullUpTracker
import com.tsuyoku.pushup.PushUpTracker
import kotlinx.coroutines.flow.MutableStateFlow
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
    val update: TrackerUpdate? = null,
    val frame: PoseFrame? = null,
    val lastFeedback: String? = null,
    val fps: Double = 0.0,
    val muted: Boolean = false,
    val model: PoseModel = PoseModel.ACCURATE,
) {
    val count: Int get() = update?.count ?: 0
}

fun trackerFor(type: ExerciseType): ExerciseTracker = when (type) {
    ExerciseType.PUSH_UP -> PushUpTracker()
    ExerciseType.PULL_UP -> PullUpTracker()
    ExerciseType.MUSCLE_UP -> MuscleUpTracker()
}

/**
 * Shared camera-counter logic for every exercise: pose analysis, the exercise's tracker,
 * spoken counts, and saving sets to history.
 */
class ExerciseViewModel(app: Application, val type: ExerciseType) : AndroidViewModel(app) {

    /** Single thread that owns the tracker: camera frames, ML Kit results and user actions. */
    val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private val tracker = trackerFor(type)
    private val speaker = RepSpeaker(app)
    private val workouts = app.appContainer.workouts
    private val appScope = app.appContainer.appScope

    @Volatile
    private var muted = false
    private var lastFrameMs: Long? = null
    private var fps = 0.0
    private var lastFeedback: String? = null

    /** Wall-clock start of the set in progress: when its first rep began. */
    private var setStartedAtMs: Long? = null

    private val _state = MutableStateFlow(ExerciseUiState(type, tracker.setupHint, tracker.betaNote))
    val state: StateFlow<ExerciseUiState> = _state.asStateFlow()

    val analyzer = PoseAnalyzer(analysisExecutor, ::onFrame)

    /** Saves the current set (if it has any reps) to history and starts a fresh one. */
    fun newSet() = analysisExecutor.execute {
        val saved = saveCurrentSet()
        tracker.reset()
        lastFeedback = if (saved > 0) "Saved set of $saved" else null
        _state.update { it.copy(update = it.update?.copy(count = 0), lastFeedback = lastFeedback) }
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
        tracker.resetTracking()
        lastFrameMs = null
        _state.update { it.copy(frame = null) }
    }

    // Runs on analysisExecutor. Returns the number of reps saved.
    private fun saveCurrentSet(recording: String? = null): Int {
        val reps = tracker.count
        val start = setStartedAtMs
        setStartedAtMs = null
        if (reps <= 0 && recording == null) return 0
        val now = System.currentTimeMillis()
        val session = WorkoutSession(
            type = type,
            startedAtMs = start ?: now,
            endedAtMs = now,
            reps = reps,
            recording = recording,
        )
        appScope.launch { workouts.add(session) }
        return reps
    }

    private val framesReceived = AtomicLong()

    /** Lets the screen detect a camera that stops delivering analysis frames while recording. */
    fun framesReceived(): Long = framesReceived.get()

    fun onRecordingStarted() = analysisExecutor.execute {
        if (setStartedAtMs == null) setStartedAtMs = System.currentTimeMillis()
    }

    /** Stopping a recording ends the set: it is saved with the video attached. */
    fun onRecordingSaved(fileName: String) = analysisExecutor.execute {
        val reps = saveCurrentSet(recording = fileName)
        tracker.reset()
        lastFeedback = "Saved set of $reps with recording, replay it from History"
        _state.update { it.copy(update = it.update?.copy(count = 0), lastFeedback = lastFeedback) }
    }

    fun onRecordingMessage(message: String) = analysisExecutor.execute {
        lastFeedback = message
        _state.update { it.copy(lastFeedback = message) }
    }

    // Runs on analysisExecutor.
    private fun onFrame(frame: PoseFrame) {
        framesReceived.incrementAndGet()
        updateFps(frame.timestampMs)
        val update = tracker.onFrame(frame)
        when (val event = update.event) {
            is TrackerEvent.Counted -> {
                if (!muted) speaker.speak(event.count.toString())
                if (setStartedAtMs == null) setStartedAtMs = System.currentTimeMillis()
                lastFeedback = event.message
            }
            is TrackerEvent.Feedback -> lastFeedback = event.message
            null -> Unit
        }
        if (BuildConfig.DEBUG) {
            Log.d(TRACE_TAG, "t=${frame.timestampMs} $type ${frame.model} ${update.trace} fps=${"%.1f".format(fps)}" +
                (update.event?.let { " EVENT=$it" } ?: ""))
        }
        _state.update { it.copy(update = update, frame = frame, lastFeedback = lastFeedback, fps = fps) }
    }

    private fun updateFps(timestampMs: Long) {
        val last = lastFrameMs
        lastFrameMs = timestampMs
        if (last == null || timestampMs <= last) return
        val instant = 1000.0 / (timestampMs - last)
        fps = if (fps == 0.0) instant else fps * 0.9 + instant * 0.1
    }

    override fun onCleared() {
        // Leaving the screen saves the set; queued before shutdown so it runs after pending frames.
        analysisExecutor.execute { saveCurrentSet() }
        analyzer.close()
        analysisExecutor.shutdown()
        speaker.shutdown()
    }

    companion object {
        const val TRACE_TAG = "ExerciseTrace"

        fun factory(type: ExerciseType): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ExerciseViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!, type)
            }
        }
    }
}
