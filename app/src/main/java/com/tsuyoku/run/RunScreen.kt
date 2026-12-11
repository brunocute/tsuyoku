package com.tsuyoku.run

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.tsuyoku.appContainer
import com.tsuyoku.data.ActivityKind
import com.tsuyoku.data.Calories
import com.tsuyoku.data.SavedRun
import com.tsuyoku.ui.components.Corners
import com.tsuyoku.ui.components.IconPaths
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.RollingNumber
import com.tsuyoku.ui.components.RoundIconButton
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.components.TsuDialog
import com.tsuyoku.ui.components.formatDuration
import com.tsuyoku.ui.components.glass
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Run tracker. Before a run: a full-screen map with your live position and accuracy circle,
 * and a bottom sheet with Start, notices and saved runs. While running: a dimmed, map-free stats
 * screen to save battery (Show map brings the map back), which also shows over the lock screen.
 * Tapping a saved run shows its route, calories and "Export raw GPS log".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunScreen(onBack: () -> Unit, autoStart: Boolean = false, startKind: ActivityKind? = null, showRun: String? = null) {
    val context = LocalContext.current
    val container = context.appContainer
    val snapshot by container.runSession.snapshot.collectAsStateWithLifecycle()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    // Picked before starting; opened from a Walk shortcut or the detection prompt, that kind is preselected.
    var kind by rememberSaveable { mutableStateOf(startKind ?: settings.lastActivityKind) }
    fun pickKind(k: ActivityKind) {
        kind = k
        scope0(container) { container.settings.update { it.copy(lastActivityKind = k) } }
    }
    val runs by container.runs.log.collectAsStateWithLifecycle()
    val profile by container.profile.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var hasLocation by remember { mutableStateOf(hasFineLocation(context)) }
    var coarseOnly by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf(false) }
    var locationOn by remember { mutableStateOf(isLocationEnabled(context)) }
    var startWhenGranted by remember { mutableStateOf(false) }
    var batteryFree by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    var checkpoint by remember { mutableStateOf(RunFiles.readCheckpoint(context)) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(showRun) }
    var showMapWhileRunning by rememberSaveable { mutableStateOf(false) }
    var debug by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(CameraMode.FOLLOW) }
    var lastFollowMode by rememberSaveable { mutableStateOf(CameraMode.FOLLOW) }
    var recenterTick by remember { mutableIntStateOf(0) }
    var waitingMessage by remember { mutableStateOf(false) }
    // Item 11: a past walk or run to race, picked before starting.
    var ghostId by rememberSaveable { mutableStateOf<String?>(null) }
    var pickGhost by remember { mutableStateOf(false) }

    val active = snapshot.state == RunState.RUNNING || snapshot.state == RunState.PAUSED
    // Before a run, the screen listens for location itself (the service only runs during a run).
    val screenFix = rememberScreenLocation(enabled = hasLocation && !active)

    fun beginRun() {
        if (!isLocationEnabled(context)) {
            locationOn = false
            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            return
        }
        container.runSession.clearFinished()
        selected = null
        showMapWhileRunning = false
        if (settings.lastActivityKind != kind) scope0(container) { container.settings.update { it.copy(lastActivityKind = kind) } }
        RunService.send(context, RunService.ACTION_START, kind, ghostId = ghostId?.takeIf { id -> runs.runs.any { it.id == id } })
        ghostId = null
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
        if (blocked) { openAppSettings(context); return }
        startWhenGranted = thenStart
        val perms = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    LifecycleResumeEffect(Unit) {
        hasLocation = hasFineLocation(context)
        if (hasLocation) { coarseOnly = false; blocked = false }
        locationOn = isLocationEnabled(context)
        batteryFree = isIgnoringBatteryOptimizations(context)
        checkpoint = RunFiles.readCheckpoint(context)
        onPauseOrDispose { }
    }
    // A run picked up again (or a new one started): the interrupted-run card goes away.
    LaunchedEffect(active) { if (active) checkpoint = null }

    fun startRun() { if (!hasLocation) requestLocation(thenStart = true) else beginRun() }

    // Opened from the detection notification: start straight away, unless a run is already going
    // or an interrupted one is waiting (never a second run).
    var autoStarted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(autoStart) {
        if (autoStart && !autoStarted && snapshot.state != RunState.RUNNING && snapshot.state != RunState.PAUSED && RunFiles.readCheckpoint(context) == null) {
            autoStarted = true
            startRun()
        }
    }

    val position = if (active) snapshot.position ?: screenFix?.point else screenFix?.point ?: snapshot.position
    val accuracy = if (active) snapshot.accuracyM else screenFix?.accuracy
    fun recenter() {
        if (position == null) {
            waitingMessage = true
        } else {
            mode = lastFollowMode
            recenterTick++
        }
    }
    LaunchedEffect(waitingMessage) { if (waitingMessage) { kotlinx.coroutines.delay(2_500); waitingMessage = false } }

    // Running: the dimmed stats screen replaces the map unless you ask for the map.
    if (active && !showMapWhileRunning) {
        RunningStats(snapshot, profileMissing = profile.missing().isNotEmpty(), onShowMap = { showMapWhileRunning = true }, onBack = onBack)
        return
    }

    val selectedRun = runs.runs.firstOrNull { it.id == selected }
    var showGpsLine by remember(selected) { mutableStateOf(false) }
    val sheet = rememberBottomSheetScaffoldState(rememberStandardBottomSheetState(initialValue = SheetValue.PartiallyExpanded, skipHiddenState = true))
    BackHandler(enabled = selected != null) { selected = null }
    val density = LocalDensity.current
    // Taller before starting, for the walk / brisk walk / run chips above Start.
    val peek = if (active) 300.dp else 372.dp

    BottomSheetScaffold(
        scaffoldState = sheet,
        sheetPeekHeight = peek,
        sheetContainerColor = TsuyokuColors.Ink,
        sheetContentColor = TsuyokuColors.White,
        sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = TsuyokuColors.Ink,
        sheetContent = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState()).navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (selectedRun != null) {
                    SavedRunDetail(selectedRun, showGpsLine, { showGpsLine = it }, profile, runs.runs, canRace = !active && Ghost(selectedRun).usable, onRace = {
                        ghostId = selectedRun.id; selected = null
                    }, onClose = { selected = null }, onExport = { exportLog(context, selectedRun) }, onReplay = {
                        com.tsuyoku.ui.finish.FinishShow.requests.value = com.tsuyoku.ui.finish.FinishShow.Request(
                            selectedRun, com.tsuyoku.run.FinishLines.pick(selectedRun, runs.runs), replay = true,
                        )
                    }, onDelete = {
                        val gone = selectedRun
                        scope.launch { container.runs.delete(gone.id) }
                        com.tsuyoku.ui.components.Notices.undo("Deleted ${gone.kind.noun}") { container.appScope.launch { container.runs.restore(gone) } }
                        // Its raw GPS log goes too, once Undo can't bring it back.
                        gone.rawLogFile?.let { f ->
                            com.tsuyoku.ui.components.deleteFileAfterUndo(container.appScope, RunFiles.log(context, f)) {
                                container.runs.log.value.runs.none { it.id == gone.id }
                            }
                        }
                        selected = null
                    })
                } else {
                    LiveStats(snapshot, debug, onToggleDebug = { debug = !debug }, gpsReady = screenFix?.ready == true)
                    if (!active) KindPicker(kind, onPick = ::pickKind)
                    if (!active) GhostChoice(runs.runs.firstOrNull { it.id == ghostId }, hasAny = runs.runs.any { Ghost(it).usable },
                        onPick = { pickGhost = true }, onClear = { ghostId = null })
                    snapshot.ghost?.takeIf { active || snapshot.state == RunState.FINISHED }?.let { GhostBanner(it) }
                    snapshot.suggestion?.takeIf { active }?.let { SuggestKind(snapshot.kind, it, context) }
                    Controls(snapshot, kind, onStart = ::startRun, onShowStats = { showMapWhileRunning = false }, context = context)
                    if (snapshot.state == RunState.FINISHED) {
                        Text(
                            "${snapshot.kind.label} saved: ${RunMath.formatKm(snapshot.distanceM)} km in ${formatDuration(snapshot.activeMs)}" +
                                (snapshot.kcal?.let { ", ${Calories.format(it)}" } ?: "") + ".",
                            color = TsuyokuColors.BarIdle, style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Notices(
                        snapshot = snapshot, checkpoint = checkpoint.takeIf { !active }, coarseOnly = coarseOnly, blocked = blocked,
                        hasLocation = hasLocation, locationOn = locationOn, batteryFree = batteryFree, context = context,
                        onRequestLocation = { requestLocation(false) },
                        onResumeSaved = { RunService.send(context, RunService.ACTION_RESUME_SAVED); checkpoint = null },
                        onSaveSaved = {
                            checkpoint?.let { cp ->
                                scope.launch { container.runs.add(RunFiles.runFrom(cp, RunCalories.forCheckpoint(cp, profile), container.runs.log.value.runs)) }
                                RunFiles.clearCheckpoint(context)
                            }
                            checkpoint = null
                        },
                        onDiscardSaved = { confirmDiscard = true },
                    )
                    Text("Saved walks and runs", style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White, modifier = Modifier.padding(top = 4.dp))
                    if (runs.runs.isEmpty()) {
                        Text("Finished walks and runs are saved here.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.Muted)
                    }
                    runs.runs.sortedByDescending { it.startedAtMs }.forEach { run ->
                        SavedRunRow(run, profile) { selected = run.id }
                    }
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            RunMap(
                segments = selectedRun?.let { if (showGpsLine) it.segments else it.shownSegments } ?: snapshot.segments,
                position = if (selectedRun != null) null else position,
                accuracyM = accuracy,
                headingDeg = snapshot.headingDeg,
                mode = mode,
                onPanned = { if (mode != CameraMode.FREE) lastFollowMode = mode; mode = CameraMode.FREE },
                fitRoute = selectedRun != null,
                bottomPaddingPx = with(density) { peek.roundToPx() },
                recenterTick = recenterTick,
                modifier = Modifier.fillMaxSize(),
                ghostRoute = when {
                    selectedRun != null -> emptyList()
                    active -> snapshot.ghostRoute
                    else -> runs.runs.firstOrNull { it.id == ghostId }?.segments ?: emptyList()
                },
                ghostPosition = if (selectedRun == null && active) snapshot.ghost?.ghostPosition else null,
            )
            // Top bar over the map.
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RoundIconButton(IconPaths.BACK, "Back", onClick = onBack, dark = true)
                Box(Modifier.weight(1f))
                if (selectedRun == null) {
                    MapChip(
                        text = if (mode == CameraMode.NORTH_UP || (mode == CameraMode.FREE && lastFollowMode == CameraMode.NORTH_UP)) "North up" else "Follow",
                        description = "Camera: ${if (mode == CameraMode.NORTH_UP) "north up" else "follow direction"}. Switch",
                    ) {
                        val next = if (mode == CameraMode.NORTH_UP || (mode == CameraMode.FREE && lastFollowMode == CameraMode.NORTH_UP)) CameraMode.FOLLOW else CameraMode.NORTH_UP
                        mode = next; lastFollowMode = next; recenterTick++
                    }
                    MapChip(text = "Re-center", description = "Re-center on my position") { recenter() }
                }
            }
            // While GPS looks for you before a walk or run: a plain note (no games).
            AnimatedVisibility(
                visible = !active && selectedRun == null && hasLocation && locationOn && screenFix == null && !waitingMessage,
                enter = fadeIn(tween(300)), exit = fadeOut(tween(300)),
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp),
            ) {
                Text(
                    "Finding your location…",
                    style = MaterialTheme.typography.titleSmall,
                    color = TsuyokuColors.White,
                    modifier = Modifier.background(TsuyokuColors.Ink.copy(alpha = 0.85f), Corners.Chip).padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            AnimatedVisibility(waitingMessage, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp)) {
                Text(
                    "Waiting for GPS",
                    style = MaterialTheme.typography.titleSmall,
                    color = TsuyokuColors.Ink,
                    modifier = Modifier.background(TsuyokuColors.Lime, Corners.Chip).padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }

    if (pickGhost) {
        val here = position
        val options = remember(runs.runs, here == null) { GhostRace.suggestions(runs.runs, here) }
        TsuDialog(title = "Race a ghost", onDismiss = { pickGhost = false }, confirmText = "Cancel") {
            Text(
                "Pick a past walk or run. Its ghost sets off when you press Start and moves exactly as you did then; you see who's ahead as you go.",
                style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.BarIdle,
            )
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.take(30).forEach { (r, away) ->
                    GhostOption(r, away) { ghostId = r.id; pickGhost = false }
                }
            }
        }
    }

    if (confirmDiscard) {
        TsuDialog(
            title = "Discard the interrupted run?",
            onDismiss = { confirmDiscard = false },
            confirmText = "Discard",
            dismissText = "Keep",
            onConfirm = {
                checkpoint?.rawLogFile?.let { RunFiles.log(context, it).delete() }
                RunFiles.clearCheckpoint(context)
                checkpoint = null
                confirmDiscard = false
            },
        ) {
            Text("Its distance, time and raw GPS log are deleted from this phone. This can't be undone.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
        }
    }
}

/** Fire-and-forget on the app scope (settings writes that should outlive this screen). */
private fun scope0(container: com.tsuyoku.AppContainer, block: suspend () -> Unit) {
    container.appScope.launch { block() }
}

/** Item 11: "Race a ghost", or the one picked, with a way to drop it. */
@Composable
private fun GhostChoice(picked: SavedRun?, hasAny: Boolean, onPick: () -> Unit, onClear: () -> Unit) {
    if (picked == null) {
        if (!hasAny) return
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).background(TsuyokuColors.White.copy(alpha = 0.06f), Corners.Chip)
                .clickable(role = Role.Button, onClick = onPick).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Race a ghost", style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp), color = TsuyokuColors.White, modifier = Modifier.weight(1f))
            Text("a past walk or run", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).background(TsuyokuColors.Lime.copy(alpha = 0.14f), Corners.Chip)
            .clickable(role = Role.Button, onClick = onPick).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text("Racing your ghost", style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp), color = TsuyokuColors.Lime)
            Text(ghostSummary(picked), style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.BarIdle, maxLines = 1)
        }
        RoundIconButton(IconPaths.CLOSE, "Don't race a ghost", onClick = onClear)
    }
}

private fun ghostSummary(r: SavedRun): String =
    "${r.kind.label}, " + Instant.ofEpochMilli(r.startedAtMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) +
        " · ${RunMath.formatKm(r.distanceM)} ${com.tsuyoku.data.Units.distUnit} in ${formatDuration(r.activeDurationMs)}"

@Composable
private fun GhostOption(r: SavedRun, away: Double?, onPick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().glass(Corners.Card).clickable(role = Role.Button, onClick = onPick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(ghostSummary(r), style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp), color = TsuyokuColors.White)
            r.ghostResultS?.let { s ->
                Text(if (s >= 0) "You beat its own ghost by ${GhostRace.time(s)}" else "Its ghost was ${GhostRace.time(-s)} faster",
                    style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
            }
        }
        if (away != null && away <= GhostRace.NEARBY_M) {
            Text("Starts here", style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.Ink,
                modifier = Modifier.padding(start = 8.dp).background(TsuyokuColors.Lime, Corners.Chip).padding(horizontal = 10.dp, vertical = 4.dp))
        } else if (away != null) {
            Text(if (away < 10_000) "${GhostRace.metres(away).let { if (away >= 1000) "${RunMath.formatKm(away)} ${com.tsuyoku.data.Units.distUnit}" else it }} away" else "far away",
                style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.Muted, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** The race in one line, lime while you lead. */
@Composable
private fun GhostBanner(g: GhostStatus, big: Boolean = false) {
    val winning = (g.resultS ?: 0) > 0 || (g.resultS == null && g.leader > 0)
    val color by androidx.compose.animation.animateColorAsState(if (winning) TsuyokuColors.Lime else TsuyokuColors.White.copy(alpha = 0.9f), label = "ghost")
    Row(
        Modifier.fillMaxWidth().background(TsuyokuColors.White.copy(alpha = 0.06f), Corners.Card).padding(horizontal = 16.dp, vertical = if (big) 14.dp else 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(TsuyokuColors.White.copy(alpha = 0.7f), androidx.compose.foundation.shape.CircleShape))
        Text(g.line(), style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall, color = color, modifier = Modifier.padding(start = 12.dp))
    }
}

/** Walk, brisk walk or run, chosen before starting. */
@Composable
private fun KindPicker(kind: ActivityKind, onPick: (ActivityKind) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActivityKind.entries.forEach { k ->
            val on = k == kind
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp)
                    .background(if (on) TsuyokuColors.Lime else TsuyokuColors.White.copy(alpha = 0.08f), Corners.Chip)
                    .clickable(role = Role.RadioButton, onClick = { onPick(k) })
                    .semantics { contentDescription = k.label + if (on) ", selected" else "" },
                contentAlignment = Alignment.Center,
            ) {
                Text(k.label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp), color = if (on) TsuyokuColors.Ink else TsuyokuColors.White)
            }
        }
    }
}

/** "Your pace looks like a brisk walk": switch the recording's kind, or keep it (not asked again). */
@Composable
private fun SuggestKind(current: ActivityKind, suggestion: ActivityKind, context: Context) {
    Column(Modifier.fillMaxWidth().glass(Corners.Card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Your pace for the last few minutes looks more like a ${suggestion.noun} than a ${current.noun}. Record it as a ${suggestion.noun}?",
            style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Switch to ${suggestion.noun}", onClick = { RunService.send(context, RunService.ACTION_SET_KIND, suggestion) }, modifier = Modifier.weight(1f), height = 44.dp)
            SecondaryButton("Keep ${current.noun}", onClick = { RunService.send(context, RunService.ACTION_KEEP_KIND) }, modifier = Modifier.weight(1f), height = 44.dp)
        }
    }
}

@Composable
private fun MapChip(text: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 44.dp).background(TsuyokuColors.Ink, Corners.Chip).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }.padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp), color = TsuyokuColors.White) }
}

@Composable
private fun Controls(s: RunSnapshot, kind: ActivityKind, onStart: () -> Unit, onShowStats: () -> Unit, context: Context) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (s.state) {
            RunState.IDLE, RunState.FINISHED -> PrimaryButton(if (s.state == RunState.FINISHED) "Start another ${kind.noun}" else "Start ${kind.noun}", onClick = onStart, modifier = Modifier.weight(1f))
            RunState.RUNNING -> {
                SecondaryButton("Pause", onClick = { RunService.send(context, RunService.ACTION_PAUSE) }, modifier = Modifier.weight(1f), height = 54.dp)
                PrimaryButton("Stop and save", onClick = { RunService.send(context, RunService.ACTION_STOP) }, modifier = Modifier.weight(1f))
            }
            RunState.PAUSED -> {
                SecondaryButton("Resume", onClick = { RunService.send(context, RunService.ACTION_RESUME) }, modifier = Modifier.weight(1f), height = 54.dp)
                PrimaryButton("Stop and save", onClick = { RunService.send(context, RunService.ACTION_STOP) }, modifier = Modifier.weight(1f))
            }
        }
    }
    if (s.state == RunState.RUNNING || s.state == RunState.PAUSED) {
        SecondaryButton("Hide map to save battery", onClick = onShowStats, modifier = Modifier.fillMaxWidth(), height = 44.dp)
    }
}

/** Distance, time, paces, calories and GPS quality in words; tap the quality for the technical counters. */
@Composable
private fun LiveStats(s: RunSnapshot, debug: Boolean, onToggleDebug: () -> Unit, gpsReady: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (s.state) {
                    RunState.IDLE -> if (gpsReady) "GPS ready" else "Ready"
                    RunState.RUNNING -> s.kind.doing
                    RunState.PAUSED -> "Paused"
                    RunState.FINISHED -> "Finished"
                },
                style = MaterialTheme.typography.titleSmall,
                color = if (s.state == RunState.RUNNING || (s.state == RunState.IDLE && gpsReady)) TsuyokuColors.Lime else TsuyokuColors.Muted,
                modifier = Modifier.weight(1f),
            )
            if (s.state == RunState.RUNNING || s.state == RunState.PAUSED) {
                Box(Modifier.heightIn(min = 36.dp).clickable(role = Role.Button, onClick = onToggleDebug).semantics { contentDescription = "${s.quality}. Show GPS details" }, contentAlignment = Alignment.Center) {
                    Text(s.quality, style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.Ink,
                        modifier = Modifier.background(qualityColor(s.quality), Corners.Chip).padding(horizontal = 12.dp, vertical = 5.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            RollingNumber(RunMath.formatKm(s.distanceM), MaterialTheme.typography.displayLarge.copy(fontSize = 64.sp), color = TsuyokuColors.White)
            Text(" ${com.tsuyoku.data.Units.distUnit}", style = MaterialTheme.typography.headlineSmall, color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 8.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniStat(formatDuration(s.activeMs), "time", Modifier.weight(1f))
            MiniStat(RunMath.formatPace(s.currentPace), "now ${com.tsuyoku.data.Units.paceUnit}", Modifier.weight(1f))
            MiniStat(RunMath.formatPace(s.averagePace), "average ${com.tsuyoku.data.Units.paceUnit}", Modifier.weight(1f))
        }
        s.kcal?.let { Text(Calories.format(it) + " active", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.BarIdle) }
        if (debug && (s.state == RunState.RUNNING || s.state == RunState.PAUSED)) {
            Text(
                "GPS ±${s.accuracyM?.toInt() ?: "?"} m, ${s.acceptedFixes} fixes kept, ${s.rejectedFixes} rejected" +
                    (s.lastReason?.let { " (last: $it)" } ?: "") + ", moving ${formatDuration(s.movingMs)}, " +
                    (s.satsUsed?.let { "$it satellites used" + (s.cn0Top4?.let { c -> " (${c.toInt()} dB-Hz)" } ?: "") + ", " } ?: "") +
                    if (s.doppler) "GPS speed: yes" else "GPS speed: no (standing still may add a little distance)",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = TsuyokuColors.Muted,
            )
        }
    }
}

private fun qualityColor(q: String) = when {
    q.startsWith("Strong") || q.startsWith("Good") -> TsuyokuColors.Lime
    q.startsWith("Fair") || q.startsWith("Getting") || q.startsWith("Looking") -> TsuyokuColors.BarIdle
    else -> androidx.compose.ui.graphics.Color(0xFFFFB4A8)
}

@Composable
private fun MiniStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        RollingNumber(value, MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp), color = TsuyokuColors.White)
        Text(label, style = MaterialTheme.typography.labelSmall, color = TsuyokuColors.Muted)
    }
}

@Composable
private fun Notices(
    snapshot: RunSnapshot,
    checkpoint: RunCheckpoint?,
    coarseOnly: Boolean,
    blocked: Boolean,
    hasLocation: Boolean,
    locationOn: Boolean,
    batteryFree: Boolean,
    context: Context,
    onRequestLocation: () -> Unit,
    onResumeSaved: () -> Unit,
    onSaveSaved: () -> Unit,
    onDiscardSaved: () -> Unit,
) {
    snapshot.error?.let { Notice(it) }
    if (checkpoint != null) {
        val at = Instant.ofEpochMilli(checkpoint.savedAtWallMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        Column(Modifier.fillMaxWidth().glass(Corners.Card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Android closed Tsuyoku during a run. It was saved at $at after ${RunMath.formatKm(checkpoint.distanceM)} km and ${formatDuration(checkpoint.activeMs)}.",
                style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Resume", onClick = onResumeSaved, modifier = Modifier.weight(1f), height = 44.dp)
                SecondaryButton("Save it", onClick = onSaveSaved, modifier = Modifier.weight(1f), height = 44.dp)
                SecondaryButton("Discard", onClick = onDiscardSaved, modifier = Modifier.weight(1f), height = 44.dp)
            }
        }
    }
    when {
        coarseOnly -> Notice("Only approximate location was granted. Distance needs precise location: turn on \"Use precise location\" for Tsuyoku.", "Settings") { openAppSettings(context) }
        blocked -> Notice("Location permission is off for Tsuyoku. Allow it in Settings to track runs.", "Settings") { openAppSettings(context) }
        !hasLocation -> Notice("Tsuyoku uses your precise location to measure distance and pace while you track a walk or run. Your route stays on this phone.", "Allow", onRequestLocation)
        !locationOn && snapshot.state != RunState.RUNNING -> Notice("Location is turned off on this phone.", "Turn on") {
            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }
    }
    if (!batteryFree && (snapshot.stalled || snapshot.restored || checkpoint != null)) {
        Notice(
            if (snapshot.stalled) "GPS updates stopped. Some phones pause apps with the screen off. In battery settings, set Tsuyoku to not optimised."
            else "To keep recording with the screen off, set Tsuyoku to not optimised in battery settings.",
            "Settings",
        ) { openBatterySettings(context) }
    } else if (!batteryFree && snapshot.state == RunState.IDLE) {
        Notice("Tip: some phones pause GPS with the screen off. Before a long run, set Tsuyoku to not optimised in battery settings.", "Settings") { openBatterySettings(context) }
    }
}

@Composable
private fun Notice(text: String, actionLabel: String = "Settings", onFix: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().glass(Corners.Card).padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
        if (onFix != null) PrimaryButton(actionLabel, onClick = onFix, modifier = Modifier.padding(start = 12.dp).width(110.dp), height = 44.dp)
    }
}

@Composable
private fun SavedRunRow(run: SavedRun, profile: com.tsuyoku.data.Profile, onOpen: () -> Unit) {
    val format = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    val kcal = run.kcal ?: Calories.forDay(com.tsuyoku.data.WorkoutStats.localDate(run.startedAtMs), profile, listOf(run), emptyList(), 0)?.runs
    Row(
        Modifier.fillMaxWidth().glass(Corners.Card).clickable(role = Role.Button, onClick = onOpen).padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(RunMath.formatKm(run.distanceM), style = MaterialTheme.typography.headlineMedium, color = TsuyokuColors.White, modifier = Modifier.widthIn(min = 72.dp).padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "km ${run.kind.noun} in ${formatDuration(run.activeDurationMs)}, ${RunMath.formatPace(RunMath.paceSecPerKm(run.distanceM, run.activeDurationMs))} /km",
                style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.White,
            )
            Text(
                Instant.ofEpochMilli(run.startedAtMs).atZone(ZoneId.systemDefault()).format(format) + (kcal?.let { ", ${Calories.format(it)}" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted,
            )
        }
    }
}

@Composable
private fun SavedRunDetail(
    run: SavedRun, showGpsLine: Boolean, onShowGpsLine: (Boolean) -> Unit,
    profile: com.tsuyoku.data.Profile, all: List<SavedRun>, canRace: Boolean, onRace: () -> Unit,
    onClose: () -> Unit, onExport: () -> Unit, onReplay: () -> Unit, onDelete: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    val openShare = com.tsuyoku.share.LocalOpenShare.current
    val kcal = run.kcal ?: Calories.forDay(com.tsuyoku.data.WorkoutStats.localDate(run.startedAtMs), profile, listOf(run), emptyList(), 0)?.runs
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            run.kind.label + ", " + Instant.ofEpochMilli(run.startedAtMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)),
            style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White, modifier = Modifier.weight(1f),
        )
        RoundIconButton(IconPaths.CLOSE, "Close ${run.kind.noun}", onClick = onClose)
    }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(RunMath.formatKm(run.distanceM), style = MaterialTheme.typography.displayLarge.copy(fontSize = 56.sp), color = TsuyokuColors.White)
        Text(" ${com.tsuyoku.data.Units.distUnit}", style = MaterialTheme.typography.headlineSmall, color = TsuyokuColors.White, modifier = Modifier.padding(bottom = 8.dp))
    }
    if (run.estimatedM >= 10) Text(
        "incl. ${RunMath.formatKm(run.estimatedM)} ${com.tsuyoku.data.Units.distUnit} estimated across GPS gaps (dashed on the map)",
        style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.BarIdle,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MiniStat(formatDuration(run.activeDurationMs), "time", Modifier.weight(1f))
        MiniStat(RunMath.formatPace(RunMath.paceSecPerKm(run.distanceM, run.activeDurationMs)), "average ${com.tsuyoku.data.Units.paceUnit}", Modifier.weight(1f))
        MiniStat(if (run.movingMs > 0) formatDuration(run.movingMs) else "–", "moving", Modifier.weight(1f))
    }
    if (run.mockLocation) Text(com.tsuyoku.ui.finish.mockNote(run), style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
    if (run.snapped.isNotEmpty()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Show GPS line", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
            Text("The map follows roads and paths; distance is measured from GPS.", style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
        }
        androidx.compose.material3.Switch(checked = showGpsLine, onCheckedChange = onShowGpsLine)
    }
    Text(
        kcal?.let { Calories.format(it) + " active, from GPS speed" } ?: "Add your details in Settings to see calories.",
        style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.BarIdle,
    )
    run.ghostOf?.let { gid ->
        val of = all.firstOrNull { it.id == gid }
        val r = run.ghostResultS
        Text(
            when {
                r == null -> "Raced a ghost" + (of?.let { " (${ghostSummary(it)})" } ?: "") + " but stopped before its finish."
                r > 0 -> "Beat the ghost by ${GhostRace.time(r)}" + (of?.let { " · ${ghostSummary(it)}" } ?: "")
                r < 0 -> "The ghost was ${GhostRace.time(-r)} faster" + (of?.let { " · ${ghostSummary(it)}" } ?: "")
                else -> "Dead heat with the ghost" + (of?.let { " · ${ghostSummary(it)}" } ?: "")
            },
            style = MaterialTheme.typography.bodyMedium, color = if ((r ?: 0) > 0) TsuyokuColors.Lime else TsuyokuColors.White,
        )
    }
    if (canRace) SecondaryButton("Race this ${run.kind.noun}'s ghost", onClick = onRace, modifier = Modifier.fillMaxWidth(), height = 48.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton("Share", onClick = { openShare(com.tsuyoku.share.ShareRoutes.run(run.id)) }, modifier = Modifier.weight(1f), height = 48.dp)
        SecondaryButton("Replay finish", onClick = onReplay, modifier = Modifier.weight(1f), height = 48.dp)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton("Export raw GPS log", onClick = onExport, enabled = run.rawLogFile != null, modifier = Modifier.weight(1f), height = 48.dp)
        SecondaryButton("Delete", onClick = { confirm = true }, modifier = Modifier.width(110.dp), height = 48.dp)
    }
    Text(
        if (run.rawLogFile != null) "The raw log stays on this phone until you share it." else "No raw GPS log was kept for this ${run.kind.noun} (recorded before logs existed).",
        style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted,
    )
    if (confirm) {
        TsuDialog(title = "Delete this ${run.kind.noun}?", onDismiss = { confirm = false }, confirmText = "Delete", dismissText = "Keep", onConfirm = { confirm = false; onDelete() }) {
            Text("The ${run.kind.noun} and its raw GPS log are removed from this phone. This can't be undone.", style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.White)
        }
    }
}

/**
 * While running: big stats on ink, no map (saves battery), screen dimmed. The lock screen gets
 * its own stats-only screen (LockStatsActivity), so nothing else is reachable while locked.
 */
@Composable
private fun RunningStats(s: RunSnapshot, profileMissing: Boolean, onShowMap: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context.findActivity()
    DisposableEffect(activity) {
        val window = activity?.window
        val before = window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = 0.08f } }
        onDispose {
            window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = before } }
        }
    }
    // Over the lock screen the separate LockStatsActivity shows instead (only stats and controls).
    BackHandler { onBack() }
    Column(
        Modifier.fillMaxSize().background(TsuyokuColors.Ink).statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (s.state == RunState.PAUSED) "Paused" else s.kind.doing, style = MaterialTheme.typography.titleMedium, color = if (s.state == RunState.PAUSED) TsuyokuColors.Muted else TsuyokuColors.Lime, modifier = Modifier.weight(1f))
            Text(s.quality, style = MaterialTheme.typography.labelMedium, color = TsuyokuColors.Ink,
                modifier = Modifier.background(qualityColor(s.quality), Corners.Chip).padding(horizontal = 12.dp, vertical = 5.dp))
        }
        s.error?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = TsuyokuColors.Ink,
                modifier = Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Color(0xFFFFB4A8), Corners.Card).padding(horizontal = 16.dp, vertical = 12.dp))
        }
        s.suggestion?.let { SuggestKind(s.kind, it, context) }
        s.ghost?.let { GhostBanner(it, big = true) }
        Spacer(Modifier.weight(0.3f))
        BigStat(RunMath.formatPace(s.currentPace), "min per ${com.tsuyoku.data.Units.distUnit} now")
        BigStat(RunMath.formatKm(s.distanceM), com.tsuyoku.data.Units.distUnit)
        BigStat(formatDuration(s.activeMs), "time")
        Row(Modifier.fillMaxWidth()) {
            MiniStat(RunMath.formatPace(s.averagePace), "average ${com.tsuyoku.data.Units.paceUnit}", Modifier.weight(1f))
            MiniStat(s.kcal?.let { Calories.format(it).removePrefix("about ") } ?: "–", if (profileMissing) "add details in Settings" else "active, estimate", Modifier.weight(1f))
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.state == RunState.RUNNING) SecondaryButton("Pause", onClick = { RunService.send(context, RunService.ACTION_PAUSE) }, modifier = Modifier.weight(1f), height = 56.dp)
            else SecondaryButton("Resume", onClick = { RunService.send(context, RunService.ACTION_RESUME) }, modifier = Modifier.weight(1f), height = 56.dp)
            PrimaryButton("Stop and save", onClick = { RunService.send(context, RunService.ACTION_STOP) }, modifier = Modifier.weight(1f), height = 56.dp)
        }
        SecondaryButton("Show map", onClick = onShowMap, modifier = Modifier.fillMaxWidth(), height = 48.dp)
    }
}

@Composable
private fun BigStat(value: String, label: String) {
    Column {
        AnimatedContent(value, transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) }, label = "bigStat") { v ->
            Text(v, style = MaterialTheme.typography.displayLarge.copy(fontSize = 72.sp, lineHeight = 76.sp), color = TsuyokuColors.White)
        }
        Text(label, style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.Muted)
    }
}

/** A fix from the screen's own location listener, before a run; [ready] once GPS is steady. */
data class ScreenFix(val point: RunPoint, val accuracy: Float?, val ready: Boolean = false)

/**
 * Listens for location while the run screen is resumed: the fused provider on Android 12+ (quick,
 * uses Wi-Fi too, good for a "you are here" dot), plus GPS; newest fix wins. Starts from the last
 * known location so the dot appears straight away. GPS fixes are also kept in [GpsWarmup].
 */
@SuppressLint("MissingPermission")
@Composable
private fun rememberScreenLocation(enabled: Boolean): ScreenFix? {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var fix by remember { mutableStateOf<ScreenFix?>(null) }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(enabled, lifecycle) {
        if (!enabled) return@LaunchedEffect
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT < 31) add(LocationManager.NETWORK_PROVIDER)
        }.filter { runCatching { lm.allProviders.contains(it) }.getOrDefault(false) }
        fun accept(l: Location) {
            GpsWarmup.add(l.toGpsFix(), l.provider, if (l.hasAltitude()) l.altitude else null)
            val current = fix
            val fresh = ScreenFix(RunPoint(l.latitude, l.longitude, l.time), if (l.hasAccuracy()) l.accuracy else null)
            // Prefer the newer fix, unless it's much less accurate and only a few seconds newer.
            if (current == null || l.time >= current.point.tMs + 3_000 || (l.time >= current.point.tMs && (fresh.accuracy ?: 999f) <= (current.accuracy ?: 999f))) fix = fresh
        }
        runCatching {
            providers.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }?.let(::accept)
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val listener = LocationListener { accept(it) }
            providers.forEach { p -> runCatching { lm.requestLocationUpdates(p, 1_000L, 0f, listener, Looper.getMainLooper()) } }
            try {
                while (true) {
                    ready = GpsWarmup.ready(android.os.SystemClock.elapsedRealtime())
                    kotlinx.coroutines.delay(1_000)
                }
            } finally {
                runCatching { lm.removeUpdates(listener) }
            }
        }
    }
    return if (enabled) fix?.copy(ready = ready) else null
}

private fun exportLog(context: Context, run: SavedRun) {
    val name = run.rawLogFile ?: return
    val file = RunFiles.log(context, name)
    if (!file.exists()) return
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "Tsuyoku raw GPS log")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Export raw GPS log"))
}

private fun hasFineLocation(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

private fun openAppSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

/** Opens Android's battery optimisation list; the person picks Tsuyoku there. */
private fun openBatterySettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }.onFailure { openAppSettings(context) }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun isLocationEnabled(context: Context): Boolean =
    (context.getSystemService(Context.LOCATION_SERVICE) as LocationManager).isLocationEnabled

