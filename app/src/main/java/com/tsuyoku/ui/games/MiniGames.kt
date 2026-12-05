package com.tsuyoku.ui.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Item 14, bubble pop: slow bubbles rise in the water colours; tap one to pop it. All in a unit
 * box (x 0..1 across, y 0..[height] down, in widths), so it's the same game on any screen.
 */
class BubbleGame(height: Float, seed: Int = 1) {
    /** The play area's height in widths; follows the screen (set before each frame). */
    var height: Float = height
    class Bubble(val id: Int, var x: Float, var y: Float, val r: Float, val speed: Float, val phase: Float)
    class Pop(val x: Float, val y: Float, val r: Float, var age: Float = 0f)

    private val rnd = Random(seed)
    private var nextId = 0
    private var untilSpawn = 0f
    val bubbles = mutableListOf<Bubble>()
    val pops = mutableListOf<Pop>()
    var popped = 0
        private set
    var time = 0f
        private set

    init { repeat(5) { spawn(y = height * (0.35f + 0.6f * rnd.nextFloat())) } }

    private fun spawn(y: Float = height + 0.12f) {
        val r = 0.045f + rnd.nextFloat() * 0.06f
        // Bigger bubbles rise a little slower; all of them slowly (about 10 s to cross).
        bubbles += Bubble(nextId++, 0.1f + rnd.nextFloat() * 0.8f, y, r, (0.10f + rnd.nextFloat() * 0.06f) * (0.09f / r).coerceIn(0.7f, 1.3f) * height / 1.6f, rnd.nextFloat() * 6.28f)
    }

    /** Where a bubble is drawn: it sways gently side to side as it rises. */
    fun xOf(b: Bubble): Float = b.x + sin(time * 0.9f + b.phase) * 0.025f

    fun step(dt: Float) {
        time += dt
        bubbles.forEach { it.y -= it.speed * dt }
        bubbles.removeAll { it.y < -it.r * 2 }
        pops.forEach { it.age += dt }
        pops.removeAll { it.age > 0.45f }
        untilSpawn -= dt
        if (untilSpawn <= 0f && bubbles.size < 9) { spawn(); untilSpawn = 0.9f + rnd.nextFloat() * 0.9f }
    }

    /** Pops the front-most bubble under (x, y), with a little slack for fingers. True if one popped. */
    fun tap(x: Float, y: Float): Boolean {
        val hit = bubbles.lastOrNull { b -> val dx = xOf(b) - x; val dy = b.y - y; dx * dx + dy * dy <= (b.r + 0.03f) * (b.r + 0.03f) } ?: return false
        bubbles.remove(hit)
        pops += Pop(xOf(hit), hit.y, hit.r)
        popped++
        return true
    }
}

/**
 * Item 14, block stack: a lime block slides to and fro over the tower; tap to drop it. Whatever
 * hangs over the block below is cut off and falls; a near-perfect drop snaps on and keeps its
 * width. Miss completely and the tower starts again. Widths are in units of the play width (0..1).
 */
class BlockStack(seed: Int = 1) {
    data class Block(val x: Float, val w: Float)
    class Falling(val x: Float, val w: Float, val level: Int, var y: Float = 0f, var vy: Float = 0f)

    private val rnd = Random(seed)
    val tower = mutableListOf(Block(0.2f, 0.6f))
    val falling = mutableListOf<Falling>()
    /** The sliding block's left edge and width. */
    var x = 0f
        private set
    var w = 0.6f
        private set
    private var dir = 1f
    var best = 0
        private set
    var perfectStreak = 0
        private set
    /** Times the tower fell (for the "start again" moment). */
    var resets = 0
        private set

    val height: Int get() = tower.size - 1
    /** Gets quicker as the tower grows, up to a limit. */
    val speed: Float get() = min(0.45f + height * 0.035f, 1.25f)

    fun step(dt: Float) {
        x += dir * speed * dt
        if (x + w > 1f) { x = 1f - w; dir = -1f }
        if (x < 0f) { x = 0f; dir = 1f }
        falling.forEach { it.vy += 2.6f * dt; it.y += it.vy * dt }
        falling.removeAll { it.y > 3f }
    }

    enum class Drop { PERFECT, CUT, MISS }

    fun drop(): Drop {
        val top = tower.last()
        val l = max(x, top.x); val r = min(x + w, top.x + top.w)
        if (r - l <= 0.004f) {
            falling += Falling(x, w, tower.size)
            best = max(best, height)
            tower.clear(); tower += Block(0.2f, 0.6f)
            w = 0.6f; perfectStreak = 0; resets++
            restart()
            return Drop.MISS
        }
        val result = if (abs(x - top.x) < 0.012f) {
            perfectStreak++
            // Perfect: snaps on and keeps its width; every third in a row grows back a little.
            val grow = if (perfectStreak % 3 == 0) min(0.05f, 0.6f - top.w) else 0f
            tower += Block(top.x - grow / 2, top.w + grow)
            Drop.PERFECT
        } else {
            perfectStreak = 0
            if (x < l) falling += Falling(x, l - x, tower.size)
            if (x + w > r) falling += Falling(r, x + w - r, tower.size)
            tower += Block(l, r - l)
            Drop.CUT
        }
        w = tower.last().w
        best = max(best, height)
        restart()
        return result
    }

    /** The next block comes in from a random side. */
    private fun restart() {
        dir = if (rnd.nextBoolean()) 1f else -1f
        x = if (dir > 0) 0f else 1f - w
    }

    /** For tests: put the sliding block somewhere. */
    internal fun place(at: Float) { x = at }
}

/**
 * Runs [onFrame] with seconds since the last frame, while on screen: Compose's frame clock stops
 * by itself when the app is in the background (a dialog's own lifecycle can't be trusted here).
 */
@Composable
private fun GameLoop(onFrame: (Float) -> Unit) {
    val frame by androidx.compose.runtime.rememberUpdatedState(onFrame)
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) frame(((now - last) / 1e9f).coerceAtMost(0.05f))
            last = now
        }
    }
}

/**
 * Bubble pop for waiting on GPS (item 14). The caller fades it away as soon as GPS locks; with
 * "remove animations" the bubbles stand still and still pop.
 */
@Composable
fun BubblePop(modifier: Modifier = Modifier) {
    val view = LocalView.current
    val reduce = rememberReduceMotion()
    val game = remember { BubbleGame(1.6f, seed = (System.nanoTime() % 1000).toInt()) }
    var frame by remember { mutableIntStateOf(0) }
    var popped by remember { mutableIntStateOf(0) }
    GameLoop { dt -> game.step(if (reduce) 0f else dt); frame++ }
    Box(modifier.semantics { contentDescription = "Bubble pop while GPS finds you. $popped popped" }) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(game) {
                detectTapGestures { o -> if (game.tap(o.x / size.width, o.y / size.width)) { Haptics.tick(view); popped = game.popped } }
            },
        ) {
            frame // redraw each frame
            if (size.width > 0) game.height = (size.height / size.width).coerceAtLeast(0.5f)
            val u = size.width
            for (b in game.bubbles) {
                val c = Offset(game.xOf(b) * u, b.y * u)
                val r = b.r * u
                drawCircle(Brush.radialGradient(listOf(TsuyokuColors.WaterSurface.copy(alpha = 0.10f), TsuyokuColors.WaterBackWave.copy(alpha = 0.35f)), c, r), r, c)
                drawCircle(TsuyokuColors.WaterSurface.copy(alpha = 0.55f), r, c, style = Stroke(1.6.dp.toPx()))
                // A highlight, top left.
                drawArc(Color.White.copy(alpha = 0.7f), 200f, 50f, false, Offset(c.x - r * 0.62f, c.y - r * 0.62f), Size(r * 1.24f, r * 1.24f), style = Stroke(2.dp.toPx()))
            }
            for (p in game.pops) {
                val f = p.age / 0.45f
                val c = Offset(p.x * u, p.y * u)
                drawCircle(TsuyokuColors.WaterSurface.copy(alpha = (1 - f) * 0.8f), p.r * u * (1 + f * 0.8f), c, style = Stroke((1 - f) * 3.dp.toPx() + 0.5f))
                for (k in 0 until 6) {
                    val a = k * 1.047f
                    val d = p.r * u * (1 + f * 1.4f)
                    drawCircle(TsuyokuColors.WaterSurface.copy(alpha = 1 - f), 2.dp.toPx() * (1 - f), c + Offset(kotlin.math.cos(a) * d, sin(a) * d))
                }
            }
        }
        Text(
            if (popped == 0) "Pop some bubbles while GPS finds you" else "$popped popped",
            style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.Muted,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
        )
    }
}

/** Block stack for the break between sets (item 14). Ends when the break does (its caller removes it). */
@Composable
fun BlockStackGame(modifier: Modifier = Modifier) {
    val view = LocalView.current
    val game = remember { BlockStack(seed = (System.nanoTime() % 1000).toInt()) }
    var frame by remember { mutableIntStateOf(0) }
    val scroll = remember { Animatable(0f) }
    var lastResets by remember { mutableIntStateOf(0) }
    // Bumped on each drop so the label and the scroll follow (the game itself isn't Compose state).
    var drops by remember { mutableIntStateOf(0) }
    GameLoop { dt -> game.step(dt); frame++ }
    LaunchedEffect(drops) {
        // Keep the top of the tower in view; after a fall, glide back down.
        scroll.animateTo(max(0, game.height - 5).toFloat(), tween(if (game.resets != lastResets) 600 else 260))
        lastResets = game.resets
    }
    Box(modifier.semantics { contentDescription = "Block stack. Tap to drop. Height ${game.height}, best ${game.best}" }) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(game) {
                detectTapGestures {
                    val d = game.drop()
                    drops++
                    when (d) {
                        BlockStack.Drop.PERFECT -> Haptics.success(view)
                        BlockStack.Drop.CUT -> Haptics.tick(view)
                        BlockStack.Drop.MISS -> Haptics.warning(view)
                    }
                }
            },
        ) {
            frame
            val u = size.width
            val bh = min(size.height / 9f, u * 0.09f)
            val base = size.height - 6.dp.toPx()
            fun yOf(level: Int) = base - (level + 1) * bh + scroll.value * bh
            val corner = CornerRadius(5.dp.toPx())
            game.tower.forEachIndexed { i, b ->
                val y = yOf(i)
                if (y > size.height || y < -bh) return@forEachIndexed
                val shade = if (i == game.tower.lastIndex) 1f else 0.78f + 0.22f * ((i % 4) / 3f)
                drawRoundRect(TsuyokuColors.Lime.copy(alpha = shade), Offset(b.x * u, y + 1.dp.toPx()), Size(b.w * u, bh - 2.dp.toPx()), corner)
            }
            for (f in game.falling) {
                drawRoundRect(TsuyokuColors.Lime.copy(alpha = (0.8f - f.y * 0.3f).coerceIn(0f, 0.8f)), Offset(f.x * u, yOf(f.level) + f.y * u + 1.dp.toPx()), Size(f.w * u, bh - 2.dp.toPx()), corner)
            }
            // The sliding block, one level above the tower.
            drawRoundRect(TsuyokuColors.Lime, Offset(game.x * u, yOf(game.tower.size) + 1.dp.toPx()), Size(game.w * u, bh - 2.dp.toPx()), corner)
            drawRoundRect(Color.White.copy(alpha = 0.5f), Offset(game.x * u, yOf(game.tower.size) + 1.dp.toPx()), Size(game.w * u, bh - 2.dp.toPx()), corner, style = Stroke(1.5.dp.toPx()))
        }
        drops // the label reads the game after each drop
        Text(
            when {
                game.height == 0 && game.best == 0 -> "Tap to drop the block"
                game.perfectStreak >= 2 -> "${game.height} high · ${game.perfectStreak} perfect in a row"
                else -> "${game.height} high · best ${game.best}"
            },
            style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.Muted,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 4.dp),
        )
    }
}
