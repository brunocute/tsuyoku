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
)

@Serializable
data class RunLog(val runs: List<SavedRun> = emptyList())

class RunRepository(private val store: JsonStore<RunLog>) {
    val log: StateFlow<RunLog> = store.data

    suspend fun add(run: SavedRun) {
        store.update { it.copy(runs = it.runs + run) }
    }

    suspend fun delete(id: String) {
        store.update { log -> log.copy(runs = log.runs.filterNot { it.id == id }) }
    }
}
