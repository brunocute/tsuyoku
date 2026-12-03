package com.tsuyoku.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.tsuyoku.ui.components.AppTab
import com.tsuyoku.ui.components.TabBar
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.appBackground

private val Glide = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)

/**
 * The four tabs under one floating nav. Switching fades the new tab in while it slides 70 dp
 * from the side it lives on and scales up from 0.96 (fade 380 ms, movement 550 ms); the old one
 * does the reverse. Each tab keeps its saved state while you're away.
 */
@Composable
fun MainScreen(
    requestedTab: AppTab?,
    onTabHandled: () -> Unit,
    content: @Composable (tab: AppTab, select: (AppTab) -> Unit) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(AppTab.HOME) }
    val holder = rememberSaveableStateHolder()
    val reduce = rememberReduceMotion()
    val shift = with(LocalDensity.current) { 70.dp.roundToPx() }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            tab = requestedTab
            onTabHandled()
        }
    }
    BackHandler(enabled = tab != AppTab.HOME) { tab = AppTab.HOME }

    // The nav rises in once (mockup: `up .6s` on a spring).
    val navRise = remember { Animatable(if (reduce) 0f else 1f) }
    LaunchedEffect(Unit) { if (!reduce) navRise.animateTo(0f, com.tsuyoku.ui.theme.tsuSpring()) }

    Box(Modifier.fillMaxSize().appBackground()) {
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                if (reduce) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (fadeIn(tween(380)) +
                        slideInHorizontally(tween(550, easing = Glide)) { dir * shift } +
                        scaleIn(tween(550, easing = Glide), initialScale = 0.96f)) togetherWith
                        (fadeOut(tween(380)) +
                            slideOutHorizontally(tween(550, easing = Glide)) { -dir * shift } +
                            scaleOut(tween(550, easing = Glide), targetScale = 0.96f))
                }
            },
            label = "tabs",
        ) { shown ->
            holder.SaveableStateProvider(shown.name) {
                Box(Modifier.fillMaxSize()) { content(shown) { tab = it } }
            }
        }
        TabBar(
            current = tab,
            onSelect = { tab = it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
                .graphicsLayer {
                    translationY = navRise.value * 40.dp.toPx()
                    alpha = 1f - navRise.value
                },
        )
    }
}
