package com.tsuyoku.ui.main

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.tsuyoku.ui.components.AppTab
import com.tsuyoku.ui.components.TabBar
import com.tsuyoku.ui.components.rememberReduceMotion
import com.tsuyoku.ui.theme.appBackground
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs

/** The spring every tab change rides on: interruptible, slightly bouncy, settles fast. */
private val TabSpring = spring<Float>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)

/**
 * The four tabs under one floating nav. All four stay composed (state is kept, nothing rebuilds
 * on a switch) side by side in a pager: swipe between them with your finger and its velocity, or
 * tap the nav, which drives the same interruptible spring, so fast repeated taps redirect it
 * mid-flight instead of queueing. Inner horizontal gestures (Home's slot swipe, the water bottles)
 * are handled by those elements first. Pages ease in with a slight parallax and scale; a light
 * haptic marks each settled change.
 */
/** True while this tab is the one on screen (pages stay composed off screen). */
val LocalTabVisible = androidx.compose.runtime.compositionLocalOf { true }

@Composable
fun MainScreen(
    requestedTab: AppTab?,
    onTabHandled: () -> Unit,
    content: @Composable (tab: AppTab, select: (AppTab) -> Unit) -> Unit,
) {
    val pager = rememberPagerState { AppTab.entries.size }
    val scope = rememberCoroutineScope()
    val reduce = rememberReduceMotion()
    val view = LocalView.current

    // A tap on a tab ticks at once (every tap, even while a slide is still running); a swipe
    // ticks when its tab settles.
    var tapped by remember { mutableStateOf(false) }
    fun select(tab: AppTab, haptic: Boolean = false) {
        if (haptic) { com.tsuyoku.ui.components.Haptics.tick(view); tapped = true }
        scope.launch {
            if (reduce) pager.scrollToPage(tab.ordinal) else pager.animateScrollToPage(tab.ordinal, animationSpec = TabSpring)
        }
    }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            pager.scrollToPage(requestedTab.ordinal)
            onTabHandled()
        }
    }
    BackHandler(enabled = pager.targetPage != AppTab.HOME.ordinal) { select(AppTab.HOME) }

    // Light tick each time a tab settles.
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.distinctUntilChanged().drop(1).collect {
            if (tapped) tapped = false else com.tsuyoku.ui.components.Haptics.tick(view)
        }
    }

    // The nav rises in once (mockup: `up .6s` on a spring).
    val navRise = remember { Animatable(if (reduce) 0f else 1f) }
    LaunchedEffect(Unit) { if (!reduce) navRise.animateTo(0f, com.tsuyoku.ui.theme.tsuSpring()) }

    val perchHost = remember(view) { com.tsuyoku.ui.components.PerchHost(view) }
    androidx.compose.runtime.CompositionLocalProvider(com.tsuyoku.ui.components.LocalPerchHost provides perchHost) {
    Box(Modifier.fillMaxSize().appBackground()) {
        HorizontalPager(
            state = pager,
            beyondViewportPageCount = AppTab.entries.size,
            flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = TabSpring),
            key = { AppTab.entries[it].name },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val tab = AppTab.entries[page]
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    if (!reduce) {
                        // Distance of this page from the centre, -1..1 while it slides.
                        val d = ((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                        // Parallax: content lags its page (pushed away from the centre, never into view).
                        translationX = -d * size.width * 0.12f
                        val s = 1f - 0.04f * abs(d)
                        scaleX = s; scaleY = s
                        alpha = 1f - 0.35f * abs(d)
                    }
                },
            ) {
                // Item 9: lets a tab stop sensors and loops while it isn't the one on screen.
                val visible = remember(page) { androidx.compose.runtime.derivedStateOf { pager.currentPage == page } }.value
                androidx.compose.runtime.CompositionLocalProvider(LocalTabVisible provides visible) { content(tab) { select(it) } }
            }
        }
        // Tsuyo roams the other tabs; Home has its own by the sky dial.
        // Roaming paused for now: Tsuyo stays on Home above the greeting.
        if (false) com.tsuyoku.ui.components.RoamingTsuyo(page = pager.settledPage, hidden = pager.currentPage == AppTab.HOME.ordinal || navRise.value > 0.5f || pager.isScrollInProgress, perches = perchHost)
        TabBar(
            position = { pager.currentPage + pager.currentPageOffsetFraction },
            onSelect = { select(it, haptic = true) },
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
}
