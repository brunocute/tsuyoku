package com.tsuyoku.data

import kotlinx.serialization.Serializable

/**
 * What a GPS recording is: a walk, a brisk walk or a run. All three use the same full-screen map,
 * GPS pipeline, pause/resume, lock screen stats, recovery and raw log. The kind picks the
 * calorie table and the words on screen. Runs saved before kinds existed load as [RUN].
 */
@Serializable
enum class ActivityKind(
    val label: String,
    /** "Walking" / "Brisk walking" / "Running", for the live state. */
    val doing: String,
    /** "walk" / "brisk walk" / "run", inside sentences. */
    val noun: String,
    /** Route that opens the map with this kind picked ("run" alone opens it with the last kind). */
    val route: String,
    /** Route that opens the map and starts recording this kind straight away. */
    val startRoute: String,
) {
    WALK("Walk", "Walking", "walk", "walk", "walkstart"),
    BRISK_WALK("Brisk walk", "Brisk walking", "brisk walk", "briskwalk", "briskwalkstart"),
    RUN("Run", "Running", "run", "running", "runstart");

    val walking: Boolean get() = this != RUN

    companion object {
        fun fromRoute(route: String?): ActivityKind? = entries.firstOrNull { it.route == route }

        /** "Walks and runs", or the one kind when every item has it. */
        fun describe(kinds: Collection<ActivityKind>): String = when (kinds.toSet()) {
            setOf(WALK) -> "walks"
            setOf(BRISK_WALK) -> "brisk walks"
            setOf(RUN) -> "runs"
            else -> "walks and runs"
        }
    }
}

/**
 * Speed bands for suggesting a different kind while recording (never switched without asking).
 *
 * Source: the 2024 Adult Compendium of Physical Activities (Herrmann et al., J Sport Health Sci
 * 2024; pacompendium.com/walking) names walking at 3.5-3.9 mph (5.6-6.3 km/h) "brisk" (code 17200,
 * 4.8 MET) and 4.0-4.4 mph "very brisk" (17220, 5.5 MET); slower walking is 17151-17190. The
 * CADENCE-Adults studies (Tudor-Locke et al., IJBNPA 2019, doi:10.1186/s12966-019-0769-6) give
 * 100 steps/min as the heuristic threshold for moderate-intensity walking, which brisk walking
 * meets. The phone measures speed during a recording (GPS), so the bands below are speeds:
 * - brisk walk from 3.5 mph (1.56 m/s, about 10:41 min/km);
 * - back to walk below 3.0 mph (1.34 m/s), a gap so it doesn't flip-flop around the line;
 * - running from about 5 mph (2.24 m/s, 7:27 min/km): people switch from walking to running at
 *   roughly 2.0-2.2 m/s, and sustained faster "walking" is rare outside race walking;
 * - back from a run to walking below 4 mph (1.79 m/s), where the Compendium's running rows start.
 */
object ActivitySuggest {
    const val BRISK_FROM_MPS = 1.56
    const val WALK_BELOW_MPS = 1.34
    const val RUN_FROM_MPS = 2.24
    const val NOT_RUN_BELOW_MPS = 1.79
    /** Moving time needed before suggesting anything. */
    const val MIN_MOVING_MS = 3 * 60_000L

    /**
     * The kind your recent moving speed clearly matches better, or null to keep [current].
     * [recentSpeedMps] is the median moving speed over the last few minutes.
     */
    fun suggest(current: ActivityKind, recentSpeedMps: Double?, movingMs: Long): ActivityKind? {
        val v = recentSpeedMps ?: return null
        if (movingMs < MIN_MOVING_MS) return null
        return when (current) {
            ActivityKind.WALK -> when {
                v >= RUN_FROM_MPS -> ActivityKind.RUN
                v >= BRISK_FROM_MPS -> ActivityKind.BRISK_WALK
                else -> null
            }
            ActivityKind.BRISK_WALK -> when {
                v >= RUN_FROM_MPS -> ActivityKind.RUN
                v < WALK_BELOW_MPS -> ActivityKind.WALK
                else -> null
            }
            ActivityKind.RUN -> when {
                v >= NOT_RUN_BELOW_MPS -> null
                v >= BRISK_FROM_MPS -> ActivityKind.BRISK_WALK
                else -> ActivityKind.WALK
            }
        }
    }
}
