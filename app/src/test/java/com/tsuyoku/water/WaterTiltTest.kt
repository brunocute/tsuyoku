package com.tsuyoku.water

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class WaterTiltTest {
    private fun rolled(deg: Double, pitchFromUpright: Double = 0.0): Triple<Float, Float, Float> {
        // Gravity reading for a phone rolled clockwise by [deg] and leaned back by [pitchFromUpright].
        val r = Math.toRadians(deg); val p = Math.toRadians(pitchFromUpright)
        val inPlane = 9.81 * cos(p)
        return Triple((-inPlane * sin(r)).toFloat(), (inPlane * cos(r)).toFloat(), (9.81 * sin(p)).toFloat())
    }

    @Test
    fun uprightIsLevel() {
        val (x, y, z) = rolled(0.0)
        assertEquals(0f, WaterTilt.targetSlope(x, y, z), 0.001f)
    }

    @Test
    fun surfaceStaysLevelWithGravity() {
        // Rolled 20 degrees clockwise: on screen the surface leans the other way, right side up
        // (y down), by tan(20).
        val (x, y, z) = rolled(20.0)
        assertEquals(-Math.tan(Math.toRadians(20.0)).toFloat(), WaterTilt.targetSlope(x, y, z), 0.01f)
        val (x2, y2, z2) = rolled(-20.0)
        assertEquals(Math.tan(Math.toRadians(20.0)).toFloat(), WaterTilt.targetSlope(x2, y2, z2), 0.01f)
    }

    @Test
    fun flatPhoneDoesNotJitter() {
        // Lying flat with a little noise in x and y: level.
        assertEquals(0f, WaterTilt.targetSlope(0.6f, 0.3f, 9.78f), 0.0001f)
        val (x, y, z) = rolled(30.0, pitchFromUpright = 85.0)
        assertEquals(0f, WaterTilt.targetSlope(x, y, z), 0.0001f)
        // Leaning halfway back still tilts, a little less.
        val (a, b, c) = rolled(20.0, pitchFromUpright = 60.0)
        val half = WaterTilt.targetSlope(a, b, c)
        assertTrue(half < 0f && half > -Math.tan(Math.toRadians(20.0)).toFloat())
    }

    @Test
    fun neverPastTheLimitEvenUpsideDown() {
        for (deg in -180..180 step 5) {
            val (x, y, z) = rolled(deg.toDouble())
            val s = WaterTilt.targetSlope(x, y, z)
            assertTrue("$deg -> $s", s in -WaterTilt.MAX_SLOPE..WaterTilt.MAX_SLOPE)
        }
    }

    @Test
    fun smoothingMovesPartWay() {
        assertEquals(0.18f, WaterTilt.smooth(0f, 1f), 0.0001f)
        var v = 0f
        repeat(40) { v = WaterTilt.smooth(v, 1f) }
        assertTrue(v > 0.99f)
    }
}
