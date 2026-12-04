package com.tsuyoku.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tsuyoku.data.SaveErrors
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One short note at the bottom of the screen, optionally with an action such as Undo. */
data class Notice(val text: String, val action: String? = null, val id: Long = System.nanoTime(), val onAction: (() -> Unit)? = null)

/**
 * The app's single notice slot (FIXES.md item 8: Undo for adds and deletes, "couldn't save"
 * after a rollback). A new notice replaces the old one; each shows for [SHOW_MS].
 */
object Notices {
    const val SHOW_MS = 4_000L
    private val _current = MutableStateFlow<Notice?>(null)
    val current: StateFlow<Notice?> = _current

    fun show(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
        _current.value = Notice(text, action, onAction = onAction)
    }

    fun undo(text: String, onUndo: () -> Unit) = show(text, "Undo", onUndo)

    fun dismiss(id: Long) {
        if (_current.value?.id == id) _current.value = null
    }

    /** Words for a store's file name in "Couldn't save ...". */
    fun saveFailed(store: String): String = "Couldn't save your " + when (store) {
        "water" -> "water"
        "workouts" -> "workout"
        "runs" -> "walk or run"
        "settings" -> "settings change"
        "profile" -> "details"
        else -> "change"
    } + ". It was undone; try again."
}

/**
 * Deletes a file that belongs to something just deleted (a set's recording, a run's raw log)
 * only once Undo can no longer bring the item back, and only if it's still gone.
 */
fun deleteFileAfterUndo(scope: kotlinx.coroutines.CoroutineScope, file: java.io.File, stillGone: () -> Boolean) {
    scope.launch {
        delay(Notices.SHOW_MS + 1_500)
        if (stillGone()) file.delete()
    }
}

/** Draws [Notices.current] above the nav pill, and turns save failures into notices. */
@Composable
fun NoticeHost() = Box(Modifier.fillMaxSize()) { NoticeBar() }

@Composable
private fun BoxScope.NoticeBar() {
    val notice by Notices.current.collectAsState()
    val view = LocalView.current
    LaunchedEffect(Unit) {
        SaveErrors.events.collect {
            Haptics.warning(view)
            Notices.show(Notices.saveFailed(it))
        }
    }
    LaunchedEffect(notice?.id) {
        val n = notice ?: return@LaunchedEffect
        delay(Notices.SHOW_MS)
        Notices.dismiss(n.id)
    }
    val reduce = rememberReduceMotion()
    AnimatedVisibility(
        visible = notice != null,
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = NavClearance - 8.dp),
        enter = if (reduce) fadeIn(tween(120)) else slideInVertically(tween(220)) { it } + fadeIn(tween(220)),
        exit = if (reduce) fadeOut(tween(120)) else slideOutVertically(tween(180)) { it } + fadeOut(tween(180)),
    ) {
        val n = notice ?: return@AnimatedVisibility
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .background(Color(0xF0181826), RoundedCornerShape(18.dp))
                .padding(start = 18.dp, end = 6.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(n.text, style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
            if (n.action != null) Box(
                Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) {
                    Haptics.tap(view)
                    Notices.dismiss(n.id)
                    n.onAction?.invoke()
                }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text(n.action, style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.Lime) }
        }
    }
}
