package com.tsuyoku.ui.badges

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuyoku.data.BadgeKind
import com.tsuyoku.data.BadgeTier
import com.tsuyoku.ui.components.Haptics
import com.tsuyoku.ui.components.LogoPaths
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** One thing to celebrate: a badge, or a personal best from a walk or run. */
data class Celebration(val title: String, val reason: String, val kind: BadgeKind, val tier: BadgeTier, val id: String? = null, /** Where Share goes (item 10), if anywhere. */ val share: String? = null)

/**
 * The unlock show (item 12). Plays above everything, one medal at a time, then lines them up.
 * Never while a set or a walk/run is in progress (callers wait); a full Daybreak waits for it.
 */
object BadgeShow {
    /** [origin]: where the light bursts from, as fractions of the screen (the route's end after a run). */
    data class Request(val items: List<Celebration>, val origin: Offset? = null, val preview: Boolean = false, val then: () -> Unit = {}, val id: Long = System.nanoTime())

    val requests = MutableStateFlow<Request?>(null)
    val playing: Boolean get() = requests.value != null

    fun play(r: Request) {
        if (r.items.isEmpty()) { r.then(); return }
        if (requests.value == null) requests.value = r
    }
}

/** Draws [BadgeShow]'s requests. */
@Composable
fun BadgeShowHost() {
    val request by BadgeShow.requests.collectAsState()
    request?.let { r ->
        key(r.id) {
            BadgeOverlay(r) {
                if (BadgeShow.requests.value?.id == r.id) BadgeShow.requests.value = null
                r.then()
                com.tsuyoku.ui.daybreak.Daybreak.playPending()
            }
        }
    }
}

@Composable
private fun BadgeOverlay(r: BadgeShow.Request, onDone: () -> Unit) {
    val reduce = rememberReduceMotion()
    val view = LocalView.current
    var index by remember { mutableIntStateOf(0) }
    var lineup by remember { mutableStateOf(false) }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(if (reduce) 120 else 260)) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun finish() = scope.launch { enter.animateTo(0f, tween(if (reduce) 100 else 220)); onDone() }
    val openShare = com.tsuyoku.share.LocalOpenShare.current
    fun share(route: String) = scope.launch { enter.animateTo(0f, tween(if (reduce) 100 else 220)); onDone(); openShare(route) }
    fun next() { if (lineup) finish() else if (index < r.items.lastIndex) index++ else if (r.items.size > 1) lineup = true else finish() }
    BackHandler { finish() }

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = enter.value }
            .background(TsuyokuColors.Ink.copy(alpha = 0.985f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { next() },
    ) {
        if (!lineup) key(index) { MedalMoment(r.items[index], r.origin ?: Offset(0.5f, 0.42f), reduce, burst = index == 0 || r.origin == null) { Haptics.success(view) } }
        else LineUp(r.items, reduce)

        // Skip all, and where you are in the list.
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (r.preview) "Preview" else if (r.items.size > 1 && !lineup) "${index + 1} of ${r.items.size}" else "",
                color = TsuyokuColors.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f),
            )
            if (r.items.size > 1 && !lineup) Text(
                "Skip all", color = TsuyokuColors.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { finish() }.padding(12.dp),
            )
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val shareRoute = if (lineup) null else r.items[index].share
            if (lineup || r.items.size == 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (shareRoute != null) com.tsuyoku.ui.components.SecondaryButton("Share", onClick = { share(shareRoute) }, modifier = Modifier.weight(1f), height = 54.dp)
                PrimaryButton("Done", onClick = { finish() }, modifier = Modifier.weight(2f))
            } else {
                if (shareRoute != null) com.tsuyoku.ui.components.SecondaryButton("Share", onClick = { share(shareRoute) }, height = 44.dp, modifier = Modifier.padding(bottom = 10.dp))
                Text("Tap to continue", color = TsuyokuColors.Muted, fontSize = 13.sp)
            }
        }
    }
}

/**
 * One medal: blue and green light bursts from [origin], the medal drops in spinning once, lands
 * with a haptic and a light sweep, then its name and the true reason appear.
 */
@Composable
private fun MedalMoment(item: Celebration, origin: Offset, reduce: Boolean, burst: Boolean, onLand: () -> Unit) {
    val drop = remember { Animatable(if (reduce) 1f else 0f) }
    val land = remember { Animatable(1f) }
    val sweep = remember { Animatable(-1f) }
    val words = remember { Animatable(0f) }
    val light = remember { Animatable(if (burst && !reduce) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (reduce) { onLand(); words.animateTo(1f, tween(200)); return@LaunchedEffect }
        launch { light.animateTo(1f, tween(1_100, easing = FastOutSlowInEasing)) }
        kotlinx.coroutines.delay(if (burst) 260 else 60)
        drop.animateTo(1f, tween(620, easing = androidx.compose.animation.core.CubicBezierEasing(0.5f, 0f, 0.9f, 0.6f)))
        onLand()
        launch { land.snapTo(0.86f); land.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 420f)) }
        launch { sweep.snapTo(0f); sweep.animateTo(1f, tween(650, easing = LinearEasing)); sweep.snapTo(-1f) }
        words.animateTo(1f, tween(320, delayMillis = 120))
    }
    val logo = remember { LogoPaths.path(LogoPaths.FULL) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The burst: rings of blue and green light from the route's end (or the centre).
        if (!reduce) Canvas(Modifier.fillMaxSize()) {
            val o = Offset(size.width * origin.x, size.height * origin.y)
            val t = light.value
            if (t < 1f) {
                val r = size.maxDimension * (0.15f + 0.9f * t)
                drawCircle(Brush.radialGradient(listOf(MedalColors.Mint.copy(alpha = 0.55f * (1 - t)), MedalColors.Sky.copy(alpha = 0.35f * (1 - t)), Color.Transparent), o, r), r, o)
                for (i in 0 until 14) {
                    val a = i / 14f * 2 * Math.PI.toFloat() + 0.3f
                    val d = size.minDimension * (0.05f + 0.55f * t)
                    drawCircle(if (i % 2 == 0) MedalColors.Mint else MedalColors.Sky, 3.dp.toPx() * (1 - t), o + Offset(kotlin.math.cos(a) * d, kotlin.math.sin(a) * d), alpha = 1 - t)
                }
            }
            // A soft glow stays behind the medal once it's down.
            val c = Offset(size.width / 2, size.height * 0.40f)
            drawCircle(Brush.radialGradient(listOf(MedalColors.Lime.copy(alpha = 0.16f * drop.value), Color.Transparent), c, size.width * 0.5f), size.width * 0.5f, c)
        }
        val medalW = minOf(maxWidth * 0.48f, 200.dp)
        val maxH = maxHeight
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(maxH * 0.40f - medalW * 0.6f))
            Canvas(
                Modifier.width(medalW).height(medalW * 1.2f).graphicsLayer {
                    val d = drop.value
                    translationY = -(1f - d) * (maxH.toPx() * 0.55f)
                    rotationY = if (reduce) 0f else (1f - d) * 360f
                    cameraDistance = 12 * density
                    scaleX = land.value.let { 1f + (1f - it) * 0.6f }
                    scaleY = land.value
                    alpha = if (reduce) words.value.coerceAtLeast(0.01f) else 1f
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                },
            ) { drawMedal(item.kind, item.tier, earned = true, secret = false, sweep = sweep.value, logo = logo) }
            Spacer(Modifier.height(22.dp))
            Column(
                Modifier.graphicsLayer { alpha = words.value; translationY = (1f - words.value) * 16.dp.toPx() }
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite; contentDescription = "${item.title}. ${item.reason}" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(item.title, color = TsuyokuColors.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(item.reason, color = TsuyokuColors.Muted, fontSize = 16.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

/** After several, they line up so you see them all at once. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LineUp(items: List<Celebration>, reduce: Boolean) {
    val appear = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) appear.animateTo(1f, tween(500, easing = FastOutSlowInEasing)) }
    // Centred between the counter row and the Done button; scrolls if a long list ever needs it.
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 56.dp, bottom = 96.dp), contentAlignment = Alignment.Center) {
    Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("${items.size} new", color = TsuyokuColors.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(16.dp), maxItemsInEachRow = 3) {
            items.forEachIndexed { i, it ->
                val t = ((appear.value * (items.size + 2) - i) / 2f).coerceIn(0f, 1f)
                Column(
                    Modifier.width(96.dp).graphicsLayer { alpha = t; translationY = (1f - t) * 30.dp.toPx() }.semantics(mergeDescendants = true) {},
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BadgeMedal(it.kind, it.tier, earned = true, size = 64.dp)
                    Text(it.title, color = TsuyokuColors.White, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 2)
                }
            }
        }
    }
    }
}
