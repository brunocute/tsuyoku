package com.tsuyoku.data

import com.tsuyoku.run.RunPoint
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class SavedRun(
    val id: String = UUID.randomUUID().toString(),
    val startedAtMs: Long,
    val endedAtMs: Long,
    val activeDurationMs: Long,
    val distanceM: Double,
    /** Route as segments; a pause starts a new segment. */
    val segments: List<List<RunPoint>> = emptyList(),
    /** Time actually moving. 0 in runs saved before this was recorded. */
    val movingMs: Long = 0,
    /** Moving time per speed bucket (dm/s → ms), for calories. Empty in older runs. */
    val speedBuckets: Map<Int, Long> = emptyMap(),
    /** Active calories when saved; null if profile details were missing then. */
    val kcal: Double? = null,
    /** This run's raw GPS log in the app's private gpslogs folder, if one was kept. */
    val rawLogFile: String? = null,
    /** Walk, brisk walk or run. Runs saved before kinds existed load as runs. */
    val kind: ActivityKind = ActivityKind.RUN,
    /** Item 11: the past activity this one raced, if any. */
    val ghostOf: String? = null,
    /** Seconds you beat that ghost by (negative: it was faster); null if you didn't reach its finish. */
    val ghostResultS: Long? = null,
    /** Part of [distanceM] estimated across signal gaps. */
    val estimatedM: Double = 0.0,
    /** [segments] laid onto roads and paths, for drawing; empty if it couldn't be. */
    val snapped: List<List<RunPoint>> = emptyList(),
    /** Recorded with a mock location app: wins no medals or personal bests. */
    val mockLocation: Boolean = false,
) {
    /** The line to draw. Distance, the ghost and personal bests stay with [segments]. */
    val shownSegments: List<List<RunPoint>> get() = snapped.ifEmpty { segments }
}

@Serializable
data class RunLog(val runs: List<SavedRun> = emptyList())

class RunRepository(private val store: JsonStore<RunLog>) {
    val log: StateFlow<RunLog> = store.data

    suspend fun add(run: SavedRun) {
        store.update { it.copy(runs = it.runs + run) }
    }

    suspend fun update(run: SavedRun) {
        store.update { log -> log.copy(runs = log.runs.map { if (it.id == run.id) run else it }) }
    }

    suspend fun delete(id: String) {
        store.update { log -> log.copy(runs = log.runs.filterNot { it.id == id }) }
    }

    /** Puts back a deleted walk or run (Undo), in time order, unless it's already there. */
    suspend fun restore(run: SavedRun) {
        store.update { log -> if (log.runs.any { it.id == run.id }) log else log.copy(runs = (log.runs + run).sortedBy { it.startedAtMs }) }
    }
}
