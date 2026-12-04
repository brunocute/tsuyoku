package com.tsuyoku.water

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Tilt water (item 9): where the bottle's surface wants to sit so it stays level with gravity,
 * and how hard the phone was just moved sideways (which sloshes it).
 */
object WaterTilt {
    /** The steepest the surface may lean on screen, about 42 degrees (slope 0.9). */
    const val MAX_SLOPE = 0.9f
    private const val MAX_ANGLE = 0.733f // 42 degrees in radians

    /**
     * The surface's slope on screen (y down, per unit of x) that keeps it level with gravity,
     * from the gravity sensor (device axes: x right, y up, z out of the screen; reads +9.8 on y
     * when the phone stands upright). Rolled clockwise, the water's right side rises on screen.
     * Lying flat, gravity barely touches the screen's plane, so the lean fades out to level
     * instead of jittering. Upside down it holds at the limit.
     */
    fun targetSlope(gx: Float, gy: Float, gz: Float): Float {
        val inPlane = sqrt(gx * gx + gy * gy)
        val total = sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(0.001f)
        // 0 when flat (less than ~15 degrees from flat), 1 from ~35 degrees up.
        val weight = ((inPlane / total - 0.26f) / 0.31f).coerceIn(0f, 1f)
        val angle = atan2(gx, gy).coerceIn(-MAX_ANGLE, MAX_ANGLE)
        return (tan(angle) * weight).coerceIn(-MAX_SLOPE, MAX_SLOPE)
    }

    /** One step of a low-pass filter: smooths sensor jitter. */
    fun smooth(prev: Float, next: Float, alpha: Float = 0.18f): Float = prev + (next - prev) * alpha
}

/** Live tilt readings, written by the sensor thread and read each frame. */
class TiltReading {
    @Volatile var slope = 0f
    /** Sideways acceleration (m/s², device x), smoothed: shakes and quick moves slosh the water. */
    @Volatile var sideways = 0f
    @Volatile var available = false
}

/**
 * Listens to gravity (fused, else the raw accelerometer low-passed) and linear acceleration only
 * while the screen is resumed and [enabled]; unregisters as soon as it's not.
 */
@Composable
fun rememberTilt(enabled: Boolean): TiltReading {
    val context = LocalContext.current
    val reading = remember { TiltReading() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(enabled, lifecycle) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val gravity = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val accel = if (gravity == null) sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) else null
        val linear = sm?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        var g = floatArrayOf(0f, 9.81f, 0f)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                when (e.sensor.type) {
                    Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                        val a = if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) 0.1f else 0.5f
                        g = floatArrayOf(WaterTilt.smooth(g[0], e.values[0], a), WaterTilt.smooth(g[1], e.values[1], a), WaterTilt.smooth(g[2], e.values[2], a))
                        reading.slope = WaterTilt.smooth(reading.slope, WaterTilt.targetSlope(g[0], g[1], g[2]))
                    }
                    Sensor.TYPE_LINEAR_ACCELERATION -> reading.sideways = WaterTilt.smooth(reading.sideways, e.values[0], 0.35f)
                }
            }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
        }
        fun register() {
            if (!enabled || sm == null) return
            val main = gravity ?: accel ?: return
            reading.available = true
            sm.registerListener(listener, main, SensorManager.SENSOR_DELAY_GAME)
            linear?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        }
        fun unregister() {
            sm?.unregisterListener(listener)
            reading.sideways = 0f
        }
        val observer = LifecycleEventObserver { _, ev ->
            when (ev) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            unregister()
            reading.available = false
            reading.slope = 0f
        }
    }
    return reading
}
