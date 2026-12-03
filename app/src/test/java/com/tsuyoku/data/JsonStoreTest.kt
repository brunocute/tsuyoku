package com.tsuyoku.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JsonStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun store(file: File) = JsonStore(file, WorkoutLog.serializer(), WorkoutLog())

    private fun session(reps: Int) =
        WorkoutSession(type = ExerciseType.PUSH_UP, startedAtMs = 1_000, endedAtMs = 2_000, reps = reps)

    @Test
    fun persistsAcrossInstances() = runTest {
        val file = File(tmp.root, "data/workouts.json")
        store(file).update { it.copy(sessions = it.sessions + session(12)) }
        val reloaded = store(file)
        assertEquals(12, reloaded.value.sessions.single().reps)
    }

    @Test
    fun missingFileGivesDefault() {
        assertTrue(store(File(tmp.root, "nope.json")).value.sessions.isEmpty())
    }

    @Test
    fun corruptFileIsSetAsideNotFatal() {
        val file = File(tmp.root, "workouts.json")
        file.writeText("{not json")
        assertTrue(store(file).value.sessions.isEmpty())
        assertTrue(File(tmp.root, "workouts.json.corrupt").exists())
    }

    @Test
    fun repositoryIgnoresEmptySets() = runTest {
        val repo = WorkoutRepository(store(File(tmp.root, "w.json")))
        repo.add(session(0))
        repo.add(session(5))
        assertEquals(listOf(5), repo.log.value.sessions.map { it.reps })
        repo.delete(repo.log.value.sessions.single().id)
        assertTrue(repo.log.value.sessions.isEmpty())
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val file = File(tmp.root, "w.json")
        file.writeText("""{"sessions":[{"id":"a","type":"PULL_UP","startedAtMs":1,"endedAtMs":2,"reps":3,"future":true}]}""")
        assertEquals(ExerciseType.PULL_UP, store(file).value.sessions.single().type)
    }
}
