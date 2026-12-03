package com.tsuyoku.exercise

import com.tsuyoku.data.ExerciseType
import com.tsuyoku.pushup.Keypoint
import com.tsuyoku.pushup.Landmarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pose traces exported from "Test with a video" become fixtures: put one in
 * src/test/resources/posetraces named `<exercise>__count<N>__<anything>.csv` (for example
 * `muscle_up__count0__arm-raises.csv`) and [everyTraceFixtureCountsAsNamed] checks it.
 */
class PoseTraceTest {
    private fun kp(x: Number, y: Number) = Keypoint(x.toFloat(), y.toFloat(), 0.95f)

    private fun muscleUpPose(t: Double): Map<Int, Keypoint> {
        val barY = 300.0
        val sy = barY + 160.0 - t * 250.0
        val bend = if (t in 0.15..0.85) 70.0 else 6.0
        return mapOf(
            Landmarks.LEFT_SHOULDER to kp(250, sy), Landmarks.RIGHT_SHOULDER to kp(350, sy),
            Landmarks.LEFT_ELBOW to kp(250 - bend, (sy + barY) / 2), Landmarks.RIGHT_ELBOW to kp(350 + bend, (sy + barY) / 2),
            Landmarks.LEFT_WRIST to kp(250, barY), Landmarks.RIGHT_WRIST to kp(350, barY),
        )
    }

    private fun syntheticTrace(reps: Int): List<PoseFrame> {
        val ts = List(20) { 0.0 } + List(reps) { (1..20).map { it / 20.0 } + List(6) { 1.0 } + (19 downTo 0).map { it / 20.0 } + List(8) { 0.0 } }.flatten()
        return ts.mapIndexed { i, t -> PoseFrame(600, 900, muscleUpPose(t), i * 33L, PoseModel.ACCURATE, null) }
    }

    @Test
    fun traceRoundTripsAndReplaysToTheSameCount() {
        val frames = syntheticTrace(reps = 2)
        val text = PoseTrace.HEADER + "\n" + frames.joinToString("\n") { PoseTrace.line(it) }
        val parsed = PoseTrace.parse(text)
        assertEquals(frames.size, parsed.size)
        assertEquals(frames[30].timestampMs, parsed[30].timestampMs)
        assertEquals(frames[30].keypoints[Landmarks.LEFT_ELBOW]!!.x, parsed[30].keypoints[Landmarks.LEFT_ELBOW]!!.x, 0.06f)
        val steps = PoseTrace.replay(parsed, trackerFor(ExerciseType.MUSCLE_UP))
        assertEquals(2, steps.last().count)
        assertEquals(2, steps.count { it.event is TrackerEvent.Counted })
    }

    @Test
    fun everyTraceFixtureCountsAsNamed() {
        val dir = javaClass.classLoader!!.getResource("posetraces")?.let { File(it.toURI()) } ?: return
        val files = dir.listFiles { f -> f.name.endsWith(".csv") }.orEmpty()
        for (f in files) {
            val m = Regex("""^([a-z_]+)__count(\d+)__.*\.csv$""").find(f.name) ?: continue
            val type = ExerciseType.valueOf(m.groupValues[1].uppercase())
            val expected = m.groupValues[2].toInt()
            val steps = PoseTrace.replay(PoseTrace.parse(f.readText()), trackerFor(type))
            assertEquals("${f.name}", expected, steps.lastOrNull()?.count ?: 0)
        }
        assertTrue(true)
    }
}
