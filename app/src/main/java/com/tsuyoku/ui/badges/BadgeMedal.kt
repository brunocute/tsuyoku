package com.tsuyoku.ui.badges

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tsuyoku.data.BadgeKind
import com.tsuyoku.data.BadgeTier
import com.tsuyoku.ui.components.LogoPaths

/** Medal colours: metal rim light and dark, in the app's palette. */
internal object MedalColors {
    val Lime = Color(0xFFD4FF4F)
    val Royal = Color(0xFF2F27E0)
    val Ink = Color(0xFF12103A)
    val Sky = Color(0xFF3D7BFF)
    val Mint = Color(0xFF39F29A)
    fun rim(t: BadgeTier): Pair<Color, Color> = when (t) {
        BadgeTier.BRONZE -> Color(0xFFF0B07A) to Color(0xFF9A5528)
        BadgeTier.SILVER -> Color(0xFFF4F6FF) to Color(0xFF8E97C2)
        BadgeTier.GOLD -> Color(0xFFFFE98F) to Color(0xFFC7951A)
    }
}

/**
 * Original medal art (item 12), drawn in a 100 x 120 box: a ribbon in royal blue with a lime
 * stripe, a metal rim (bronze, silver or gold), an ink face and a lime line glyph for the kind of
 * badge. Locked medals are frosted glass with a lock (or a question mark for secrets).
 * [sweep] 0..1 runs a light band across the face; [spin] (degrees) turns it like a coin.
 */
@Composable
fun BadgeMedal(kind: BadgeKind, tier: BadgeTier, earned: Boolean, modifier: Modifier = Modifier, size: Dp = 64.dp, secret: Boolean = false, sweep: Float = -1f) {
    val logo = remember { LogoPaths.path(LogoPaths.FULL) }
    Canvas(modifier.size(size, size * 1.2f)) { drawMedal(kind, tier, earned, secret, sweep, logo) }
}

internal fun DrawScope.drawMedal(kind: BadgeKind, tier: BadgeTier, earned: Boolean, secret: Boolean, sweep: Float, logo: Path, unit: Float = size.width / 100f) {
    val s = unit
    withTransform({ scale(s, s, pivot = Offset.Zero) }) {
        val glass = Color.White.copy(alpha = 0.16f)
        // Ribbon: two straps meeting behind the disc.
        val left = Path().apply { moveTo(28f, 0f); lineTo(46f, 0f); lineTo(58f, 52f); lineTo(40f, 52f); close() }
        val right = Path().apply { moveTo(72f, 0f); lineTo(54f, 0f); lineTo(42f, 52f); lineTo(60f, 52f); close() }
        if (earned) {
            drawPath(left, MedalColors.Royal); drawPath(right, Color(0xFF241DB0))
            drawLine(MedalColors.Lime, Offset(37f, 0f), Offset(49f, 52f), 3f)
            drawLine(MedalColors.Lime, Offset(63f, 0f), Offset(51f, 52f), 3f)
        } else {
            drawPath(left, glass); drawPath(right, Color.White.copy(alpha = 0.1f))
        }
        val c = Offset(50f, 72f)
        if (earned) {
            val (light, dark) = MedalColors.rim(tier)
            drawCircle(Brush.linearGradient(listOf(light, dark, light), start = Offset(18f, 40f), end = Offset(82f, 104f)), 34f, c)
            drawCircle(dark.copy(alpha = 0.6f), 34f, c, style = Stroke(1.5f))
            drawCircle(MedalColors.Ink, 26f, c)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent), center = Offset(42f, 62f), radius = 26f), 26f, c)
            glyph(kind, MedalColors.Lime, logo)
            // The light sweep: a soft diagonal band across the face.
            if (sweep in 0f..1f) {
                val face = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, 34f)) }
                clipPath(face) {
                    val x = -40f + sweep * 180f
                    drawRect(
                        Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent), start = Offset(x - 14f, 40f), end = Offset(x + 14f, 30f)),
                        topLeft = Offset(0f, 30f), size = Size(100f, 90f),
                    )
                }
            }
        } else {
            drawCircle(glass, 34f, c)
            drawCircle(Color.White.copy(alpha = 0.28f), 34f, c, style = Stroke(1.5f))
            drawCircle(Color.White.copy(alpha = 0.06f), 26f, c)
            if (secret) question(Color.White.copy(alpha = 0.7f)) else lock(Color.White.copy(alpha = 0.7f))
        }
    }
}

private fun DrawScope.line(p: Path, c: Color, w: Float = 4f) = drawPath(p, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))

/** The lime line glyph on the face, centred on (50, 72), about 28 units across. */
private fun DrawScope.glyph(kind: BadgeKind, c: Color, logo: Path) {
    when (kind) {
        BadgeKind.FIRST -> line(Path().apply { // a five-point star
            for (i in 0 until 10) {
                val a = Math.toRadians(-90.0 + i * 36.0)
                val r = if (i % 2 == 0) 14.0 else 6.0
                val x = (50 + r * kotlin.math.cos(a)).toFloat(); val y = (73 + r * kotlin.math.sin(a)).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }, c, 3.2f)
        BadgeKind.REPS -> withTransform({ translate(50f - 101f * 0.17f, 72f - 98f * 0.17f); scale(0.17f, 0.17f, pivot = Offset.Zero) }) {
            drawPath(logo, c, style = Stroke(20f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        BadgeKind.HOLD -> line(Path().apply { // hourglass
            moveTo(40f, 58f); lineTo(60f, 58f); lineTo(42f, 86f); lineTo(58f, 86f); close()
        }, c, 3.4f)
        BadgeKind.DISTANCE -> {
            line(Path().apply { moveTo(37f, 84f); cubicTo(44f, 62f, 56f, 86f, 63f, 62f) }, c, 3.6f)
            drawCircle(c, 4f, Offset(63f, 61f))
            drawCircle(c, 2.6f, Offset(37f, 84f))
        }
        BadgeKind.STREAK -> line(Path().apply { // a flame
            moveTo(50f, 56f); cubicTo(62f, 66f, 64f, 76f, 58f, 84f); cubicTo(54f, 89f, 46f, 89f, 42f, 84f)
            cubicTo(37f, 77f, 41f, 70f, 46f, 66f); cubicTo(46f, 72f, 49f, 74f, 51f, 73f); cubicTo(53f, 68f, 52f, 62f, 50f, 56f)
        }, c, 3.2f)
        BadgeKind.WATER -> line(Path().apply { moveTo(50f, 56f); cubicTo(50f, 56f, 39f, 69f, 39f, 76f); cubicTo(39f, 92f, 61f, 92f, 61f, 76f); cubicTo(61f, 69f, 50f, 56f, 50f, 56f) }, c, 3.4f)
        BadgeKind.TIME -> { // the sun on the horizon
            line(Path().apply { moveTo(36f, 82f); lineTo(64f, 82f) }, c, 3.4f)
            line(Path().apply { moveTo(41f, 82f); cubicTo(41f, 70f, 59f, 70f, 59f, 82f) }, c, 3.4f)
            for (a in listOf(-150.0, -120.0, -90.0, -60.0, -30.0)) {
                val r = Math.toRadians(a)
                drawLine(c, Offset((50 + 13 * kotlin.math.cos(r)).toFloat(), (80 + 13 * kotlin.math.sin(r)).toFloat()),
                    Offset((50 + 18 * kotlin.math.cos(r)).toFloat(), (80 + 18 * kotlin.math.sin(r)).toFloat()), 3f, StrokeCap.Round)
            }
        }
        BadgeKind.SECRET -> line(Path().apply { // a four-point sparkle
            moveTo(50f, 56f); quadraticTo(52f, 70f, 66f, 72f); quadraticTo(52f, 74f, 50f, 88f); quadraticTo(48f, 74f, 34f, 72f); quadraticTo(48f, 70f, 50f, 56f); close()
        }, c, 3f)
    }
}

private fun DrawScope.lock(c: Color) {
    line(Path().apply { moveTo(43f, 70f); lineTo(43f, 65f); cubicTo(43f, 57f, 57f, 57f, 57f, 65f); lineTo(57f, 70f) }, c, 3.4f)
    drawRoundRect(c, Offset(39f, 70f), Size(22f, 16f), androidx.compose.ui.geometry.CornerRadius(3f))
}

private fun DrawScope.question(c: Color) {
    line(Path().apply { moveTo(43f, 65f); cubicTo(43f, 56f, 58f, 56f, 58f, 64f); cubicTo(58f, 70f, 50f, 70f, 50f, 77f) }, c, 3.6f)
    drawCircle(c, 2.4f, Offset(50f, 85f))
}
