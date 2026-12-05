package com.tsuyoku.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * The hand-held timer for holds (dead hang, plank, wall sit) when the camera isn't used: you
 * press Start as you begin and Stop as you let go. Pure, so it is tested without a clock.
 */
class HoldClock(startedAtMs: Long? = null, private var stoppedSec: Int = 0) {
    var startedAtMs: Long? = startedAtMs
        private set

    val running get() = startedAtMs != null

    /** Whole seconds held so far, at [nowMs]. */
    fun seconds(nowMs: Long): Int = startedAtMs?.let { stoppedSec + ((nowMs - it).coerceAtLeast(0) / 1000).toInt() } ?: stoppedSec

    fun start(nowMs: Long) { if (startedAtMs == null) startedAtMs = nowMs }

    /** Stops and returns the total seconds. */
    fun stop(nowMs: Long): Int { stoppedSec = seconds(nowMs); startedAtMs = null; return stoppedSec }

    fun clear() { startedAtMs = null; stoppedSec = 0 }
}

/**
 * Start / Stop timer row for logging a hold by hand. [onTime] gets the seconds each time it
 * stops. Survives rotation. Labelled "Timed by you", never as camera timed.
 */
@Composable
fun HoldTimer(onTime: (Int) -> Unit, modifier: Modifier = Modifier) {
    var startedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var stoppedSec by rememberSaveable { mutableStateOf(0) }
    var now by androidx.compose.runtime.remember { mutableLongStateOf(System.currentTimeMillis()) }
    val clock = HoldClock(startedAt, stoppedSec)
    LaunchedEffect(startedAt) {
        while (startedAt != null) { now = System.currentTimeMillis(); delay(200) }
    }
    val sec = clock.seconds(now)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "%d:%02d".format(sec / 60, sec % 60),
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp),
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (clock.running) {
            SecondaryButton("Stop", onClick = {
                val t = System.currentTimeMillis()
                val total = clock.stop(t)
                startedAt = null; stoppedSec = total; now = t
                onTime(total)
            }, height = 44.dp)
        } else {
            SecondaryButton(if (sec == 0) "Start timer" else "Go on", onClick = {
                val t = System.currentTimeMillis()
                clock.start(t); startedAt = t; now = t
            }, height = 44.dp)
            if (sec > 0) SecondaryButton("Reset", onClick = { stoppedSec = 0 }, height = 44.dp)
        }
    }
    Text("Timed by you, not the camera.", style = MaterialTheme.typography.bodySmall, color = com.tsuyoku.ui.theme.TsuyokuColors.Muted)
}
