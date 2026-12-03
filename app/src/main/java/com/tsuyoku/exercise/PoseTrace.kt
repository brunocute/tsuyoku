package com.tsuyoku.exercise

import com.tsuyoku.pushup.Keypoint
import java.util.Locale

/**
 * A recorded stream of pose frames ("Export pose trace" from "Test with a video"). The same
 * text replays through any tracker in unit tests, so real videos become test fixtures.
 *
 * Format, one frame per line after a `#` header:
 * `timestampMs,imageWidth,imageHeight,id:x:y:likelihood;id:x:y:likelihood;...`
 */
object PoseTrace {
    const val HEADER = "# tsuyoku pose trace v1\ntimestampMs,imageWidth,imageHeight,landmarks"

    fun line(frame: PoseFrame): String = buildString {
        append(frame.timestampMs).append(',').append(frame.imageWidth).append(',').append(frame.imageHeight).append(',')
        frame.keypoints.entries.sortedBy { it.key }.joinTo(this, ";") { (id, k) ->
            String.format(Locale.US, "%d:%.1f:%.1f:%.3f", id, k.x, k.y, k.likelihood)
        }
    }

    fun parse(text: String, model: PoseModel = PoseModel.ACCURATE): List<PoseFrame> = text.lineSequence().mapNotNull { raw ->
        val l = raw.trim()
        if (l.isEmpty() || l.startsWith("#") || l.startsWith("timestampMs")) return@mapNotNull null
        val parts = l.split(',', limit = 4)
        if (parts.size < 3) return@mapNotNull null
        runCatching {
            val points = parts.getOrNull(3).orEmpty().split(';').filter { it.isNotBlank() }.associate { p ->
                val f = p.split(':')
                f[0].toInt() to Keypoint(f[1].toFloat(), f[2].toFloat(), f[3].toFloat())
            }
            PoseFrame(parts[1].toInt(), parts[2].toInt(), points, parts[0].toLong(), model, null)
        }.getOrNull()
    }.toList()

    /** One frame's result, for the phase timeline and the list of counted and rejected reps. */
    data class Step(val timestampMs: Long, val count: Int, val phaseLabel: String, val tone: Tone, val event: TrackerEvent?)

    /** Runs every frame through [tracker] and returns what it reported at each. */
    fun replay(frames: List<PoseFrame>, tracker: ExerciseTracker): List<Step> = frames.map { f ->
        val u = tracker.onFrame(f)
        Step(f.timestampMs, u.count, u.phaseLabel, u.phaseTone, u.event)
    }
}
