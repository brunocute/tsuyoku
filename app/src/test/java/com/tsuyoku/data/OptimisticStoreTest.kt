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
    private fun tempFile(): File = Files.createTempDirectory("store").toFile().resolve("water.json")

    @Test
    fun changeShowsBeforeTheWriteFinishes() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val f = tempFile()
        val store = JsonStore(f, WaterLog.serializer(), WaterLog(), writer = { file, text -> runBlocking { gate.await() }; atomicWrite(file, text) })
        val repo = WaterRepository(store)
        val job = launch(kotlinx.coroutines.Dispatchers.Default) { repo.add(250) }
        // Wait until the change is visible; the write is still blocked.
        while (repo.log.value.entries.isEmpty()) yield()
        assertEquals(250, repo.log.value.entries.single().ml)
        assertFalse(f.exists())
        gate.complete(Unit)
        job.join()
        assertTrue(f.readText().contains("250"))
    }

    @Test
    fun failedWriteRollsBackOnlyThatChangeAndReports() = runBlocking {
        var fail = false
        val f = tempFile()
        val store = JsonStore(f, WaterLog.serializer(), WaterLog(), writer = { file, text -> if (fail) throw IOException("disk full") else atomicWrite(file, text) })
        val repo = WaterRepository(store)
        repo.add(250)
        val reported = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { kotlinx.coroutines.withTimeout(2_000) { SaveErrors.events.first() } }
        yield()
        fail = true
        repo.add(500)
        assertEquals(listOf(250), repo.log.value.entries.map { it.ml }) // rolled back, earlier drink kept
        assertEquals("water", reported.await())
        // The file still holds the earlier drink; reloading loses nothing that was saved.
        val reloaded = JsonStore(f, WaterLog.serializer(), WaterLog())
        assertEquals(listOf(250), reloaded.value.entries.map { it.ml })
    }

    @Test
    fun fastRepeatedTapsAllLandInOrder() = runBlocking {
        val f = tempFile()
        val repo = WaterRepository(JsonStore(f, WaterLog.serializer(), WaterLog()))
        (1..40).map { i -> async(kotlinx.coroutines.Dispatchers.Default) { repo.add(i) } }.awaitAll()
        assertEquals(40, repo.log.value.entries.size)
        assertEquals((1..40).sum(), repo.log.value.entries.sumOf { it.ml })
        val reloaded = JsonStore(f, WaterLog.serializer(), WaterLog())
        assertEquals(repo.log.value, reloaded.value)
    }

    @Test
    fun undoRemovesTheAddAndRestorePutsADeleteBack() = runBlocking {
        val repo = WaterRepository(JsonStore(tempFile(), WaterLog.serializer(), WaterLog()))
        val first = repo.add(250, atMs = 1_000)!!
        val second = repo.add(300, atMs = 2_000)!!
        repo.delete(second.id) // Undo of the add
        assertEquals(listOf(first), repo.log.value.entries)
        repo.delete(first.id)
        repo.restore(first) // Undo of the delete
        repo.restore(first) // a double tap on Undo doesn't duplicate
        assertEquals(listOf(first), repo.log.value.entries)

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
