package com.tsuyoku.exercise

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Recording
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.video.AudioConfig
import androidx.core.content.ContextCompat
import com.tsuyoku.data.ExerciseType
import java.io.File

/** Recordings live in app-private storage only: not in the gallery, not backed up. */
object RecordingFiles {
    fun dir(context: Context) = File(context.filesDir, "recordings").apply { mkdirs() }
    fun file(context: Context, name: String) = File(dir(context), name)
    fun newFile(context: Context, type: ExerciseType) =
        File(dir(context), "${type.name.lowercase()}-${System.currentTimeMillis()}.mp4")
}

/**
 * Records the camera while the exercise tracker keeps counting, when the phone allows it.
 *
 * Not every camera can stream preview + analysis + video at once. We first try all three; if
 * binding fails we fall back to preview + video only (counting pauses, and the screen says
 * so). Analysis-only is restored when recording stops.
 */
class SetRecorder(private val context: Context, private val controller: LifecycleCameraController) {

    sealed interface StartOutcome {
        data class Started(val tracking: Boolean) : StartOutcome
        data class Unsupported(val message: String) : StartOutcome
    }

    sealed interface Finished {
        data class Saved(val fileName: String, val durationMs: Long) : Finished
        data class Failed(val message: String) : Finished
    }

    private var recording: Recording? = null
    val isRecording get() = recording != null

    init {
        // 720p keeps files small (roughly 5 MB per minute) and is plenty for form review.
        controller.videoCaptureQualitySelector =
            QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))
    }

    // Audio is disabled, so no RECORD_AUDIO permission is needed.
    @SuppressLint("MissingPermission")
    fun start(type: ExerciseType, onFinished: (Finished) -> Unit): StartOutcome {
        if (recording != null) return StartOutcome.Started(controller.isImageAnalysisEnabled)
        var tracking = enable(CameraController.IMAGE_ANALYSIS or CameraController.VIDEO_CAPTURE)
        if (!tracking || !controller.isVideoCaptureEnabled) {
            tracking = false
            if (!enable(CameraController.VIDEO_CAPTURE) || !controller.isVideoCaptureEnabled) {
                restoreAnalysisOnly()
                return StartOutcome.Unsupported("This camera can't record video here.")
            }
        }

        val file = RecordingFiles.newFile(context, type)
        return try {
            recording = controller.startRecording(
                FileOutputOptions.Builder(file).build(),
                AudioConfig.AUDIO_DISABLED,
                ContextCompat.getMainExecutor(context),
            ) { event ->
                if (event is VideoRecordEvent.Finalize) {
                    recording = null
                    restoreAnalysisOnly()
                    val usable = file.exists() && file.length() > 0
                    if (event.hasError() && !usable) {
                        file.delete()
                        onFinished(Finished.Failed("Recording failed (error ${event.error})."))
                    } else {
                        onFinished(Finished.Saved(file.name, event.recordingStats.recordedDurationNanos / 1_000_000))
                    }
                }
            }
            StartOutcome.Started(tracking)
        } catch (e: Exception) {
            Log.w(TAG, "startRecording failed", e)
            restoreAnalysisOnly()
            StartOutcome.Unsupported("Couldn't start recording: ${e.message}")
        }
    }

    fun stop() {
        recording?.stop()
    }

    private fun enable(useCases: Int): Boolean = try {
        controller.setEnabledUseCases(useCases)
        true
    } catch (e: Exception) {
        Log.w(TAG, "Use case combination $useCases not supported", e)
        false
    }

    private fun restoreAnalysisOnly() {
        enable(CameraController.IMAGE_ANALYSIS)
    }

    private companion object {
        const val TAG = "SetRecorder"
    }
}
