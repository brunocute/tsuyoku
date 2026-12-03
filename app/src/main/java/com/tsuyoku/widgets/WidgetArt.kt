package com.tsuyoku.widgets

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import java.time.LocalTime
import kotlin.math.cos
import kotlin.math.sin

/**
 * Small bitmaps for the widget graphics (Glance can't draw paths). Fixed, modest sizes so they
 * stay well inside the widget memory budget. Colours are the app's.
 */
object WidgetArt {
    private const val LIME = 0xFFD4FF4F.toInt()
    private const val INK = 0xFF12103A.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val GLASS = 0x33FFFFFF
    private const val UNLIT = 0x22FFFFFF
    private const val WATER_TOP = 0xFF231BC4.toInt()
    private const val WATER_BOTTOM = 0xFF150F86.toInt()
    private const val SUN = 0xFFFFB547.toInt()

    private fun paint(color: Int, stroke: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        if (stroke > 0) { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
    }

    /** The glass bottle with its water level (0..1). */
    fun bottle(fraction: Float, w: Int = 120, h: Int = 220): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val body = Path().apply {
            val neckL = w * 0.36f; val neckR = w * 0.64f
            moveTo(neckL, h * 0.14f); lineTo(neckR, h * 0.14f)
            lineTo(neckR, h * 0.22f)
            cubicTo(neckR, h * 0.28f, w * 0.94f, h * 0.30f, w * 0.94f, h * 0.42f)
            lineTo(w * 0.94f, h * 0.90f)
            quadTo(w * 0.94f, h * 0.98f, w * 0.80f, h * 0.98f)
            lineTo(w * 0.20f, h * 0.98f)
            quadTo(w * 0.06f, h * 0.98f, w * 0.06f, h * 0.90f)
            lineTo(w * 0.06f, h * 0.42f)
            cubicTo(w * 0.06f, h * 0.30f, neckL, h * 0.28f, neckL, h * 0.22f)
            close()
        }
        c.drawPath(body, paint(GLASS))
        c.save()
        c.clipPath(body)
        val top = h * 0.97f - (h * 0.97f - h * 0.30f) * fraction.coerceIn(0f, 1f)
        if (fraction > 0.001f) {
            val water = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, top, 0f, h.toFloat(), WATER_TOP, WATER_BOTTOM, Shader.TileMode.CLAMP) }
            val wave = Path().apply {
                moveTo(0f, top)
                quadTo(w * 0.25f, top - 5f, w * 0.5f, top); quadTo(w * 0.75f, top + 5f, w.toFloat(), top)
                lineTo(w.toFloat(), h.toFloat()); lineTo(0f, h.toFloat()); close()
            }
            c.drawPath(wave, water)
            c.drawLine(w * 0.04f, top, w * 0.96f, top, paint(0xFFC9C8FF.toInt(), 2f))
        }
        c.restore()
        c.drawPath(body, paint(0xCCFFFFFF.toInt(), 3f))
        // Steel cap.
        c.drawRoundRect(RectF(w * 0.33f, h * 0.02f, w * 0.67f, h * 0.15f), 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(w * 0.33f, 0f, w * 0.67f, 0f, intArrayOf(0xFF4A4A4C.toInt(), 0xFFF4F4F5.toInt(), 0xFF9D9DA1.toInt(), 0xFF454548.toInt()), null, Shader.TileMode.CLAMP)
        })
        return b
    }

    /** A progress ring (0..1), lime on a faint track. */
    fun ring(fraction: Float, size: Int = 220, stroke: Float = 22f): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val r = RectF(stroke, stroke, size - stroke, size - stroke)
        c.drawArc(r, 0f, 360f, false, paint(GLASS, stroke))
        if (fraction > 0.001f) c.drawArc(r, -90f, 360f * fraction.coerceIn(0f, 1f), false, paint(LIME, stroke))
        return b
    }

    /** Seven columns of 12 rounded blocks, like the Workout tab; today's column in lime. */
    fun weekBlocks(values: List<Int>, w: Int = 420, h: Int = 180): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val levels = 12
        val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
        val colW = w / values.size.toFloat()
        val blockH = h / levels.toFloat()
        values.forEachIndexed { i, v ->
            val lit = if (v <= 0) 0 else ((v.toFloat() / max) * levels).toInt().coerceIn(1, levels)
            for (l in 0 until levels) {
                val top = h - (l + 1) * blockH
                val rect = RectF(i * colW + colW * 0.12f, top + blockH * 0.18f, (i + 1) * colW - colW * 0.12f, top + blockH * 0.82f)
                val color = when {
                    l >= lit -> UNLIT
                    i == values.lastIndex -> LIME
                    else -> WHITE
                }
                c.drawRoundRect(rect, blockH * 0.3f, blockH * 0.3f, paint(color))
            }
        }
        return b
    }

    /** Half-circle sky from sunrise to sunset with the sun at [now] (below the line at night). */
    fun sunArc(sunrise: LocalTime?, sunset: LocalTime?, now: LocalTime, w: Int = 360, h: Int = 190): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val cx = w / 2f; val base = h - 18f; val r = minOf(w / 2f - 18f, h - 32f)
        c.drawLine(8f, base, w - 8f, base, Paint(paint(0x66FFFFFF, 2f)).apply { pathEffect = DashPathEffect(floatArrayOf(8f, 8f), 0f) })
        c.drawArc(RectF(cx - r, base - r, cx + r, base + r), 180f, 180f, false, paint(GLASS, 4f))
        if (sunrise != null && sunset != null && sunset > sunrise) {
            val day = (sunset.toSecondOfDay() - sunrise.toSecondOfDay()).toFloat()
            val t = ((now.toSecondOfDay() - sunrise.toSecondOfDay()) / day).coerceIn(0f, 1f)
            val up = now in sunrise..sunset
            if (up) c.drawArc(RectF(cx - r, base - r, cx + r, base + r), 180f, 180f * t, false, paint(SUN, 5f))
            val a = Math.PI * (1 - t)
            val x = cx + r * cos(a).toFloat()
            val y = base - r * sin(a).toFloat()
            if (up) {
                c.drawCircle(x, y, 18f, paint(0x55FFB547))
                c.drawCircle(x, y, 11f, paint(SUN))
            } else {
                // Night: a small moon resting on the horizon line.
                c.drawCircle(cx, base - 4f, 10f, paint(0xFFE9E9FF.toInt()))
                c.drawCircle(cx + 5f, base - 7f, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR) })
            }
        }
        return b
    }
}
