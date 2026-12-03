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
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.tsuyoku.MainActivity
import com.tsuyoku.R
import com.tsuyoku.appContainer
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

/** What the run screen and map show. Published by [RunService]. */
data class RunSnapshot(
    val state: RunState = RunState.IDLE,
    val activeMs: Long = 0,
    val distanceM: Double = 0.0,
    val averagePace: Double? = null,
    val currentPace: Double? = null,
    val segments: List<List<RunPoint>> = emptyList(),
    /** Latest raw fix (even if filtered out), for "follow my location" and GPS status. */
    val lastFix: RunPoint? = null,
    val lastAccuracyM: Float? = null,
    val acceptedFixes: Int = 0,
    val rejectedFixes: Int = 0,
    val lastRejectReason: String? = null,
    val error: String? = null,
    val savedRunId: String? = null,
)

/** Process-wide holder so the screen can observe a run that the service owns. */
class RunSession {
    internal val mutable = MutableStateFlow(RunSnapshot())
    val snapshot: StateFlow<RunSnapshot> = mutable.asStateFlow()

    /** Clears a finished run so a new one can start. */
    fun clearFinished() {
        if (mutable.value.state == RunState.FINISHED || mutable.value.error != null) mutable.value = RunSnapshot()
    }
}

/**
 * Foreground service that records a run with the platform GPS provider (no Play Services).
 * Survives the screen turning off; the notification shows live stats with pause/stop actions.
 * If the system kills the process, the run in progress is lost (documented limitation).
 */
class RunService : Service(), LocationListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tracker: RunTracker? = null
    private var startedAtWallMs = 0L
    private var ticker: Job? = null
    private var accepted = 0
    private var rejected = 0
    private var lastRejectReason: String? = null
    private var lastFix: RunPoint? = null
    private var lastAccuracy: Float? = null

    private val session get() = appContainer.runSession
    private val locationManager get() = getSystemService(Context.LOCATION_SERVICE) as LocationManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start()
            ACTION_PAUSE -> tracker?.let { it.pause(now()); publish() }
            ACTION_RESUME -> tracker?.let { it.resume(now()); publish() }
            ACTION_STOP -> stop()
        }
        return START_NOT_STICKY
    }

    private fun start() {
        if (tracker != null) return
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine) {
            session.mutable.value = RunSnapshot(error = "Precise location permission is needed to track a run.")
            stopSelf()
            return
        }
        createChannel()
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)

        tracker = RunTracker().also { it.start(now()) }
        startedAtWallMs = System.currentTimeMillis()
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, this, Looper.getMainLooper())
        } catch (e: Exception) {
            session.mutable.value = RunSnapshot(error = "Couldn't start GPS: ${e.message}")
            stopEverything()
            return
        }
        ticker = scope.launch {
            while (isActive) {
                publish()
                updateNotification()
                delay(1_000)
            }
        }
        publish()
    }

    private fun stop() {
        val t = tracker ?: run { stopEverything(); return }
        t.stop(now())
        val run = SavedRun(
            startedAtMs = startedAtWallMs,
            endedAtMs = System.currentTimeMillis(),
            activeDurationMs = t.activeDurationMs(now()),
            distanceM = t.distanceM,
            segments = t.segments.filter { it.isNotEmpty() },
        )
        val container = appContainer
        container.appScope.launch { container.runs.add(run) }
        publish(savedRunId = run.id)
        stopEverything()
    }

    private fun stopEverything() {
        ticker?.cancel()
        runCatching { locationManager.removeUpdates(this) }
        tracker = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onLocationChanged(location: Location) {
        val t = tracker ?: return
        val fix = GpsFix(
            lat = location.latitude,
            lon = location.longitude,
            accuracyM = if (location.hasAccuracy()) location.accuracy else Float.MAX_VALUE,
            timeMs = location.elapsedRealtimeNanos / 1_000_000L,
            wallTimeMs = location.time,
        )
        lastFix = RunPoint(fix.lat, fix.lon, fix.wallTimeMs)
        lastAccuracy = if (location.hasAccuracy()) location.accuracy else null
        if (t.state == RunState.RUNNING) {
            if (t.onFix(fix)) accepted++ else {
                rejected++
                lastRejectReason = GpsFilterReason.lastFor(fix, lastAccuracy)
            }
        }
        publish()
    }

    @Deprecated("Required on older APIs")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) {
        session.mutable.value = session.mutable.value.copy(error = "GPS was turned off. Turn location back on to keep tracking.")
    }

    private fun publish(savedRunId: String? = null) {
        val t = tracker ?: return
        val n = now()
        session.mutable.value = RunSnapshot(
            state = t.state,
            activeMs = t.activeDurationMs(n),
            distanceM = t.distanceM,
            averagePace = t.averagePaceSecPerKm(n),
            currentPace = t.currentPaceSecPerKm(),
            segments = t.segments.map { it.toList() },
            lastFix = lastFix,
            lastAccuracyM = lastAccuracy,
            acceptedFixes = accepted,
            rejectedFixes = rejected,
            lastRejectReason = lastRejectReason,
            savedRunId = savedRunId,
        )
    }

    private fun now() = SystemClock.elapsedRealtime()

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Run tracking", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows time and distance while a run is recorded"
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
        fun action(action: String, code: Int) = PendingIntent.getService(
            this, code, Intent(this, RunService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val paused = snap.state == RunState.PAUSED
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_run)
            .setContentTitle(if (paused) "Run paused" else "Running")
            .setContentText(
                "${formatDuration(snap.activeMs)} · ${RunMath.formatKm(snap.distanceM)} km · ${RunMath.formatPace(snap.averagePace)}/km"
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(
                0,
                if (paused) "Resume" else "Pause",
                action(if (paused) ACTION_RESUME else ACTION_PAUSE, 11),
            )
            .addAction(0, "Stop", action(ACTION_STOP, 12))
            .build()
    }

    private fun updateNotification() {
        if (tracker == null) return
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { locationManager.removeUpdates(this) }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.tsuyoku.run.START"
        const val ACTION_PAUSE = "com.tsuyoku.run.PAUSE"
        const val ACTION_RESUME = "com.tsuyoku.run.RESUME"
        const val ACTION_STOP = "com.tsuyoku.run.STOP"
        private const val CHANNEL_ID = "run"
        private const val NOTIFICATION_ID = 42

        fun send(context: Context, action: String) {
            val intent = Intent(context, RunService::class.java).setAction(action)
            if (action == ACTION_START) ContextCompat.startForegroundService(context, intent) else context.startService(intent)
        }
    }
}

/** Human-readable reason for the status line; the filter itself stays pure. */
private object GpsFilterReason {
    fun lastFor(fix: GpsFix, accuracy: Float?): String =
        if (accuracy == null || accuracy > GpsFilterConfig().maxAccuracyM) "weak GPS (±${accuracy?.toInt() ?: "?"} m)" else "standing still or jump"
}
