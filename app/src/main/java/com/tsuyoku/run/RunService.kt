package com.tsuyoku.run

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.tsuyoku.steps.StepAccess
import com.tsuyoku.MainActivity
import com.tsuyoku.R
import com.tsuyoku.appContainer
import com.tsuyoku.data.AppJson
import com.tsuyoku.data.SavedRun
import com.tsuyoku.ui.components.formatDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** What the run screen, map and notification show. Published by [RunService]. */
data class RunSnapshot(
    val state: RunState = RunState.IDLE,
    val activeMs: Long = 0,
    val distanceM: Double = 0.0,
    val movingMs: Long = 0,
    val averagePace: Double? = null,
    val currentPace: Double? = null,
    val segments: List<List<RunPoint>> = emptyList(),
    /** Newest position: smoothed once locked, otherwise the latest raw fix. */
    val position: RunPoint? = null,
    val accuracyM: Float? = null,
    /** Smoothed heading for the map camera; null while too slow to know. */
    val headingDeg: Double? = null,
    /** GPS quality in plain words. */
    val quality: String = "Looking for GPS",
    val gpsOn: Boolean = true,
    /** Stays until resolved (GPS back on, a fix arrives). */
    val error: String? = null,
    /** No fix for 30 s while GPS is on: Android may be holding back updates. */
    val stalled: Boolean = false,
    /** The run was carried on after Android closed the app. */
    val restored: Boolean = false,
    val acceptedFixes: Int = 0,
    val rejectedFixes: Int = 0,
    val lastReason: String? = null,
    val kcal: Double? = null,
    /** The latest fix carried Doppler speed with an accuracy (needed to ignore standing jitter best). */
    val doppler: Boolean = false,
    /** Satellites used and their strength, for the GPS details view. */
    val satsUsed: Int? = null,
    val cn0Top4: Float? = null,
    val savedRunId: String? = null,
    /** Walk, brisk walk or run. */
    val kind: com.tsuyoku.data.ActivityKind = com.tsuyoku.data.ActivityKind.RUN,
    /** A kind your recent speed clearly matches better, offered on screen (never switched without asking). */
    val suggestion: com.tsuyoku.data.ActivityKind? = null,
    /** Item 11: the race against a past activity, if one was picked. */
    val ghost: GhostStatus? = null,
    /** The ghost's whole route, for the faint line on the map. */
    val ghostRoute: List<List<RunPoint>> = emptyList(),
)

/** Process-wide holder so the screen can observe a run that the service owns. */
class RunSession {
    internal val mutable = MutableStateFlow(RunSnapshot())
    val snapshot: StateFlow<RunSnapshot> = mutable.asStateFlow()

    /** Clears a finished run so a new one can start. */
    fun clearFinished() {
        if (mutable.value.state == RunState.FINISHED || (mutable.value.state == RunState.IDLE && mutable.value.error != null)) mutable.value = RunSnapshot()
    }
}

/** Where the run in progress and raw GPS logs live. */
object RunFiles {
    fun checkpoint(context: Context) = File(context.filesDir, "data/run_in_progress.json")
    fun logs(context: Context) = File(context.filesDir, "gpslogs")
    fun log(context: Context, name: String) = File(logs(context), name)

    fun readCheckpoint(context: Context): RunCheckpoint? = runCatching {
        AppJson.decodeFromString(RunCheckpoint.serializer(), checkpoint(context).readText())
    }.getOrNull()

    fun writeCheckpoint(context: Context, cp: RunCheckpoint) {
        runCatching {
            val f = checkpoint(context)
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(AppJson.encodeToString(RunCheckpoint.serializer(), cp))
            tmp.renameTo(f)
        }
    }

    fun clearCheckpoint(context: Context) {
        checkpoint(context).delete()
    }

    /** A saved run built from an interrupted run's checkpoint ("Save it"). */
    fun runFrom(cp: RunCheckpoint, kcal: Double?, runs: List<SavedRun> = emptyList()): SavedRun = SavedRun(
        id = cp.runId,
        startedAtMs = cp.startedAtWallMs,
        endedAtMs = cp.savedAtWallMs,
        activeDurationMs = cp.activeMs,
        distanceM = cp.distanceM,
        estimatedM = cp.estimatedM,
        mockLocation = cp.mockLocation,
        segments = cp.segments.filter { it.isNotEmpty() },
        movingMs = cp.movingMs,
        speedBuckets = cp.speedBuckets,
        kcal = kcal,
        rawLogFile = cp.rawLogFile,
        kind = cp.kind,
        ghostOf = cp.ghostId,
        ghostResultS = cp.ghostFinishedAtMs?.let { at ->
            runs.firstOrNull { it.id == cp.ghostId }?.let { GhostRace(Ghost(it)).resultFor(at) }
        },
    )
}

/**
 * Foreground service that records a run with the platform GPS provider at 1 Hz.
 *
 * Why GPS_PROVIDER and not the fused provider for recording: raw GNSS gives one fix a second with
 * Doppler speed, speed accuracy and bearing, which the [GpsSmoother] relies on, and it needs no
 * Play Services. The fused provider blends in Wi-Fi and cell positions, may hold or snap
 * positions when it thinks you're still, and doesn't always pass speed accuracy through, which
 * makes distance harder to trust. The run screen uses the fused provider only for the quick "you
 * are here" dot before a run.
 *
 * Survives the screen turning off. Every 5 s (and on pause) the run is checkpointed, so if
 * Android kills the app it can be resumed or saved; with START_STICKY the service also tries to
 * carry on by itself. The notification shows live stats on the lock screen with pause/stop.
 */
class RunService : Service(), LocationListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** One thread for checkpoint writes and clears, so they happen in order. */
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var tracker: RunTracker? = null
    private var runId = ""
    private var startedAtWallMs = 0L
    private var ticker: Job? = null
    private var log: GpsLog.Writer? = null
    private val heading = BearingSmoother()

    private var rawPosition: RunPoint? = null
    private var rawAccuracy: Float? = null
    private var doppler = false
    private var lastRawFixMs: Long? = null
    private var gpsOn = true
    private var error: String? = null
    private var restored = false
    private var lastCheckpointMs = 0L
    private var kind = com.tsuyoku.data.ActivityKind.RUN
    /** Suggestions you turned down, not offered again during this recording. */
    private val declined = mutableSetOf<com.tsuyoku.data.ActivityKind>()
    private var race: GhostRace? = null
    private var pendingGhost: String? = null
    private var ghostStatus: GhostStatus? = null
    private var speaker: com.tsuyoku.exercise.RepSpeaker? = null
    private var satellites = SatelliteStats()
    private var gnss: GnssStatus.Callback? = null
    private var stepCount: Long? = null
    private var stepListener: SensorEventListener? = null

    private val session get() = appContainer.runSession
    private val locationManager get() = getSystemService(Context.LOCATION_SERVICE) as LocationManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (tracker == null) {
                    kind = intent.getStringExtra(EXTRA_KIND)?.let { k -> com.tsuyoku.data.ActivityKind.entries.firstOrNull { it.name == k } }
                        ?: com.tsuyoku.data.ActivityKind.RUN
                    declined.clear()
                    pendingGhost = intent.getStringExtra(EXTRA_GHOST)
                }
                start(resumeFrom = null)
            }
            ACTION_SET_KIND -> tracker?.let {
                val k = intent.getStringExtra(EXTRA_KIND)?.let { k -> com.tsuyoku.data.ActivityKind.entries.firstOrNull { e -> e.name == k } }
                if (k != null) { kind = k; it.maxGapSpeedMps = RunTracker.gapSpeedFor(k); declined += k; checkpoint(force = true); publish(); updateNotification() }
            }
            ACTION_KEEP_KIND -> { suggestionNow()?.let { declined += it }; publish() }
            ACTION_RESUME_SAVED -> RunFiles.readCheckpoint(this)?.let { start(resumeFrom = it) } ?: stopSelf()
            ACTION_PAUSE -> tracker?.let { it.pause(now()); checkpoint(force = true); publish(); updateNotification() }
            ACTION_RESUME -> tracker?.let { it.resume(now()); checkpoint(force = true); publish(); updateNotification() }
            ACTION_STOP -> stop()
            // Restarted by Android after it closed the app (START_STICKY): carry on if a run was going.
            null -> RunFiles.readCheckpoint(this)?.takeIf { tracker == null }?.let { start(resumeFrom = it) } ?: stopSelf()
        }
        return START_STICKY
    }

    private fun start(resumeFrom: RunCheckpoint?) {
        if (tracker != null) return
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine) {
            session.mutable.value = RunSnapshot(error = "Precise location permission is needed to track a run.")
            stopSelf()
            return
        }
        createChannel()
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (e: Exception) {
            // Android may refuse to start location tracking from the background (e.g. a sticky
            // restart). The checkpoint stays, and the run screen offers to resume or save it.
            stopSelf()
            return
        }

        if (resumeFrom != null) {
            tracker = RunTracker.carryOn(resumeFrom, now(), System.currentTimeMillis())
            runId = resumeFrom.runId
            kind = resumeFrom.kind
            startedAtWallMs = resumeFrom.startedAtWallMs
            restored = true
            log = GpsLog.Writer(RunFiles.log(this, resumeFrom.rawLogFile ?: "$runId.csv"))
            race = ghostFor(resumeFrom.ghostId)?.also { it.restore(resumeFrom.ghostFinishedAtMs) }
        } else {
            tracker = RunTracker().also { it.start(now()) }
            runId = UUID.randomUUID().toString()
            startedAtWallMs = System.currentTimeMillis()
            restored = false
            log = GpsLog.Writer(RunFiles.log(this, "$runId.csv"))
            // What the run screen's GPS saw in the last few seconds, so distance can start at once.
            GpsWarmup.recent(now()).forEach { (fix, altitudeM) ->
                log?.append(fix, altitudeM, GpsLog.WARMUP)
                tracker?.prime(fix)
            }
            GpsWarmup.clear()
            race = ghostFor(pendingGhost)
        }
        tracker?.maxGapSpeedMps = RunTracker.gapSpeedFor(kind)
        pendingGhost = null
        ghostStatus = null
        if (race != null && appContainer.settings.value.ghostAlert == com.tsuyoku.data.GhostAlert.VOICE) speaker = com.tsuyoku.exercise.RepSpeaker(this)
        error = null
        gpsOn = runCatching { locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(true)
        if (!gpsOn) error = GPS_OFF
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, this, Looper.getMainLooper())
        } catch (e: Exception) {
            session.mutable.value = RunSnapshot(error = "Couldn't start GPS: ${e.message}")
            stopEverything()
            return
        }
        checkpoint(force = true)
        watchSatellites()
        watchSteps()
        watchScreen()
        ticker = scope.launch {
            while (isActive) {
                publish()
                updateNotification()
                checkpoint(force = false)
                delay(1_000)
            }
        }
        publish()
    }

    private fun stop() {
        val t = tracker ?: run {
            // Nothing running in this process (e.g. the notification outlived it): save any checkpoint.
            RunFiles.readCheckpoint(this)?.let { cp ->
                val container = appContainer
                val saved = RunFiles.runFrom(cp, RunCalories.forCheckpoint(cp, container.profile.value), container.runs.log.value.runs)
                saveAndSmooth(saved, cp.activeSpans, cp.rawLogFile?.let { RunFiles.log(this, it) })
                io.execute { RunFiles.clearCheckpoint(this) }
            }
            stopEverything()
            return
        }
        t.stop(now())
        val run = SavedRun(
            id = runId,
            startedAtMs = startedAtWallMs,
            endedAtMs = System.currentTimeMillis(),
            activeDurationMs = t.activeDurationMs(now()),
            distanceM = t.distanceM,
            estimatedM = t.estimatedM,
            mockLocation = t.mockLocation,
            segments = t.segments.filter { it.isNotEmpty() },
            movingMs = t.movingMs,
            speedBuckets = t.speedBuckets.toMap(),
            kcal = kcalFor(t),
            rawLogFile = log?.file?.name,
            kind = kind,
            ghostOf = race?.ghost?.run?.id,
            ghostResultS = ghostStatus?.resultS,
        )
        saveAndSmooth(run, t.activeSpans, log?.file)
        ticker?.cancel()
        io.execute { RunFiles.clearCheckpoint(this) }
        publish(savedRunId = run.id)
        stopEverything()
    }

    /**
     * Saves the run with its live line, then swaps in the smoothed one when it's worked out, and
     * lays that onto roads and paths if their map data can be had.
     */
    private fun saveAndSmooth(run: SavedRun, spans: List<TimeSpan>, rawLog: File?) {
        val container = appContainer
        val tiles = PathTiles(File(applicationContext.cacheDir, "pathtiles"))
        container.appScope.launch {
            container.runs.add(run)
            // By id, so a run deleted in the meantime stays deleted.
            suspend fun change(edit: (SavedRun) -> SavedRun) {
                container.runs.log.value.runs.firstOrNull { it.id == run.id }?.let { container.runs.update(edit(it)) }
            }
            val smoothed = withContext(Dispatchers.Default) {
                runCatching { RouteSmoother.smooth(GpsLog.parse(rawLog!!.readText()), spans, run.distanceM, RunTracker.gapSpeedFor(run.kind)) }.getOrNull()
            }
            if (smoothed != null) change { it.copy(segments = smoothed) }
            val line = smoothed ?: run.segments
            val snapped = withContext(Dispatchers.IO) {
                runCatching {
                    val placed = tiles.load(Tiles.along(line)) ?: return@runCatching null
                    val first = line.first { it.isNotEmpty() }.first()
                    RouteMatcher.snap(line, PathGraph.build(placed, first.lat, first.lon), RunTracker.gapSpeedFor(run.kind))
                }.getOrNull()
            }
            if (snapped != null) change { it.copy(snapped = snapped) }
        }
    }

    @android.annotation.SuppressLint("MissingPermission") // only after start() has checked it
    private fun watchSatellites() {
        satellites = SatelliteStats()
        val callback = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                val all = 0 until status.satelliteCount
                satellites.update(now(), all.count { status.usedInFix(it) }, all.map { status.getCn0DbHz(it) })
            }
        }
        // Extra detail only: a phone that won't report it records the run just the same.
        runCatching { locationManager.registerGnssStatusCallback(callback, android.os.Handler(Looper.getMainLooper())) }
            .onSuccess { gnss = callback }
    }

    private fun unwatchSatellites() {
        gnss?.let { runCatching { locationManager.unregisterGnssStatusCallback(it) } }
        gnss = null
    }

    /** The step counter, only if activity access was already given; used to estimate signal gaps. */
    private fun watchSteps() {
        stepCount = null
        if (!StepAccess.hasActivityPermission(this)) return
        val sensors = getSystemService(SENSOR_SERVICE) as SensorManager
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) { stepCount = event.values[0].toLong() }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)) stepListener = listener
    }

    private fun unwatchSteps() {
        stepListener?.let { (getSystemService(SENSOR_SERVICE) as SensorManager).unregisterListener(it) }
        stepListener = null
    }

    private fun stopEverything() {
        ticker?.cancel()
        unwatchSatellites()
        unwatchSteps()
        unwatchScreen()
        getSystemService(NotificationManager::class.java).cancel(LOCK_NOTIFICATION_ID)
        runCatching { locationManager.removeUpdates(this) }
        tracker = null
        race = null
        speaker?.shutdown(); speaker = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onLocationChanged(location: Location) {
        val fix = location.toGpsFix().copy(satsUsed = satellites.used, cn0Top4 = satellites.cn0Top4, steps = stepCount)
        log?.append(fix, if (location.hasAltitude()) location.altitude else null, location.provider ?: "")
        rawPosition = RunPoint(fix.lat, fix.lon, fix.wallTimeMs)
        rawAccuracy = if (location.hasAccuracy()) location.accuracy else null
        doppler = fix.speedMps != null && fix.speedAccMps != null
        lastRawFixMs = now()
        if (!gpsOn) { gpsOn = true }
        if (error == GPS_OFF) error = null
        val t = tracker ?: return
        t.onFix(fix)
        t.position?.let { heading.update(it.bearingDeg, it.speedMps) }
        publish()
    }

    @Deprecated("Required on older APIs")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit

    override fun onProviderEnabled(provider: String) {
        gpsOn = true
        if (error == GPS_OFF) error = null
        publish()
    }

    override fun onProviderDisabled(provider: String) {
        gpsOn = false
        error = GPS_OFF
        publish()
    }

    private fun kcalFor(t: RunTracker): Double? = RunCalories.forRun(t.speedBuckets, appContainer.profile.value, kind)

    private fun suggestionNow(): com.tsuyoku.data.ActivityKind? {
        val t = tracker ?: return null
        if (t.state != RunState.RUNNING) return null
        return com.tsuyoku.data.ActivitySuggest.suggest(kind, t.recentSpeedMps(), t.movingMs)?.takeIf { it !in declined }
    }

    private fun ghostFor(id: String?): GhostRace? {
        val run = id?.let { i -> appContainer.runs.log.value.runs.firstOrNull { it.id == i } } ?: return null
        return Ghost(run).takeIf { it.usable }?.let { GhostRace(it) }
    }

    /** Moves the race on; a lead change buzzes or speaks, as chosen in Settings. */
    private fun updateGhost(t: RunTracker, n: Long, smoothed: RunPoint?) {
        val r = race ?: return
        // Only while running: a paused clock isn't racing, and the ghost waits too.
        if (t.state != RunState.RUNNING && ghostStatus != null) return
        val before = ghostStatus?.resultS
        val st = r.update(t.activeDurationMs(n), GhostRace.routeLength(t.segments), smoothed)
        ghostStatus = st
        val finishedNow = before == null && st.resultS != null
        if (r.leadChange == 0 && !finishedNow) return
        when (appContainer.settings.value.ghostAlert) {
            com.tsuyoku.data.GhostAlert.OFF -> Unit
            com.tsuyoku.data.GhostAlert.BUZZ -> buzz(if (finishedNow) longArrayOf(0, 120, 90, 120, 90, 240) else if (r.leadChange > 0) longArrayOf(0, 80, 70, 80) else longArrayOf(0, 260))
            // Made on first use too, so switching to Voice mid-race works (it's ready from the next alert).
            com.tsuyoku.data.GhostAlert.VOICE -> (speaker ?: com.tsuyoku.exercise.RepSpeaker(this).also { speaker = it }).speak(
                if (finishedNow) st.line() else if (r.leadChange > 0) "You've passed the ghost" else "The ghost is ahead"
            )
        }
    }

    private fun buzz(pattern: LongArray) {
        val v = if (Build.VERSION.SDK_INT >= 31) getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
            else @Suppress("DEPRECATION") getSystemService(android.os.Vibrator::class.java)
        runCatching { v?.vibrate(android.os.VibrationEffect.createWaveform(pattern, -1)) }
    }

    private fun publish(savedRunId: String? = null) {
        val t = tracker ?: return
        val n = now()
        val age = lastRawFixMs?.let { n - it }
        val smoothed = t.position?.let { RunPoint(it.lat, it.lon, 0L) }
        if (savedRunId == null) updateGhost(t, n, smoothed)
        session.mutable.value = RunSnapshot(
            state = t.state,
            activeMs = t.activeDurationMs(n),
            distanceM = t.distanceM,
            movingMs = t.movingMs,
            averagePace = t.averagePaceSecPerKm(n),
            currentPace = t.currentPaceSecPerKm(n),
            segments = t.segments.map { it.toList() },
            position = smoothed ?: rawPosition,
            accuracyM = rawAccuracy,
            headingDeg = heading.update(null, 0.0),
            quality = GpsQuality.describe(rawAccuracy, age, gpsOn, t.acquiring, t.fixUsedLately(n), satellites.noneForMs(n)),
            gpsOn = gpsOn,
            error = error,
            stalled = GpsQuality.stalled(t.state == RunState.RUNNING, gpsOn, age, t.activeDurationMs(n)),
            restored = restored,
            acceptedFixes = t.acceptedFixes,
            rejectedFixes = t.rejectedFixes,
            lastReason = t.lastReason,
            kcal = kcalFor(t),
            doppler = doppler,
            satsUsed = satellites.used,
            cn0Top4 = satellites.cn0Top4,
            savedRunId = savedRunId,
            kind = kind,
            suggestion = if (savedRunId == null) suggestionNow() else null,
            ghost = ghostStatus,
            ghostRoute = race?.ghost?.route ?: emptyList(),
        )
    }

    private fun checkpoint(force: Boolean) {
        val t = tracker ?: return
        val n = now()
        if (!force && n - lastCheckpointMs < 5_000) return
        lastCheckpointMs = n
        val cp = t.checkpoint(runId, startedAtWallMs, System.currentTimeMillis(), n, log?.file?.name).copy(kind = kind, ghostId = race?.ghost?.run?.id, ghostFinishedAtMs = race?.finishedAtMs)
        io.execute { RunFiles.writeCheckpoint(this@RunService, cp) }
    }

    private fun now() = SystemClock.elapsedRealtime()

    // Lock screen stats: when the screen wakes on the lock screen during a recording, a
    // full-screen intent opens LockStatsActivity over it (also after Home or another app; an app
    // can't open a screen from the background any other way). Posted on screen-on, not off, so
    // it never turns the screen on itself.
    private var screenReceiver: android.content.BroadcastReceiver? = null

    private fun watchScreen() {
        if (screenReceiver != null) return
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON -> showOverLockScreen()
                    Intent.ACTION_USER_PRESENT -> getSystemService(NotificationManager::class.java).cancel(LOCK_NOTIFICATION_ID)
                }
            }
        }
        val filter = android.content.IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }
        runCatching { ContextCompat.registerReceiver(this, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED) }.onSuccess { screenReceiver = r }
    }

    private fun unwatchScreen() {
        screenReceiver?.let { runCatching { unregisterReceiver(it) } }
        screenReceiver = null
    }

    private fun showOverLockScreen() {
        if (tracker == null || LockStatsActivity.visible) return
        val keyguard = getSystemService(android.app.KeyguardManager::class.java)
        if (keyguard?.isKeyguardLocked != true) return
        val manager = getSystemService(NotificationManager::class.java)
        // Without the permission Android would only show a heads-up copy of the stats the
        // ongoing notification already shows; Settings explains how to allow it.
        if (!LockScreenAccess.canUseFullScreen(this)) return
        manager.createNotificationChannel(
            NotificationChannel(LOCK_CHANNEL_ID, "Walk and run lock screen", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Opens the big live stats over the lock screen while a walk or run is recorded"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        val open = PendingIntent.getActivity(
            this, 13, Intent(this, LockStatsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(this, LOCK_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_run)
            .setContentTitle(kind.doing)
            .setContentText("Live stats")
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // Not setSilent(): NotificationCompat silences by a group-alert trick that also blocks
            // the full-screen intent (seen on the emulator). The channel has no sound or vibration.
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setTimeoutAfter(10_000)
            .setFullScreenIntent(open, true)
            .build()
        manager.cancel(LOCK_NOTIFICATION_ID)
        runCatching { manager.notify(LOCK_NOTIFICATION_ID, n) }
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Walk and run tracking", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Live time, distance and pace while a walk or run is recorded, also on the lock screen"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    private fun buildNotification(): Notification {
        val snap = session.snapshot.value
        val open = PendingIntent.getActivity(
            this, 10,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "run")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopInApp = PendingIntent.getActivity(
            this, 12,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "runstop")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(action: String, code: Int) = PendingIntent.getService(
            this, code, Intent(this, RunService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val paused = snap.state == RunState.PAUSED
        val now = RunMath.formatPace(snap.currentPace)
        val text = "${RunMath.formatKm(snap.distanceM)} km   ${formatDuration(snap.activeMs)}   $now /km now"
        val big = "$text\nAverage ${RunMath.formatPace(snap.averagePace)} ${com.tsuyoku.data.Units.paceUnit}" +
            (snap.kcal?.let { "   about ${it.toInt()} kcal" } ?: "") + (snap.ghost?.let { "\n${it.line()}" } ?: "") + "\n${snap.error ?: snap.quality}"
        // Public: these stats (no location) show in full on the lock screen.
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_run)
            .setContentTitle(if (paused) "${kind.label} paused" else kind.doing)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .addAction(0, if (paused) "Resume" else "Pause", action(if (paused) ACTION_RESUME else ACTION_PAUSE, 11))
            // Stop opens the app (after unlocking), so it can't be hit by accident on the lock screen.
            .addAction(0, "Stop and save", stopInApp)
            // Android 16: ask to be shown as a Live Update (OnePlus: Live Alerts, once allowed per
            // app in Settings). Ignored by older versions.
            .addExtras(android.os.Bundle().apply {
                putBoolean("android.requestPromotedOngoing", true)
                putCharSequence("android.shortCriticalText", "${RunMath.formatKm(snap.distanceM)} ${com.tsuyoku.data.Units.distUnit}")
            })
            .build()
    }

    private fun updateNotification() {
        if (tracker == null) return
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
    }

    override fun onDestroy() {
        // Killed or stopped: a run still in progress keeps its checkpoint for resume/save.
        tracker?.let { t ->
            val cp = t.checkpoint(runId, startedAtWallMs, System.currentTimeMillis(), now(), log?.file?.name).copy(kind = kind, ghostId = race?.ghost?.run?.id, ghostFinishedAtMs = race?.finishedAtMs)
            io.execute { RunFiles.writeCheckpoint(this, cp) }
        }
        io.shutdown()
        scope.cancel()
        unwatchSatellites()
        unwatchSteps()
        runCatching { locationManager.removeUpdates(this) }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.tsuyoku.run.START"
        const val ACTION_RESUME_SAVED = "com.tsuyoku.run.RESUME_SAVED"
        const val ACTION_PAUSE = "com.tsuyoku.run.PAUSE"
        const val ACTION_RESUME = "com.tsuyoku.run.RESUME"
        const val ACTION_STOP = "com.tsuyoku.run.STOP"
        /** Switch the kind of the recording in progress (from the on-screen suggestion). */
        const val ACTION_SET_KIND = "com.tsuyoku.run.SET_KIND"
        /** Keep the current kind: don't offer this suggestion again. */
        const val ACTION_KEEP_KIND = "com.tsuyoku.run.KEEP_KIND"
        const val EXTRA_KIND = "kind"
        /** Item 11: id of a past walk or run to race. */
        const val EXTRA_GHOST = "ghost"
        private const val CHANNEL_ID = "run"
        private const val NOTIFICATION_ID = 42
        const val LOCK_NOTIFICATION_ID = 43
        private const val LOCK_CHANNEL_ID = "run_lock"
        private const val GPS_OFF = "GPS was turned off. Turn location back on to keep tracking."

        fun send(context: Context, action: String, kind: com.tsuyoku.data.ActivityKind? = null, ghostId: String? = null) {
            val intent = Intent(context, RunService::class.java).setAction(action)
            kind?.let { intent.putExtra(EXTRA_KIND, it.name) }
            ghostId?.let { intent.putExtra(EXTRA_GHOST, it) }
            if (action == ACTION_START || action == ACTION_RESUME_SAVED) ContextCompat.startForegroundService(context, intent) else context.startService(intent)
        }
    }
}
