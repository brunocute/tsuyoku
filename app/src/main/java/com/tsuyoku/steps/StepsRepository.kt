package com.tsuyoku.steps

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tsuyoku.appContainer
import com.tsuyoku.data.JsonStore
import com.tsuyoku.data.StepSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Steps for the UI: either a history, or the reason there isn't one. */
data class StepState(val problem: StepProblem?, val history: StepHistory?, val error: String? = null)

/** Reads steps from whichever source the user chose. */
class StepsRepository(private val context: Context, private val phoneLog: JsonStore<PhoneStepLog>) {

    suspend fun load(source: StepSource, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): StepState =
        when (source) {
            StepSource.PHONE -> loadPhone(today, zone)
            StepSource.HEALTH_CONNECT -> loadHealthConnect(today, zone)
        }

    private suspend fun loadPhone(today: LocalDate, zone: ZoneId): StepState {
        if (!StepAccess.hasStepSensor(context)) return StepState(StepProblem.NO_SENSOR, null)
        if (!StepAccess.hasActivityPermission(context)) return StepState(StepProblem.NO_PERMISSION, null)
        samplePhone()
        return StepState(null, StepMath.history(phoneLog.value, today, zone))
    }

    /** Reads the step sensor once and adds the reading to the log. Safe to call often. */
    suspend fun samplePhone(zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (!StepAccess.hasStepSensor(context) || !StepAccess.hasActivityPermission(context)) return false
        val counter = readStepCounter(context) ?: return false
        val now = System.currentTimeMillis()
        val boot = now - SystemClock.elapsedRealtime()
        phoneLog.update { StepMath.sample(it, counter, now, boot, zone) }
        return true
    }

    private suspend fun loadHealthConnect(today: LocalDate, zone: ZoneId): StepState {
        StepAccess.healthConnectProblem(context)?.let { return StepState(it, null) }
        if (!StepAccess.hasHealthPermission(context)) return StepState(StepProblem.NO_PERMISSION, null)
        return try {
            val client = HealthConnectClient.getOrCreate(context)
            // Aggregates let Health Connect remove overlaps between apps, so nothing counts twice.
            val daily = client.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(today.minusDays(27).atStartOfDay(), today.plusDays(1).atStartOfDay()),
                    timeRangeSlicer = Period.ofDays(1),
                ),
            ).associate { it.startTime.toLocalDate() to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L).toInt() }
            val hours = client.aggregateGroupByDuration(
                AggregateGroupByDurationRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(today.atStartOfDay(zone).toInstant(), Instant.now()),
                    timeRangeSlicer = Duration.ofHours(1),
                ),
            ).associate { it.startTime.atZone(zone).hour to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L).toInt() }
            StepState(null, StepHistory(daily, hours))
        } catch (e: SecurityException) {
            StepState(StepProblem.NO_PERMISSION, null)
        } catch (e: Exception) {
            StepState(null, null, "Couldn't read Health Connect right now.")
        }
    }

    companion object {
        private const val WORK = "phone-steps"

        /**
         * Samples the step sensor every 15 minutes in the background while "This phone" is the
         * source (WorkManager's shortest period, no notification needed); cancelled otherwise.
         */
        fun schedule(context: Context, source: StepSource?) {
            val wm = WorkManager.getInstance(context)
            if (source == StepSource.PHONE && StepAccess.hasActivityPermission(context) && StepAccess.hasStepSensor(context)) {
                wm.enqueueUniquePeriodicWork(
                    WORK,
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<StepSampleWorker>(15, TimeUnit.MINUTES).build(),
                )
            } else {
                wm.cancelUniqueWork(WORK)
            }
        }
    }
}

/** Background sample of the step sensor. */
class StepSampleWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        applicationContext.appContainer.steps.samplePhone()
        // Step widgets show the new count.
        runCatching { com.tsuyoku.widgets.Widgets.refreshAll(applicationContext) }
        return Result.success()
    }
}

/**
 * The step counter's current value. It reports soon after a listener registers; gives up after
 * 10 s (some phones only report once you move).
 */
private suspend fun readStepCounter(context: Context): Long? {
    val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return null
    return withTimeoutOrNull(10_000) {
        suspendCancellableCoroutine { cont ->
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    sm.unregisterListener(this)
                    if (cont.isActive) cont.resume(event.values[0].toLong())
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            cont.invokeOnCancellation { sm.unregisterListener(listener) }
        }
    }
}
