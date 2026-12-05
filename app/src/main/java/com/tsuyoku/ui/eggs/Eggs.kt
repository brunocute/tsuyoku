package com.tsuyoku.ui.eggs

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tsuyoku.ui.components.HapticKind
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.delay
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Item 18: easter eggs (design/EGGS.md). Small, optional, never in the way. What they unlock is
 * kept in a small local file; nothing is sent anywhere.
 */
object Eggs {
    private var prefs: android.content.SharedPreferences? = null

    /** Overdrive: the neon theme (tap the T logo 7 times; again to switch back). */
    var overdrive by mutableStateOf(false)
        private set
    /** The hidden pixel share card, once found. */
    var retro by mutableStateOf(false)
        private set

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.getSharedPreferences("eggs", Context.MODE_PRIVATE).also {
            overdrive = it.getBoolean("overdrive", false)
            retro = it.getBoolean("retro", false)
        }
    }

    fun toggleOverdrive() { overdrive = !overdrive; prefs?.edit()?.putBoolean("overdrive", overdrive)?.apply() }
    fun unlockRetro() { retro = true; prefs?.edit()?.putBoolean("retro", true)?.apply() }

    /** The fish moved in today (shake the Water tab); it stays for the day. */
    fun fishToday(today: LocalDate) = prefs?.getLong("fish", -1L) == today.toEpochDay()
    fun addFish(today: LocalDate) { prefs?.edit()?.putLong("fish", today.toEpochDay())?.apply() }

    // ---- the rules (tested) ----------------------------------------------------------------

    /** Lucky 777: the run shows as 7.77 km (rounded to 10 m, like the app shows it). */
    fun lucky777(distanceM: Double): Boolean = (distanceM / 10.0).roundToLong() == 777L

    /** Kanji stamp: this set crossed the 100th push-up of the day. */
    fun hundredth(beforeToday: Int, nowInSet: Int, lastInSet: Int): Boolean = beforeToday + lastInSet < 100 && beforeToday + nowInSet >= 100

    /** Golden cap: the water goal met on each of the last 7 days (today, or up to yesterday while today is still going). */
    fun goldCap(today: LocalDate, metOn: (LocalDate) -> Boolean): Boolean {
        val end = if (metOn(today)) today else today.minusDays(1)
        return (0L until 7L).all { metOn(end.minusDays(it)) }
    }

    /** 11:11 on the clock: make a wish. */
    fun wishTime(hour: Int, minute: Int) = minute == 11 && (hour == 11 || hour == 23)
}

/** Counts taps; true on the [n]th within [windowMs]. */
class TapCounter(private val n: Int, private val windowMs: Long) {
    private val times = ArrayDeque<Long>()
    fun tap(now: Long): Boolean {
        times.addLast(now)
        while (times.isNotEmpty() && now - times.first() > windowMs) times.removeFirst()
        if (times.size >= n) { times.clear(); return true }
        return false
    }
}

/** Swipes as letters (U, D, L, R); true when the latest ones spell [code]. */
class SwipeCode(private val code: String = "UUDD") {
    private val seen = StringBuilder()
    fun swipe(dx: Float, dy: Float): Boolean {
        if (abs(dx) < 1f && abs(dy) < 1f) return false
        seen.append(if (abs(dy) > abs(dx)) (if (dy < 0) 'U' else 'D') else (if (dx < 0) 'L' else 'R'))
        if (seen.length > code.length) seen.deleteCharAt(0)
        if (seen.toString() == code) { seen.clear(); return true }
        return false
    }
}

/**
 * Secret block game: swipe up, up, down, down anywhere on the screen this is on. Each finished
 * swipe longer than 60 px counts; anything else is left to the screen (it only observes).
 */
fun Modifier.swipeCode(onCode: () -> Unit): Modifier = pointerInput(Unit) {
    val code = SwipeCode()
    awaitPointerEventScope {
        while (true) {
            val down = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val first = down.changes.firstOrNull() ?: continue
            if (!first.pressed) continue
            val start = first.position
            var end = start
            while (true) {
                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                val c = e.changes.firstOrNull { it.id == first.id } ?: break
                end = c.position
                if (!c.pressed) break
            }
            val d = end - start
            if (d.getDistance() > 60f && code.swipe(d.x, d.y)) onCode()
        }
    }
}

/** Calls [onShake] on a firm shake (about 2.3 g, twice within 0.6 s). */
@Composable
fun ShakeListener(enabled: Boolean, onShake: () -> Unit) {
    val context = LocalContext.current
    val cb by rememberUpdatedState(onShake)
    DisposableEffect(enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return@DisposableEffect onDispose { }
        var last = 0L
        var count = 0
        var lastShake = 0L
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val g = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) / SensorManager.GRAVITY_EARTH
                val now = System.currentTimeMillis()
                if (g > 2.3f && now - last > 120) {
                    count = if (now - last < 600) count + 1 else 1
                    last = now
                    if (count >= 2 && now - lastShake > 2_000) { lastShake = now; count = 0; cb() }
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(l, acc, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm.unregisterListener(l) }
    }
}

/** A tiny lime fish swimming in the bottle's water (bottle units, 180 x 380). */
fun DrawScope.drawFish(t: Float, surface: Float) {
    val y = (surface + 60f).coerceAtMost(330f) + 8f * sin(t * 2.1f)
    val x = 90f + 32f * sin(t * 0.7f)
    val dir = if (cos(t * 0.7f) >= 0f) 1f else -1f
    val c = TsuyokuColors.Lime
    drawOval(c, Offset(x - 9f, y - 5f), Size(18f, 10f))
    drawPath(Path().apply { moveTo(x - 8f * dir, y); lineTo(x - 15f * dir, y - 6f); lineTo(x - 15f * dir, y + 6f); close() }, c)
    drawCircle(TsuyokuColors.Ink, 1.4f, Offset(x + 4f * dir, y - 1.5f))
}

/** Kanji stamp: 強 (strong) slams down for the 100th push-up of the day. Tap or wait to clear. */
@Composable
fun KanjiStamp(onDone: () -> Unit) {
    val reduce = rememberReduceMotion()
    val view = LocalView.current
    val s = remember { Animatable(if (reduce) 1f else 2.6f) }
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        if (!reduce) s.animateTo(1f, tween(260, easing = LinearEasing))
        Haptics.play(view, HapticKind.HEAVY)
        delay(1_700); done()
    }
    Box(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { done() }.semantics { contentDescription = "Stamp: strong. 100 push-ups today" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(150.dp).graphicsLayer { scaleX = s.value; scaleY = s.value; rotationZ = -8f }.background(Color(0xFFE5322D).copy(alpha = 0.9f), androidx.compose.foundation.shape.RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("強", color = Color.White, fontSize = 86.sp, fontWeight = FontWeight.Black)
                Text("100", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Confetti from the top (Lucky 777). Calm and short; nothing with "remove animations". */
@Composable
fun ConfettiBurst(modifier: Modifier = Modifier, onDone: () -> Unit = {}) {
    val reduce = rememberReduceMotion()
    val t = remember { Animatable(0f) }
    val done by rememberUpdatedState(onDone)
    val bits = remember { val r = Random(777); List(70) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat() * 360f, r.nextFloat()) } }
    LaunchedEffect(Unit) { if (!reduce) t.animateTo(1f, tween(2_600, easing = LinearEasing)); done() }
    if (reduce) return
    Canvas(modifier.fillMaxSize()) {
        bits.forEach { (x, delayF, ang, kind) ->
            val p = ((t.value - delayF * 0.3f) / 0.7f).coerceIn(0f, 1f)
            if (p <= 0f || p >= 1f) return@forEach
            val px = x * size.width + 24f * sin((p * 6f + x * 10f))
            val py = -20f + p * (size.height + 40f)
            val col = when { kind < 0.4f -> TsuyokuColors.Lime; kind < 0.7f -> Color.White; else -> Color(0xFFFFD34D) }
            rotate(ang + p * 540f, Offset(px, py)) { drawRect(col.copy(alpha = 1f - p * 0.4f), Offset(px - 5f, py - 3f), Size(10f, 6f)) }
        }
    }
}

/** Moon rabbit: the rabbit pounding mochi, from Japanese folklore, seen in the moon. */
@Composable
fun MoonRabbit(onDone: () -> Unit) {
    val reduce = rememberReduceMotion()
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { if (!reduce) t.animateTo(1f, tween(900)) else t.snapTo(1f) }
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(TsuyokuColors.Ink.copy(alpha = 0.8f)).clickable(remember { MutableInteractionSource() }, null) { onDone() }
                .semantics { contentDescription = "The moon rabbit, from Japanese folklore. Tap to close" },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.size(240.dp)) {
                    val r = size.minDimension / 2 * (0.6f + 0.4f * t.value)
                    val c = center
                    drawCircle(Color(0xFFFFF6D6), r, c)
                    drawCircle(Color(0xFFFFE9A8).copy(alpha = 0.5f), r * 1.15f, c, style = Stroke(r * 0.08f))
                    // The rabbit's shape as the moon's darker seas: ears, body, mortar and pestle.
                    val sea = Color(0xFFD9C78E).copy(alpha = t.value)
                    val u = r / 100f
                    drawOval(sea, Offset(c.x - 46f * u, c.y - 78f * u), Size(14f * u, 46f * u))
                    drawOval(sea, Offset(c.x - 28f * u, c.y - 82f * u), Size(14f * u, 48f * u))
                    drawCircle(sea, 22f * u, Offset(c.x - 30f * u, c.y - 20f * u))
                    drawOval(sea, Offset(c.x - 58f * u, c.y - 6f * u), Size(64f * u, 54f * u))
                    drawLine(sea, Offset(c.x - 4f * u, c.y + 4f * u), Offset(c.x + 34f * u, c.y - 30f * u), 9f * u)
                    drawPath(Path().apply { moveTo(c.x + 14f * u, c.y + 20f * u); lineTo(c.x + 62f * u, c.y + 20f * u); lineTo(c.x + 54f * u, c.y + 58f * u); lineTo(c.x + 22f * u, c.y + 58f * u); close() }, sea)
                }
                Text("Tsuki no usagi", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
                Text("In Japanese folklore, a rabbit lives on the moon, making mochi.", color = TsuyokuColors.Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp))
            }
        }
    }
}

