package com.tsuyoku.data

import com.tsuyoku.ui.components.HapticGate
import com.tsuyoku.ui.components.HapticKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class OptimisticStoreTest {
    private fun set(reps: Int, atMs: Long = 1_000) = WorkoutSession(type = ExerciseType.SQUAT, startedAtMs = atMs, endedAtMs = atMs + 1, reps = reps)
    private fun tempFile(): File = Files.createTempDirectory("store").toFile().resolve("workouts.json")

    @Test
    fun changeShowsBeforeTheWriteFinishes() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val f = tempFile()
        val store = JsonStore(f, WorkoutLog.serializer(), WorkoutLog(), writer = { file, text -> runBlocking { gate.await() }; atomicWrite(file, text) })
        val repo = WorkoutRepository(store)
        val job = launch(kotlinx.coroutines.Dispatchers.Default) { repo.add(set(250)) }
        // Wait until the change is visible; the write is still blocked.
        while (repo.log.value.sessions.isEmpty()) yield()
        assertEquals(250, repo.log.value.sessions.single().reps)
        assertFalse(f.exists())
        gate.complete(Unit)
        job.join()
        assertTrue(f.readText().contains("250"))
    }

    @Test
    fun failedWriteRollsBackOnlyThatChangeAndReports() = runBlocking {
        var fail = false
        val f = tempFile()
        val store = JsonStore(f, WorkoutLog.serializer(), WorkoutLog(), writer = { file, text -> if (fail) throw IOException("disk full") else atomicWrite(file, text) })
        val repo = WorkoutRepository(store)
        repo.add(set(250))
        val reported = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { kotlinx.coroutines.withTimeout(2_000) { SaveErrors.events.first() } }
        yield()
        fail = true
        repo.add(set(500))
        assertEquals(listOf(250), repo.log.value.sessions.map { it.reps }) // rolled back, earlier set kept
        assertEquals("workouts", reported.await())
        // The file still holds the earlier set; reloading loses nothing that was saved.
        val reloaded = JsonStore(f, WorkoutLog.serializer(), WorkoutLog())
        assertEquals(listOf(250), reloaded.value.sessions.map { it.reps })
    }

    @Test
    fun fastRepeatedTapsAllLandInOrder() = runBlocking {
        val f = tempFile()
        val repo = WorkoutRepository(JsonStore(f, WorkoutLog.serializer(), WorkoutLog()))
        (1..40).map { i -> async(kotlinx.coroutines.Dispatchers.Default) { repo.add(set(i)) } }.awaitAll()
        assertEquals(40, repo.log.value.sessions.size)
        assertEquals((1..40).sum(), repo.log.value.sessions.sumOf { it.reps })
        val reloaded = JsonStore(f, WorkoutLog.serializer(), WorkoutLog())
        assertEquals(repo.log.value, reloaded.value)
    }

    @Test
    fun undoRemovesTheAddAndRestorePutsADeleteBack() = runBlocking {
        val repo = WorkoutRepository(JsonStore(tempFile(), WorkoutLog.serializer(), WorkoutLog()))
        val first = set(25, atMs = 1_000).also { repo.add(it) }
        val second = set(30, atMs = 2_000).also { repo.add(it) }
        repo.delete(second.id) // Undo of the add
        assertEquals(listOf(first), repo.log.value.sessions)
        repo.delete(first.id)
        repo.restore(first) // Undo of the delete
        repo.restore(first) // a double tap on Undo doesn't duplicate
        assertEquals(listOf(first), repo.log.value.sessions)

        val runs = RunRepository(JsonStore(tempFile(), RunLog.serializer(), RunLog()))
        val a = SavedRun(id = "a", startedAtMs = 1, endedAtMs = 2, distanceM = 100.0, activeDurationMs = 1)
        val b = SavedRun(id = "b", startedAtMs = 5, endedAtMs = 6, distanceM = 200.0, activeDurationMs = 1)
        runs.add(a); runs.add(b)
        runs.delete("a")
        runs.restore(a)
        assertEquals(listOf("a", "b"), runs.log.value.runs.map { it.id }) // back in time order

        val sets = WorkoutRepository(JsonStore(tempFile(), WorkoutLog.serializer(), WorkoutLog()))
        val s = WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = 10, endedAtMs = 20, reps = 12)
        sets.add(s); sets.delete(s.id); sets.restore(s)
        assertEquals(listOf(s), sets.log.value.sessions)
    }

    @Test
    fun hapticGateDropsDoublesAndConstantBuzzing() {
        var t = 1_000L
        val gate = HapticGate { t }
        assertTrue(gate.allow(HapticKind.TAP))
        assertFalse(gate.allow(HapticKind.SUCCESS)) // same tap, within 25 ms
        t += 30
        assertTrue(gate.allow(HapticKind.SUCCESS))
        // Wheel flung fast: ticks every 10 ms only buzz every 40 ms.
        var buzzes = 0
        repeat(100) { t += 10; if (gate.allow(HapticKind.TICK)) buzzes++ }
        assertEquals(25, buzzes)
        t += 1_000
        assertTrue(gate.allow(HapticKind.WARNING))
        t += 100
        assertFalse(gate.allow(HapticKind.WARNING))
    }
}
