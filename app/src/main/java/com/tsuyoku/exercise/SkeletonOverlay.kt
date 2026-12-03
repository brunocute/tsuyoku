package com.tsuyoku.exercise

import androidx.annotation.OptIn
import androidx.camera.view.TransformExperimental
import androidx.camera.view.transform.CoordinateTransform
import androidx.camera.view.transform.OutputTransform
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.pose.PoseLandmark as L
import com.tsuyoku.pushup.Keypoint
import kotlin.math.max

private val POSE_CONNECTIONS = listOf(
    // Face
    L.NOSE to L.LEFT_EYE_INNER, L.LEFT_EYE_INNER to L.LEFT_EYE, L.LEFT_EYE to L.LEFT_EYE_OUTER,
    L.LEFT_EYE_OUTER to L.LEFT_EAR, L.NOSE to L.RIGHT_EYE_INNER, L.RIGHT_EYE_INNER to L.RIGHT_EYE,
    L.RIGHT_EYE to L.RIGHT_EYE_OUTER, L.RIGHT_EYE_OUTER to L.RIGHT_EAR, L.LEFT_MOUTH to L.RIGHT_MOUTH,
    // Torso
    L.LEFT_SHOULDER to L.RIGHT_SHOULDER, L.LEFT_SHOULDER to L.LEFT_HIP,
    L.RIGHT_SHOULDER to L.RIGHT_HIP, L.LEFT_HIP to L.RIGHT_HIP,
    // Arms and hands
    L.LEFT_SHOULDER to L.LEFT_ELBOW, L.LEFT_ELBOW to L.LEFT_WRIST,
    L.RIGHT_SHOULDER to L.RIGHT_ELBOW, L.RIGHT_ELBOW to L.RIGHT_WRIST,
    L.LEFT_WRIST to L.LEFT_PINKY, L.LEFT_WRIST to L.LEFT_INDEX, L.LEFT_WRIST to L.LEFT_THUMB,
    L.LEFT_PINKY to L.LEFT_INDEX, L.RIGHT_WRIST to L.RIGHT_PINKY, L.RIGHT_WRIST to L.RIGHT_INDEX,
    L.RIGHT_WRIST to L.RIGHT_THUMB, L.RIGHT_PINKY to L.RIGHT_INDEX,
    // Legs and feet
    L.LEFT_HIP to L.LEFT_KNEE, L.LEFT_KNEE to L.LEFT_ANKLE,
    L.RIGHT_HIP to L.RIGHT_KNEE, L.RIGHT_KNEE to L.RIGHT_ANKLE,
    L.LEFT_ANKLE to L.LEFT_HEEL, L.LEFT_HEEL to L.LEFT_FOOT_INDEX, L.LEFT_ANKLE to L.LEFT_FOOT_INDEX,
    L.RIGHT_ANKLE to L.RIGHT_HEEL, L.RIGHT_HEEL to L.RIGHT_FOOT_INDEX, L.RIGHT_ANKLE to L.RIGHT_FOOT_INDEX,
)

private const val MIN_DRAW_LIKELIHOOD = 0.3f

/** Colour language for phases: green = start/top position, orange = target/bottom, yellow = in between. */
enum class Tone(val color: Color) {
    NEUTRAL(Color.White),
    START(Color(0xFF4ADE80)),
    TARGET(Color(0xFFFB923C)),
    BETWEEN(Color(0xFFFACC15)),
}

/** Joints the current exercise cares about, drawn thick, with an optional value label. */
data class Highlight(
    val chains: List<List<Int>>,
    val tone: Tone,
    val label: String? = null,
    val labelAt: Int? = null,
)

/**
 * Draws the detected skeleton over the camera preview, plus the exercise's [highlight].
 *
 * Landmarks are mapped with CameraX's [CoordinateTransform] between the analysis frame and the
 * PreviewView ([previewTransform]), which accounts for cropping, rotation and front-camera
 * mirroring exactly. The overlay must exactly cover the PreviewView. If the preview transform
 * isn't available yet, it falls back to assuming FILL_CENTER with matching aspect ratios.
 */
@OptIn(TransformExperimental::class)
@Composable
fun SkeletonOverlay(
    frame: PoseFrame?,
    highlight: Highlight?,
    mirrored: Boolean,
    previewTransform: () -> OutputTransform?,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    Canvas(modifier) {
        if (frame == null || frame.keypoints.isEmpty() || frame.imageWidth == 0 || frame.imageHeight == 0) {
            return@Canvas
        }

        val source = frame.sourceTransform
        val target = previewTransform()
        val exact = if (source != null && target != null) CoordinateTransform(source, target) else null
        val scale = max(size.width / frame.imageWidth, size.height / frame.imageHeight)
        val offsetX = (size.width - frame.imageWidth * scale) / 2f
        val offsetY = (size.height - frame.imageHeight * scale) / 2f
        val point = FloatArray(2)
        fun toView(k: Keypoint): Offset {
            if (exact != null) {
                point[0] = k.x
                point[1] = k.y
                exact.mapPoints(point)
                return Offset(point[0], point[1])
            }
            val x = k.x * scale + offsetX
            return Offset(if (mirrored) size.width - x else x, k.y * scale + offsetY)
        }

        val points = frame.keypoints
        for ((a, b) in POSE_CONNECTIONS) {
            val pa = points[a] ?: continue
            val pb = points[b] ?: continue
            val likelihood = minOf(pa.likelihood, pb.likelihood)
            if (likelihood < MIN_DRAW_LIKELIHOOD) continue
            drawLine(
                color = Color.White.copy(alpha = 0.35f + 0.5f * likelihood),
                start = toView(pa),
                end = toView(pb),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        for (p in points.values) {
            if (p.likelihood < MIN_DRAW_LIKELIHOOD) continue
            drawCircle(Color.White.copy(alpha = 0.4f + 0.6f * p.likelihood), radius = 4.dp.toPx(), center = toView(p))
        }

        if (highlight == null) return@Canvas
        val color = highlight.tone.color
        for (chain in highlight.chains) {
            val joints = chain.mapNotNull { points[it]?.let(::toView) }
            if (joints.size != chain.size) continue
            joints.zipWithNext { a, b -> drawLine(color, a, b, strokeWidth = 8.dp.toPx(), cap = StrokeCap.Round) }
            joints.forEach { drawCircle(color, radius = 7.dp.toPx(), center = it) }
        }

        val label = highlight.label ?: return@Canvas
        val anchor = highlight.labelAt?.let { points[it] }?.let(::toView) ?: return@Canvas
        val layout = textMeasurer.measure(label, TextStyle(color = Color.Black, fontSize = 20.sp, fontWeight = FontWeight.Bold))
        val pad = 6.dp.toPx()
        val boxW = layout.size.width + 2 * pad
        val boxH = layout.size.height + 2 * pad
        val topLeft = Offset(
            (anchor.x + 14.dp.toPx()).coerceIn(0f, max(0f, size.width - boxW)),
            (anchor.y - boxH - 10.dp.toPx()).coerceIn(0f, max(0f, size.height - boxH)),
        )
        drawRoundRect(color = color, topLeft = topLeft, size = Size(boxW, boxH), cornerRadius = CornerRadius(pad, pad))
        drawText(layout, topLeft = topLeft + Offset(pad, pad))
    }
}
