package com.tsuyoku.ui.components

import android.media.AudioManager
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * A horizontal wheel you drag: values sit on a drum bent away from you, the centre one large and
 * sharp, neighbours smaller, fainter, blurred and turned away. It flings with momentum and snaps
 * to each value, clicking (sound and a haptic tick) as every value passes the centre. Digits are
 * tabular so the spacing never jumps. With animations off it still scrolls, without blur or tilt.
 *
 * [values] are the choices in order; [label] formats one for display and for TalkBack.
 */
/** Rough width of a wheel label in ems: digits and letters about 0.62, marks like , . ′ ″ about 0.3. */
internal fun wheelLabelEms(text: String): Float = text.sumOf { c -> if (c.isLetterOrDigit()) 0.62 else 0.3 }.toFloat().coerceAtLeast(0.62f)

@Composable
fun <T> WheelPicker(
    values: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    itemWidth: Dp = 64.dp,
    height: Dp = 92.dp,
    description: String = "",
) {
    val context = LocalContext.current
    val view = LocalView.current
    val reduce = rememberReduceMotion()
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val startIndex = values.indexOf(selected).coerceAtLeast(0)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val fling = rememberSnapFlingBehavior(state)
    val latestSelect by rememberUpdatedState(onSelect)
    val density = LocalDensity.current
    val itemPx = with(density) { itemWidth.toPx() }
    // The longest label must fit its slot ("10,000" in a 92 dp slot): shrink the type, never clip it.
    val widest = remember(values) { values.maxOfOrNull { wheelLabelEms(label(it)) } ?: 1f }
    val fontSize = minOf(34f, itemWidth.value / widest).sp

    // The index nearest the centre (contentPadding centres item 0 at rest).
    val centre by remember {
        derivedStateOf { (state.firstVisibleItemIndex + (state.firstVisibleItemScrollOffset / itemPx).roundToInt()).coerceIn(0, values.lastIndex) }
    }
    // Click as each value passes the centre; report the value once it settles.
    LaunchedEffect(state, values) {
        snapshotFlow { centre }.distinctUntilChanged().drop(1).collect {
            audio?.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.35f)
            Haptics.tick(view)
        }
    }
    LaunchedEffect(state, values) {
        snapshotFlow { state.isScrollInProgress }.distinctUntilChanged().collect { moving ->
            if (!moving) values.getOrNull(centre)?.let { if (it != selected) latestSelect(it) }
        }
    }
    // Follow outside changes (e.g. clearing) when not being dragged.
    LaunchedEffect(selected) {
        val i = values.indexOf(selected)
        if (i >= 0 && i != centre && !state.isScrollInProgress) state.animateScrollToItem(i)
    }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                contentDescription = "$description ${label(values[centre])}${unit?.let { " $it" } ?: ""}"
                progressBarRangeInfo = ProgressBarRangeInfo(centre.toFloat(), 0f..values.lastIndex.toFloat(), values.size - 2)
                setProgress { target ->
                    val i = target.roundToInt().coerceIn(0, values.lastIndex)
                    latestSelect(values[i]); true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val side = (maxWidth - itemWidth) / 2
        // The centre window: a lime underline marks the chosen value.
        Box(
            Modifier.width(itemWidth).fillMaxHeight().drawBehind {
                val y = size.height - 18.dp.toPx()
                drawLine(TsuyokuColors.Lime, Offset(size.width * 0.2f, y), Offset(size.width * 0.8f, y), 3.dp.toPx())
            },
        )
        LazyRow(
            state = state,
            flingBehavior = fling,
            contentPadding = PaddingValues(horizontal = side),
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(values) { i, v ->
                // Distance from the centre in items (fractional while moving).
                val offset by remember {
                    derivedStateOf {
                        val info = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
                        if (info == null) 3f else {
                            val centrePx = (state.layoutInfo.viewportStartOffset + state.layoutInfo.viewportEndOffset) / 2f
                            (info.offset + info.size / 2f - centrePx) / itemPx
                        }
                    }
                }
                val d = abs(offset).coerceAtMost(3f)
                val near = 1f - (d / 3f)
                Box(
                    Modifier
                        .width(itemWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val s = 0.55f + 0.45f * near * near
                            scaleX = s; scaleY = s
                            alpha = 0.25f + 0.75f * near
                            if (!reduce) {
                                // Bend the row into a drum: turn away and sink toward the edges.
                                rotationY = (offset * 22f).coerceIn(-70f, 70f)
                                translationX = -offset * itemPx * (1 - cos(Math.toRadians((offset * 22.0).coerceIn(-70.0, 70.0))).toFloat()) * 0.9f
                                cameraDistance = 8 * density.density
                            }
                        }
                        .then(if (!reduce && Build.VERSION.SDK_INT >= 31 && d > 0.25f) Modifier.blur((d * 2.2f).dp) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    Box(
                        Modifier.fillMaxWidth().fillMaxHeight().clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {
                            // Tap a value to pick it (also confirms the starting value of an unset field).
                            scope.launch { state.animateScrollToItem(i) }
                            latestSelect(v)
                        },
                    )
                    Text(
                        label(v),
                        style = MaterialTheme.typography.displaySmall.copy(fontSize = fontSize, fontFeatureSettings = "tnum"),
                        color = if (d < 0.5f) TsuyokuColors.White else TsuyokuColors.Muted,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
        if (unit != null) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(unit, style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted, modifier = androidx.compose.ui.Modifier.height(14.dp))
            }
        }
    }
}
