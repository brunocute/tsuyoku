package com.tsuyoku.run

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.SavedRun
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.components.formatDuration
import com.tsuyoku.ui.components.GroupHeading
import com.tsuyoku.ui.components.Panel
import com.tsuyoku.ui.components.ScreenPadding
import com.tsuyoku.ui.components.Stat
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.InkCard
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.theme.TsuyokuColors
import androidx.compose.foundation.layout.width
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.cos

/**
 * Run tracker screen. [map] draws the live route: the 3D MapLibre map by default, or
 * [RouteSketch] for an offline drawing.
 */
@Composable
fun RunScreen(
    onBack: () -> Unit,
    map: @Composable (snapshot: RunSnapshot, locationGranted: Boolean, modifier: Modifier) -> Unit =
        { s, granted, m -> RunMap(s, granted, m) },
) {
    val context = LocalContext.current
    val container = context.appContainer
    val snapshot by container.runSession.snapshot.collectAsStateWithLifecycle()
    val runs by container.runs.log.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var hasLocation by remember { mutableStateOf(hasFineLocation(context)) }
    var coarseOnly by remember { mutableStateOf(false) }
    // After a denial Android may stop showing the dialog ("don't ask again"); then only Settings can grant it.
    var blocked by remember { mutableStateOf(false) }
    var locationOn by remember { mutableStateOf(isLocationEnabled(context)) }
    var startWhenGranted by remember { mutableStateOf(false) }

    fun beginRun() {
        if (!isLocationEnabled(context)) {
            locationOn = false
            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            return
        }
        container.runSession.clearFinished()
        RunService.send(context, RunService.ACTION_START)
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        hasLocation = result[Manifest.permission.ACCESS_FINE_LOCATION] == true || hasFineLocation(context)
        coarseOnly = !hasLocation && result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        blocked = !hasLocation && !coarseOnly && context.findActivity()?.let {
            !ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.ACCESS_FINE_LOCATION)
        } == true
        if (hasLocation && startWhenGranted) beginRun()
        startWhenGranted = false
    }

    fun requestLocation(thenStart: Boolean) {
        if (blocked) {
            openAppSettings(context)
            return
        }
        startWhenGranted = thenStart
        val perms = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    // Ask as soon as the screen opens, so the map can show where you are before you start.
    LaunchedEffect(Unit) { if (!hasLocation) requestLocation(thenStart = false) }

    // Coming back from Settings: pick up a permission or location switch changed there.
    LifecycleResumeEffect(Unit) {
        hasLocation = hasFineLocation(context)
        if (hasLocation) {
            coarseOnly = false
            blocked = false
        }
        locationOn = isLocationEnabled(context)
        onPauseOrDispose { }
    }

    fun startRun() {
        if (!hasLocation) requestLocation(thenStart = true) else beginRun()
    }

    ScreenScaffold(title = "Run", onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = ScreenPadding,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Map on top, then the ink card with the live numbers and the run controls.
            item { map(snapshot, hasLocation, Modifier.fillMaxWidth().height(300.dp).clip(Corners.Card)) }

            item {
                InkCard(spacing = 8.dp) {
                    LiveStats(snapshot)
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (snapshot.state) {
                            RunState.IDLE, RunState.FINISHED -> PrimaryButton(
                                if (snapshot.state == RunState.FINISHED) "Start another run" else "Start run",
                                onClick = ::startRun,
                                modifier = Modifier.weight(1f),
                            )
                            RunState.RUNNING -> {
                                SecondaryButton("Pause", onClick = { RunService.send(context, RunService.ACTION_PAUSE) }, modifier = Modifier.weight(1f), height = 54.dp)
                                StopButton(context, Modifier.weight(1f))
                            }
                            RunState.PAUSED -> {
                                SecondaryButton("Resume", onClick = { RunService.send(context, RunService.ACTION_RESUME) }, modifier = Modifier.weight(1f), height = 54.dp)
                                StopButton(context, Modifier.weight(1f))
                            }
                        }
                    }
                    if (snapshot.state == RunState.FINISHED) {
                        Text(
                            "Run saved: ${RunMath.formatKm(snapshot.distanceM)} km in ${formatDuration(snapshot.activeMs)}.",
                            color = TsuyokuColors.BarIdle,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            item {
                when {
                    snapshot.error != null -> Notice(snapshot.error!!)
                    coarseOnly -> Notice("Only approximate location was granted. Distance needs precise location: turn on \"Use precise location\" for Tsuyoku.", "Settings") {
                        openAppSettings(context)
                    }
                    blocked -> Notice("Location permission is off for Tsuyoku. Allow it in Settings to track runs.", "Settings") {
                        openAppSettings(context)
                    }
                    !hasLocation -> Notice("Tsuyoku needs your precise location to track distance and pace. It stays on this phone.", "Allow") {
                        requestLocation(thenStart = false)
                    }
                    !locationOn && snapshot.state != RunState.RUNNING -> Notice("Location is turned off on this phone.", "Turn on") {
                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    }
                }
            }

            item { GroupHeading("Saved runs") }
            if (runs.runs.isEmpty()) {
                item { Text("Finished runs are saved here.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White.copy(alpha = 0.85f)) }
            }
            items(runs.runs.sortedByDescending { it.startedAtMs }, key = { it.id }) { run ->
                SavedRunRow(run, onDelete = { scope.launch { container.runs.delete(run.id) } })
            }
        }
    }
}

@Composable
private fun StopButton(context: Context, modifier: Modifier) {
    PrimaryButton("Stop and save", onClick = { RunService.send(context, RunService.ACTION_STOP) }, modifier = modifier)
}

@Composable
private fun LiveStats(s: RunSnapshot) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            when (s.state) {
                RunState.IDLE -> "Ready"
                RunState.RUNNING -> "Running"
                RunState.PAUSED -> "Paused"
                RunState.FINISHED -> "Finished"
            },
            style = MaterialTheme.typography.titleSmall,
            color = if (s.state == RunState.RUNNING) TsuyokuColors.BarIdle else TsuyokuColors.Muted,
        )
        // Distance leads, like the rep count on the other cards; time and pace roll beside it.
        Row(verticalAlignment = Alignment.Bottom) {
            RollingNumber(RunMath.formatKm(s.distanceM), MaterialTheme.typography.displayLarge, color = TsuyokuColors.White)
            Text(" km", style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 10.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Stat(formatDuration(s.activeMs), "time", Modifier.weight(1f))
            Stat(RunMath.formatPace(s.averagePace), "average per km", Modifier.weight(1f))
            Stat(RunMath.formatPace(s.currentPace), "now per km", Modifier.weight(1f))
        }
        if (s.state == RunState.RUNNING || s.state == RunState.PAUSED) {
            Spacer(Modifier.height(8.dp))
            Text(
                "GPS accurate to ${s.lastAccuracyM?.toInt() ?: "?"} m. ${s.acceptedFixes} points kept, ${s.rejectedFixes} filtered" +
                    (s.lastRejectReason?.let { " (last: $it)" } ?: "") + ".",
                style = MaterialTheme.typography.bodySmall,
                color = TsuyokuColors.Muted,
            )
        }
    }
}

@Composable
private fun Notice(text: String, actionLabel: String = "Settings", onFix: (() -> Unit)? = null) {
    Panel(color = TsuyokuColors.Deep) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
            if (onFix != null) {
                PrimaryButton(actionLabel, onClick = onFix, modifier = Modifier.padding(start = 12.dp).width(120.dp), height = 44.dp)
            }
        }
    }
}

@Composable
private fun SavedRunRow(run: SavedRun, onDelete: () -> Unit) {
    val format = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).background(TsuyokuColors.Ink, Corners.Card).padding(start = 18.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            RunMath.formatKm(run.distanceM),
            style = MaterialTheme.typography.headlineMedium,
            color = TsuyokuColors.White,
            modifier = Modifier.widthIn(min = 72.dp).padding(end = 12.dp),
        )
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(
                "km in ${formatDuration(run.activeDurationMs)}, ${RunMath.formatPace(RunMath.paceSecPerKm(run.distanceM, run.activeDurationMs))} per km",
                style = MaterialTheme.typography.titleMedium,
                color = TsuyokuColors.White,
            )
            Text(
                Instant.ofEpochMilli(run.startedAtMs).atZone(ZoneId.systemDefault()).format(format),
                style = MaterialTheme.typography.bodySmall,
                color = TsuyokuColors.Muted,
            )
        }
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete run", tint = TsuyokuColors.Muted) }
    }
}

/** Offline route preview: equirectangular projection of the recorded segments. */
@Composable
fun RouteSketch(segments: List<List<RunPoint>>, modifier: Modifier = Modifier) {
    val points = segments.flatten()
    val routeColor = TsuyokuColors.BarIdle
    val dotColor = TsuyokuColors.White
    Box(modifier.background(TsuyokuColors.Ink, Corners.Card), contentAlignment = Alignment.Center) {
        if (points.size < 2) {
            Text(
                "Your route appears here once GPS has a fix and you start moving.",
                color = TsuyokuColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp),
            )
            return@Box
        }
        Canvas(Modifier.fillMaxSize().padding(16.dp)) {
            val midLat = points.map { it.lat }.average()
            val kx = cos(Math.toRadians(midLat))
            val xs = points.map { it.lon * kx }
            val ys = points.map { it.lat }
            val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
            val span = maxOf(maxX - minX, maxY - minY).coerceAtLeast(1e-6)
            val scale = minOf(size.width, size.height) / span
            val ox = (size.width - (maxX - minX) * scale) / 2
            val oy = (size.height - (maxY - minY) * scale) / 2
            fun project(p: RunPoint) = Offset(
                (ox + (p.lon * kx - minX) * scale).toFloat(),
                (oy + (maxY - p.lat) * scale).toFloat(),
            )
            for (segment in segments.filter { it.size >= 2 }) {
                val path = Path().apply {
                    moveTo(project(segment.first()).x, project(segment.first()).y)
                    segment.drop(1).forEach { project(it).let { o -> lineTo(o.x, o.y) } }
                }
                drawPath(path, routeColor, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            drawCircle(dotColor, 7.dp.toPx(), project(points.last()))
        }
    }
}

private fun hasFineLocation(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

private fun openAppSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun isLocationEnabled(context: Context): Boolean =
    (context.getSystemService(Context.LOCATION_SERVICE) as LocationManager).isLocationEnabled
