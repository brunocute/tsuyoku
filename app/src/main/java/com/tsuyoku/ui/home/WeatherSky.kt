package com.tsuyoku.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.settings.ToggleButton
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** What the sky on Home shows (item 13). Only from real weather: unknown weather draws nothing. */
enum class SkyCondition(val label: String) {
    CLEAR("Clear"), PARTLY("Some cloud"), CLOUDY("Cloudy"), FOG("Fog"), DRIZZLE("Drizzle"),
    RAIN("Rain"), THUNDER("Thunder"), SNOW("Snow"),
}

/** The sky's look: condition (null = unknown, plain sky), wind, and whether it's night. */
data class SkyLook(val condition: SkyCondition?, val windy: Boolean, val night: Boolean) {
    /** Anything that moves. A plain sky, or a clear day with no wind, needs no frames at all. */
    val animated: Boolean get() = windy || (condition != null && (condition != SkyCondition.CLEAR || night))
}

object SkyLooks {
    /** Wind from this speed (km/h) blows the clouds and draws streaks: a "fresh breeze" and up. */
    const val WINDY_KPH = 29.0

    /**
     * WeatherAPI.com condition codes to a sky (their published list). Codes not on the list fall
     * back to the condition words; if neither is known, null: never guess.
     */
    fun condition(code: Int?, text: String?): SkyCondition? {
        when (code) {
            1000 -> return SkyCondition.CLEAR
            1003 -> return SkyCondition.PARTLY
            1006, 1009 -> return SkyCondition.CLOUDY
            1030, 1135, 1147 -> return SkyCondition.FOG
            1072, 1150, 1153, 1168, 1171 -> return SkyCondition.DRIZZLE
            1063, 1069, 1180, 1183, 1186, 1189, 1192, 1195, 1198, 1201, 1204, 1207, 1240, 1243, 1246, 1249, 1252 -> return SkyCondition.RAIN
            1087, 1273, 1276, 1279, 1282 -> return SkyCondition.THUNDER
            1066, 1114, 1117, 1210, 1213, 1216, 1219, 1222, 1225, 1237, 1255, 1258, 1261, 1264 -> return SkyCondition.SNOW
        }
        val t = text?.lowercase() ?: return null
        return when {
            "thunder" in t -> SkyCondition.THUNDER
            "snow" in t || "blizzard" in t || "ice pellets" in t -> SkyCondition.SNOW
            "drizzle" in t -> SkyCondition.DRIZZLE
            "rain" in t || "shower" in t || "sleet" in t -> SkyCondition.RAIN
            "fog" in t || "mist" in t -> SkyCondition.FOG
            "partly" in t -> SkyCondition.PARTLY
            "cloud" in t || "overcast" in t -> SkyCondition.CLOUDY
            "clear" in t || "sunny" in t -> SkyCondition.CLEAR
            else -> null
        }
    }

    /** The look for a snapshot; [sunUp] from the dial (sunrise and sunset), else WeatherAPI's is_day. */
    fun of(snapshot: com.tsuyoku.data.WeatherSnapshot?, sunUp: Boolean?): SkyLook {
        val c = snapshot?.let { condition(it.conditionCode, it.condition) }
        val night = sunUp?.let { !it } ?: (snapshot?.isDay == false)
        return SkyLook(c, windy = c != null && (snapshot?.windKph ?: 0.0) >= WINDY_KPH, night = night)
    }

    /** Soft thunder: a slow glow every ~7 s (no hard flash). 0..1. */
    fun thunderGlow(t: Float): Float {
        val period = 7.3f
        val x = t % period - 5.2f
        // A gentle bump, then a smaller echo; never a jump.
        return (exp(-(x * x) / 0.08f) * 0.85f + exp(-((x - 0.55f) * (x - 0.55f)) / 0.05f) * 0.45f).coerceIn(0f, 1f)
    }
}

/**
 * Seconds for the sky's motion, counted only while Home is on screen (resumed) and something
 * moves. Paused or "remove animations": a still frame, so the sky costs nothing.
 */
@Composable
fun rememberSkyClock(look: SkyLook): State<Float> {
    val t = remember { mutableFloatStateOf(0f) }
    val reduce = rememberReduceMotion()
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val run = !reduce && look.animated && resumed.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(run) {
        if (!run) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) t.floatValue += ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
            }
        }
    }
    // A still frame shows each kind clearly (rain mid-fall, clouds spread out).
    if (reduce) t.floatValue = 3.7f
    return t
}

private class Specks(n: Int, seed: Int) {
    private val r = Random(seed)
    val x = FloatArray(n) { r.nextFloat() }
    val y = FloatArray(n) { r.nextFloat() }
    val k = FloatArray(n) { r.nextFloat() }
}

private val stars = Specks(46, 7)
private val drops = Specks(46, 11)
private val flakes = Specks(34, 13)
private val clouds = Specks(7, 17)

/** Behind the sun and moon: stars on clear or partly cloudy nights. */
fun DrawScope.skyBack(look: SkyLook, t: Float, c: Offset, radius: Float) {
    if (!look.night) return
    val count = when (look.condition) { SkyCondition.CLEAR -> 46; SkyCondition.PARTLY -> 22; else -> 0 }
    if (count == 0) return
    val s = radius / 100f
    for (i in 0 until count) {
        val p = Offset(c.x + (stars.x[i] * 2 - 1) * radius, c.y + (stars.y[i] * 2 - 1) * radius)
        if ((p - c).getDistance() > radius - 3 * s) continue
        val tw = 0.35f + 0.45f * (0.5f + 0.5f * sin(t * (0.8f + stars.k[i] * 1.6f) + i * 1.7f))
        drawCircle(Color.White.copy(alpha = tw), (0.7f + stars.k[i] * 0.9f) * s, p)
    }
}

/** In front of the sun and moon, under the middle disc: clouds, rain, snow, fog, wind and the thunder glow. */
fun DrawScope.skyFront(look: SkyLook, t: Float, c: Offset, radius: Float) {
    val cond = look.condition
    if (cond == null && !look.windy) return
    val s = radius / 100f
    val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, radius - 1 * s)) }
    clipPath(circle) {
        val wind = if (look.windy) 3.2f else 1f
        if (cond == SkyCondition.THUNDER) {
            val g = SkyLooks.thunderGlow(t)
            if (g > 0.01f) drawCircle(Brush.radialGradient(listOf(Color(0xFFDCD8FF).copy(alpha = 0.22f * g), Color.Transparent), c + Offset(-20 * s, -40 * s), radius * 1.3f), radius, c)
        }
        // Clouds: soft puffs drifting right, wrapping round.
        val n = when (cond) { SkyCondition.PARTLY -> 3; SkyCondition.CLOUDY, SkyCondition.RAIN, SkyCondition.THUNDER -> 7; SkyCondition.DRIZZLE, SkyCondition.SNOW -> 5; else -> 0 }
        val grey = when (cond) { SkyCondition.THUNDER -> Color(0xFF8D8AB8); SkyCondition.RAIN, SkyCondition.CLOUDY -> Color(0xFFC9C8E6); else -> Color.White }
        val alpha = when (cond) { SkyCondition.PARTLY -> 0.16f; SkyCondition.THUNDER -> 0.30f; else -> 0.20f }
        for (i in 0 until n) {
            val span = radius * 2 + 80 * s
            // Evenly spread along the way round (with a little jitter), all drifting at one speed so they never bunch up.
            val x = c.x - radius - 40 * s + (((i + clouds.x[i] * 0.5f) / n * span + t * 5f * s * wind) % span)
            val y = c.y - radius * 0.72f + ((i * 0.61f + clouds.y[i] * 0.3f) % 1f) * radius * 1.1f
            puff(Offset(x, y), (16f + clouds.k[i] * 10f) * s, grey.copy(alpha = alpha))
        }
        when (cond) {
            SkyCondition.RAIN, SkyCondition.THUNDER, SkyCondition.DRIZZLE -> {
                val drizzle = cond == SkyCondition.DRIZZLE
                val count = if (drizzle) 26 else 46
                val slant = if (look.windy) 0.45f else 0.12f
                val len = (if (drizzle) 4f else 9f) * s
                val speed = (if (drizzle) 55f else 120f) * s
                for (i in 0 until count) {
                    val span = radius * 2 + len
                    val y = c.y - radius + ((drops.y[i] * span + t * speed * (0.8f + drops.k[i] * 0.4f)) % span) - len
                    val x0 = c.x - radius + drops.x[i] * radius * 2 + (y - c.y) * slant
                    drawLine(Color(0xFFB9C4FF).copy(alpha = if (drizzle) 0.45f else 0.5f), Offset(x0, y), Offset(x0 + len * slant, y + len), (if (drizzle) 1.3f else 1.5f) * s, cap = StrokeCap.Round)
                }
            }
            SkyCondition.SNOW -> for (i in 0 until flakes.x.size) {
                val span = radius * 2 + 6 * s
                val y = c.y - radius + ((flakes.y[i] * span + t * (14f + flakes.k[i] * 10f) * s) % span) - 3 * s
                val sway = sin(t * (0.9f + flakes.k[i]) + i) * 5f * s + (if (look.windy) (y - c.y) * 0.4f else 0f)
                drawCircle(Color.White.copy(alpha = 0.75f), (1.2f + flakes.k[i] * 1.2f) * s, Offset(c.x - radius + flakes.x[i] * radius * 2 + sway, y))
            }
            SkyCondition.FOG -> for (i in 0 until 5) {
                val w = radius * (1.3f + 0.15f * i)
                val drift = sin(t * 0.18f + i * 1.3f) * 16f * s * wind
                val y = c.y - radius * 0.7f + i * radius * 0.36f
                // Soft at both ends, so the bands read as mist, not stripes.
                val x0 = c.x - w / 2 + drift
                drawRoundRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.13f), Color.Transparent), x0, x0 + w),
                    Offset(x0, y), Size(w, 12f * s), CornerRadius(6f * s))
            }
            else -> Unit
        }
        // Wind: thin streaks sweeping across.
        if (look.windy) for (i in 0 until 4) {
            val span = radius * 2 + 120 * s
            val x = c.x - radius - 60 * s + ((i * 0.27f * span + t * 70f * s) % span)
            val y = c.y - radius * 0.55f + i * radius * 0.33f
            val p = Path().apply { moveTo(x, y); cubicTo(x + 18 * s, y - 5 * s, x + 34 * s, y + 5 * s, x + 50 * s, y) }
            drawPath(p, Color.White.copy(alpha = 0.22f), style = Stroke(1.4f * s, cap = StrokeCap.Round))
        }
    }
}

private fun DrawScope.puff(at: Offset, r: Float, color: Color) {
    drawCircle(color, r * 0.62f, at + Offset(-r * 0.55f, r * 0.12f))
    drawCircle(color, r * 0.8f, at)
    drawCircle(color, r * 0.6f, at + Offset(r * 0.62f, r * 0.15f))
    drawRoundRect(color, at + Offset(-r * 1.1f, r * 0.1f), Size(r * 2.25f, r * 0.62f), CornerRadius(r * 0.31f))
}

/**
 * The real moon: [lit] 0..1 of the face lit, [waxing] lit on the right (northern-hemisphere view,
 * as most moon pictures show it). The dark part stays faintly visible.
 */
fun DrawScope.phaseMoon(at: Offset, r: Float, lit: Double, waxing: Boolean) {
    drawCircle(Brush.radialGradient(listOf(Color(0x55FFFFFF), Color.Transparent), at, r * 1.8f), r * 1.8f, at)
    drawCircle(Color(0xFFEEF0FF).copy(alpha = 0.16f), r, at)
    // Lit shape: a half disc on the lit side plus (or minus) an ellipse for the terminator.
    val k = (1 - 2 * lit).toFloat() // 1 new, 0 half, -1 full
    val p = Path()
    val steps = 32
    val side = if (waxing) 1f else -1f
    for (i in 0..steps) { // outer limb, top to bottom on the lit side
        val a = PI * i / steps
        val x = at.x + side * r * sin(a).toFloat(); val y = at.y - r * cos(a).toFloat()
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    for (i in steps downTo 0) { // terminator back up
        val a = PI * i / steps
        p.lineTo(at.x + side * k * r * sin(a).toFloat(), at.y - r * cos(a).toFloat())
    }
    p.close()
    drawPath(p, Color(0xFFEEF0FF))
}

/** Debug builds: step through every sky (changes no data). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SkyPreviewDialog(onDismiss: () -> Unit) {
    var cond by remember { mutableStateOf<SkyCondition?>(SkyCondition.RAIN) }
    var windy by remember { mutableStateOf(false) }
    var night by remember { mutableStateOf(false) }
    var lit by remember { mutableFloatStateOf(0.6f) }
    val look = SkyLook(cond, windy, night)
    val t by rememberSkyClock(look)
    val chip = Modifier.widthIn(min = 76.dp)
    TsuDialog(title = "Sky preview", onDismiss = onDismiss) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(200.dp)) {
                val c = center; val r = size.width / 2
                drawCircle(Color.White.copy(alpha = 0.05f), r, c)
                skyBack(look, t, c, r)
                if (night) phaseMoon(c + Offset(-r * 0.45f, -r * 0.45f), r * 0.11f, lit.toDouble(), waxing = true)
                else drawCircle(Color(0xFFFFD45C), r * 0.07f, c + Offset(-r * 0.45f, -r * 0.45f))
                skyFront(look, t, c, r)
                drawCircle(Color(0xFF2A20CC), r * 0.52f, c)
            }
        }
        Text("Weather", style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ToggleButton("Unknown", cond == null, chip) { cond = null }
            SkyCondition.entries.forEach { c -> ToggleButton(c.label, cond == c, chip) { cond = c } }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ToggleButton("Windy", windy, chip) { windy = !windy }
                ToggleButton("Night", night, chip) { night = !night }
                listOf(0.05f, 0.3f, 0.6f, 1f).forEach { v -> ToggleButton("Moon ${(v * 100).toInt()}%", lit == v, chip) { lit = v; night = true } }
            }
        }
    }
}
