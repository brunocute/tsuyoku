package com.tsuyoku.run

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuyoku.MainActivity
import com.tsuyoku.appContainer
import com.tsuyoku.data.Calories
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.formatDuration
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.theme.TsuyokuColors
import com.tsuyoku.ui.theme.TsuyokuTheme
import kotlinx.coroutines.launch

/**
 * Live walk/run stats over the lock screen (FIXES.md item 3): current and average min/km,
 * distance, time and calories, large, with Pause/Resume and a hold-to-stop. No map, no
 * navigation: nothing else in the app is reachable until the phone is unlocked, and it closes
 * itself once it is.
 *
 * Shown by a full-screen intent that [RunService] posts when the screen wakes on the lock screen
 * during a recording, so it also appears after Home or another app. Where Android refuses
 * full-screen intents (Android 14+, setting off), the public notification shows the same stats.
 */
class LockStatsActivity : ComponentActivity() {
    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(false)
        }
        // Dim, to save battery; the screen still times out as usual.
        window.attributes = window.attributes.apply { screenBrightness = 0.12f }
        registerReceiverCompat(unlocked, IntentFilter(Intent.ACTION_USER_PRESENT))
        setContent {
            TsuyokuTheme {
                LockStats(
                    onStopped = {
                        // The app opens behind the lock screen, so the finish animation plays on unlock.
                        startActivity(
                            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "run")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        )
                        finish()
                    },
                    onBack = {
                        val keyguard = getSystemService(KeyguardManager::class.java)
                        if (Build.VERSION.SDK_INT >= 26) keyguard?.requestDismissKeyguard(this, null) else finish()
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        visible = true
        getSystemService(NotificationManager::class.java).cancel(RunService.LOCK_NOTIFICATION_ID)
        // Opened from recents or after unlocking: the app itself is the place for that.
        if (getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true) finish()
    }

    override fun onPause() {
        super.onPause()
        visible = false
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(unlocked) }
        visible = false
        super.onDestroy()
    }

    companion object {
        /** True while it's on screen (the service then doesn't post it again). */
        @Volatile var visible = false
    }
}

private fun Context.registerReceiverCompat(receiver: BroadcastReceiver, filter: IntentFilter) {
    if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(receiver, filter)
}

@Composable
private fun LockStats(onStopped: () -> Unit, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val s by context.appContainer.runSession.snapshot.collectAsState()
    val recording = s.state == RunState.RUNNING || s.state == RunState.PAUSED
    val wasRecording = remember { booleanArrayOf(false) }
    LaunchedEffect(recording) {
        if (recording) wasRecording[0] = true
        else if (wasRecording[0]) onStopped()
    }
    BackHandler(onBack = onBack)
    Column(
        Modifier.fillMaxSize().background(TsuyokuColors.Ink).statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (s.state == RunState.PAUSED) "${s.kind.label} paused" else s.kind.doing,
                style = MaterialTheme.typography.titleMedium,
                color = if (s.state == RunState.PAUSED) TsuyokuColors.Muted else TsuyokuColors.Lime,
                modifier = Modifier.weight(1f),
            )
            Text(s.quality, style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.Muted)
        }
        Spacer(Modifier.weight(0.2f))
        Big(RunMath.formatPace(s.currentPace), "min per ${com.tsuyoku.data.Units.distUnit} now", 84)
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f)) { Big(RunMath.formatPace(s.averagePace), "average min per ${com.tsuyoku.data.Units.distUnit}", 44) }
            Box(Modifier.weight(1f)) { Big(RunMath.formatKm(s.distanceM), com.tsuyoku.data.Units.distUnit, 44) }
        }
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f)) { Big(formatDuration(s.activeMs), "time", 44) }
            Box(Modifier.weight(1f)) { Big(s.kcal?.let { Calories.format(it).removePrefix("about ") } ?: "–", "active, estimate", 44) }
        }
        s.ghost?.let { g ->
            // Item 11: the race in one line, lime while you lead.
            Text(
                g.line(), style = MaterialTheme.typography.titleMedium, maxLines = 2,
                color = if ((g.resultS ?: 0) > 0 || (g.resultS == null && g.leader > 0)) TsuyokuColors.Lime else TsuyokuColors.White,
            )
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (s.state == RunState.RUNNING) {
                SecondaryButton("Pause", onClick = { RunService.send(context, RunService.ACTION_PAUSE) }, modifier = Modifier.weight(1f).fillMaxHeight(), height = 64.dp)
            } else {
                SecondaryButton("Resume", onClick = { RunService.send(context, RunService.ACTION_RESUME) }, modifier = Modifier.weight(1f).fillMaxHeight(), height = 64.dp)
            }
            HoldToStop(Modifier.weight(1f).fillMaxHeight()) { RunService.send(context, RunService.ACTION_STOP) }
        }
        Text("Unlock for the map and everything else.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
    }
}

@Composable
private fun Big(value: String, label: String, sizeSp: Int) {
    Column {
        Text(value, fontSize = sizeSp.sp, lineHeight = (sizeSp * 1.05).sp, fontWeight = FontWeight.Bold, color = TsuyokuColors.White, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.Muted)
    }
}

/** Stop that can't be hit by accident: hold for 1.5 s while it fills; letting go early cancels. */
@Composable
private fun HoldToStop(modifier: Modifier, onStop: () -> Unit) {
    val fill = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        modifier
            .clip(Corners.Card)
            .border(2.dp, TsuyokuColors.Lime, Corners.Card)
            .semantics {
                contentDescription = "Stop and save. Hold for a second and a half"
                onClick(label = "Stop and save") { onStop(); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        fill.animateTo(1f, tween(1_500, easing = LinearEasing))
                        onStop()
                    }
                    tryAwaitRelease()
                    if (fill.value < 1f) {
                        job.cancel()
                        scope.launch { fill.animateTo(0f, tween(200)) }
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(TsuyokuColors.Lime, size = Size(size.width * fill.value, size.height)) })
        Text(
            if (fill.value > 0f) "Keep holding…" else "Hold to stop",
            style = MaterialTheme.typography.titleSmall,
            color = if (fill.value > 0.5f) TsuyokuColors.Ink else TsuyokuColors.White,
        )
    }
}
