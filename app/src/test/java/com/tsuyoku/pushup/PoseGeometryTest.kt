package com.tsuyoku.pushup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseGeometryTest {

    private fun kp(x: Number, y: Number, l: Float = 0.9f) = Keypoint(x.toFloat(), y.toFloat(), l)

    @Test
    fun elbowAngles() {
        assertEquals(90.0, angleDegrees(kp(0, -10), kp(0, 0), kp(10, 0))!!, 1e-6)
        assertEquals(180.0, angleDegrees(kp(-10, 0), kp(0, 0), kp(10, 0))!!, 1e-6)
        assertEquals(45.0, angleDegrees(kp(10, 0), kp(0, 0), kp(10, 10))!!, 1e-6)
        // Mirroring the image doesn't change the angle.
        assertEquals(
            angleDegrees(kp(3, 7), kp(0, 0), kp(9, -2))!!,
            angleDegrees(kp(-3, 7), kp(0, 0), kp(-9, -2))!!,
            1e-9,
        )
    }

    @Test
    fun degenerateAngleIsNull() {
        assertNull(angleDegrees(kp(0, 0), kp(0, 0), kp(10, 0)))
    }

    @Test
    fun torsoTilt() {
        assertEquals(0.0, torsoTiltDegrees(kp(0, 100), kp(200, 100))!!, 1e-6)
        assertEquals(90.0, torsoTiltDegrees(kp(100, 0), kp(100, 200))!!, 1e-6)
        assertEquals(45.0, torsoTiltDegrees(kp(0, 0), kp(-50, 50))!!, 1e-6)
    }

    /**
     * Side-view plank facing right. By default the left arm is nearer the camera (smaller z)
     * and the right arm is behind the body. Both are "in frame", as ML Kit reports in practice.
     */
    private fun plank(
        leftArm: Float = 0.95f,
        rightArm: Float = 0.95f,
        leftZ: Float = -50f,
        rightZ: Float = 50f,
        hips: Float = 0.9f,
        standing: Boolean = false,
    ) = buildMap {
        val hip = if (standing) kp(300, 450) else kp(60, 240)
        put(Landmarks.LEFT_SHOULDER, Keypoint(300f, 200f, leftArm, leftZ))
        put(Landmarks.LEFT_ELBOW, Keypoint(300f, 300f, leftArm, leftZ))
        put(Landmarks.LEFT_WRIST, Keypoint(300f, 400f, leftArm, leftZ))
        put(Landmarks.RIGHT_SHOULDER, Keypoint(305f, 200f, rightArm, rightZ))
        put(Landmarks.RIGHT_ELBOW, Keypoint(360f, 290f, rightArm, rightZ))
        put(Landmarks.RIGHT_WRIST, Keypoint(310f, 380f, rightArm, rightZ))
        put(Landmarks.LEFT_HIP, hip.copy(likelihood = hips))
        put(Landmarks.RIGHT_HIP, hip.copy(likelihood = hips))
    }

    @Test
    fun picksVisibleArmAndDetectsPlank() {
        val f = PushUpFeatureExtractor().extract(plank())
        assertEquals(BodySide.LEFT, f.arm!!.side)
        assertEquals(180.0, f.arm!!.elbowAngleDeg, 1e-6)
        assertTrue(f.bodyHorizontal!!)
    }

    @Test
    fun standingIsNotPushUpPosition() {
        val f = PushUpFeatureExtractor().extract(plank(standing = true))
        assertFalse(f.bodyHorizontal!!)
    }

    @Test
    fun hiddenHipsGiveUnknownPosture() {
        val f = PushUpFeatureExtractor().extract(plank(hips = 0.1f))
        assertNull(f.bodyHorizontal)
    }

    @Test
    fun noReliableArmGivesNull() {
        val f = PushUpFeatureExtractor().extract(plank(leftArm = 0.3f, rightArm = 0.2f))
        assertNull(f.arm)
    }

    @Test
    fun picksNearerArmEvenWhenFarArmIsMoreLikely() {
        // The hidden arm can have higher in-frame likelihood; depth decides.
        val f = PushUpFeatureExtractor().extract(plank(leftArm = 0.8f, rightArm = 0.99f, leftZ = -40f, rightZ = 60f))
        assertEquals(BodySide.LEFT, f.arm!!.side)
        val g = PushUpFeatureExtractor().extract(plank(leftZ = 60f, rightZ = -40f))
        assertEquals(BodySide.RIGHT, g.arm!!.side)
    }

    @Test
    fun armOutOfFrameIsNeverPicked() {
        val f = PushUpFeatureExtractor().extract(plank(leftArm = 0.2f, leftZ = -100f, rightZ = 100f))
        assertEquals(BodySide.RIGHT, f.arm!!.side)
    }

    @Test
    fun sideSwitchHasHysteresis() {
        val x = PushUpFeatureExtractor()
        assertEquals(BodySide.LEFT, x.extract(plank(leftZ = -50f, rightZ = 50f)).arm!!.side)
        // Right is slightly nearer (10 px, margin is 25% of a 100 px upper arm): stay on left.
        assertEquals(BodySide.LEFT, x.extract(plank(leftZ = 10f, rightZ = 0f)).arm!!.side)
        // Right is clearly nearer: switch.
        assertEquals(BodySide.RIGHT, x.extract(plank(leftZ = 60f, rightZ = -20f)).arm!!.side)
    }

    @Test
    fun oneLostFrameDoesNotDropSideHysteresis() {
        val x = PushUpFeatureExtractor()
        assertEquals(BodySide.LEFT, x.extract(plank(leftZ = -50f, rightZ = 50f)).arm!!.side)
        // A single frame where neither arm is reliable (motion blur, hand over the lens).
        assertNull(x.extract(plank(leftArm = 0.2f, rightArm = 0.2f)).arm)
        // Right only slightly nearer, inside the switch margin: must stay on the left arm.
        assertEquals(BodySide.LEFT, x.extract(plank(leftZ = 10f, rightZ = 0f)).arm!!.side)
    }
}

class PostureGateTest {
    @Test
    fun briefGlitchesDoNotLeavePosition() {
        val g = PostureGate()
        assertFalse(g.update(null, 0))
        assertFalse(g.update(false, 10))
        assertTrue(g.update(true, 100))
        assertTrue(g.update(false, 300)) // tilt glitch at the bottom of a rep
        assertTrue(g.update(null, 1_500)) // hips briefly out of frame
        assertTrue(g.update(true, 1_600))
    }

    @Test
    fun sustainedUprightOrMissingLeavesPosition() {
        val g = PostureGate()
        g.update(true, 0)
        assertTrue(g.update(false, 500))
        assertFalse(g.update(false, 800))
        g.update(true, 1_000)
        assertFalse(g.update(null, 4_100))
        g.reset()
        assertFalse(g.inPosition)
    }
}
