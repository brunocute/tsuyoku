package com.tsuyoku.exercise

import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.view.TransformExperimental
import androidx.camera.view.transform.ImageProxyTransformFactory
import androidx.camera.view.transform.OutputTransform
import com.google.mlkit.vision.common.InputImage
import com.tsuyoku.pushup.Keypoint
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseDetector
import com.google.mlkit.vision.pose.accurate.AccuratePoseDetectorOptions
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import java.io.Closeable
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException

enum class PoseModel { ACCURATE, FAST }

/** One analysed camera frame. Coordinates are in the upright (rotation-corrected) image. */
data class PoseFrame(
    val imageWidth: Int,
    val imageHeight: Int,
    val keypoints: Map<Int, Keypoint>,
    val timestampMs: Long,
    val model: PoseModel,
    /** Maps upright-image coordinates for this frame; combine with the PreviewView's transform. */
    val sourceTransform: OutputTransform?,
)

/**
 * CameraX analyzer that runs ML Kit pose detection (bundled models, on-device) and reports
 * each frame's landmarks on [executor]. With KEEP_ONLY_LATEST backpressure, the next frame
 * isn't delivered until this one is closed, so frames are processed strictly one at a time,
 * which also makes it safe to swap detectors at the start of [analyze].
 */
@OptIn(TransformExperimental::class)
class PoseAnalyzer(
    executor: Executor,
    private val onFrame: (PoseFrame) -> Unit,
) : ImageAnalysis.Analyzer, Closeable {

    /** Drops callbacks that arrive after the executor was shut down instead of crashing. */
    private val executor = Executor { task ->
        try {
            executor.execute(task)
        } catch (_: RejectedExecutionException) {
        }
    }

    /** Model to use; takes effect on the next frame. */
    @Volatile
    var model: PoseModel = PoseModel.ACCURATE

    @Volatile
    private var closed = false
    private var detector: PoseDetector? = null
    private var detectorModel: PoseModel? = null

    // ML Kit returns landmarks in the rotated (upright) full image, so: rotation yes, crop no.
    private val transformFactory = ImageProxyTransformFactory().apply {
        isUsingRotationDegrees = true
        isUsingCropRect = false
    }

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (closed || mediaImage == null) {
            imageProxy.close()
            return
        }

        val wanted = model
        val activeDetector = detector?.takeIf { detectorModel == wanted } ?: createDetector(wanted)

        val rotation = imageProxy.imageInfo.rotationDegrees
        val uprightWidth = if (rotation % 180 == 0) imageProxy.width else imageProxy.height
        val uprightHeight = if (rotation % 180 == 0) imageProxy.height else imageProxy.width
        val timestampMs = imageProxy.imageInfo.timestamp / 1_000_000L
        val sourceTransform = runCatching { transformFactory.getOutputTransform(imageProxy) }.getOrNull()

        activeDetector.process(InputImage.fromMediaImage(mediaImage, rotation))
            .addOnCompleteListener(executor) { task ->
                try {
                    if (task.isSuccessful && !closed) {
                        onFrame(
                            PoseFrame(
                                uprightWidth, uprightHeight, task.result.toKeypoints(),
                                timestampMs, wanted, sourceTransform,
                            )
                        )
                    } else if (!task.isSuccessful) {
                        Log.w(TAG, "Pose detection failed", task.exception)
                    }
                } finally {
                    imageProxy.close()
                }
            }
    }

    private fun createDetector(model: PoseModel): PoseDetector {
        detector?.close()
        val created = when (model) {
            PoseModel.ACCURATE -> PoseDetection.getClient(
                AccuratePoseDetectorOptions.Builder()
                    .setDetectorMode(AccuratePoseDetectorOptions.STREAM_MODE)
                    .build()
            )
            PoseModel.FAST -> PoseDetection.getClient(
                PoseDetectorOptions.Builder()
                    .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
                    .build()
            )
        }
        detector = created
        detectorModel = model
        return created
    }

    override fun close() {
        closed = true
        executor.execute { detector?.close() }
    }

    private fun Pose.toKeypoints(): Map<Int, Keypoint> =
        allPoseLandmarks.associate { lm ->
            lm.landmarkType to Keypoint(lm.position.x, lm.position.y, lm.inFrameLikelihood, lm.position3D.z)
        }

    private companion object {
        const val TAG = "PoseAnalyzer"
    }
}
