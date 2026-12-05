package com.tsuyoku.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The v3 look (design/v3, UX.md C): black, flat dark sections and one lime accent. Colours are
 * the mockups' own values.
 */
object V3 {
    val Black = Color(0xFF000000)
    /** Flat sections and headers. */
    val Section = Color(0xFF141517)
    /** Sheets and dialogs. */
    val Sheet = Color(0xFF1B1C1F)
    /** Thin dividers and empty bars. */
    val Divider = Color(0xFF2A2B2F)
    /** Outline buttons and locked or future dots. */
    val Outline = Color(0xFF4A4C52)
    val Muted = Color(0xFFA0A2A8)
    val Text = Color(0xFFF5F5F6)
    /** The one accent: Start, Go, done, current. */
    val Lime = Color(0xFFD4FF4F)
    /** Tsuyo's darker lime. */
    val LimeDark = Color(0xFF8FB02C)
    /** Unlit ring segments. */
    val Track = Color(0xFF34363C)
    val Warn = Color(0xFFFFB020)
    val WarnText = Color(0xFFFFD27A)
    val NavBorder = Color(0xFF222327)
    /** Round buttons over the camera: black at 65%. */
    val Scrim = Color(0xA6000000)
    /** The rep ring's disc over the camera: black at 82%. */
    val RingDisc = Color(0xD1000000)
    /** The camera area before the preview starts: the mockups' dark radial. */
    val CameraTop = Color(0xFF3A3D42)
    val CameraBottom = Color(0xFF17181B)
}

/** Line icons from the mockups (24 x 24, stroke 2, round ends). Each is path data plus circles (cx, cy, r, filled). */
class V3Glyph(val paths: List<String>, val circles: List<FloatArray> = emptyList())

object V3Icons {
    val Close = V3Glyph(listOf("M6 6l12 12M18 6L6 18"))
    val Back = V3Glyph(listOf("M15 5l-7 7 7 7"))
    val Flip = V3Glyph(listOf("M3 8h4l2-3h6l2 3h4v11H3z", "M9 13a3 3 0 015-2l1 1M15 13a3 3 0 01-5 2l-1-1"))
    val Camera = V3Glyph(listOf("M3 8h4l2-3h6l2 3h4v11H3z"), listOf(floatArrayOf(12f, 13f, 3.5f, 0f)))
    val Voice = V3Glyph(listOf("M4 9v6h4l5 4V5L8 9zM17 8a6 6 0 010 8"))
    /** The speaker with a cross: voice muted. */
    val Muted = V3Glyph(listOf("M4 9v6h4l5 4V5L8 9z", "M16 9l5 6M21 9l-5 6"))
    val Stop = V3Glyph(listOf("M7 7h10v10H7z"))
    val Pause = V3Glyph(listOf("M8 5v14M16 5v14"))
    val Play = V3Glyph(listOf("M7 4l13 8-13 8z"))
    val Plus = V3Glyph(listOf("M12 5v14M5 12h14"))
    val Swap = V3Glyph(listOf("M7 7h12l-3-3M17 17H5l3 3"))
    val Calendar = V3Glyph(listOf("M4 6h16v15H4zM4 10h16M8 3v5M16 3v5"))
    val Settings = V3Glyph(listOf("M4 7h9M17 7h3M4 17h3M11 17h9"), listOf(floatArrayOf(15f, 7f, 2.5f, 0f), floatArrayOf(9f, 17f, 2.5f, 0f)))
    val Share = V3Glyph(listOf("M12 15V4M8 8l4-4 4 4M5 13v7h14v-7"))
    val Today = V3Glyph(listOf("M3 11l9-8 9 8v10h-6v-6H9v6H3z"))
    val Train = V3Glyph(emptyList(), listOf(floatArrayOf(12f, 12f, 9f, 0f), floatArrayOf(12f, 12f, 4f, 1f)))
    val Progress = V3Glyph(listOf("M5 20v-7M12 20V4M19 20V9"))
}

/** Draws a [V3Glyph] at [size] in [color]. Decorative: give the button around it the label. */
@Composable
fun V3Icon(glyph: V3Glyph, color: Color, modifier: Modifier = Modifier, size: Dp = 24.dp, strokeWidth: Float = 2f) {
    val paths = remember(glyph) { glyph.paths.map { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier.size(size)) {
        val k = this.size.minDimension / 24f
        scale(k, Offset.Zero) {
            val st = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            paths.forEach { p: Path -> drawPath(p, color, style = st) }
            glyph.circles.forEach { c ->
                if (c[3] > 0f) drawCircle(color, c[2], Offset(c[0], c[1]))
                else drawCircle(color, c[2], Offset(c[0], c[1]), style = st)
            }
        }
    }
}
