package com.tsuyoku.account

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Test

class JsonMergeTest {
    private fun j(s: String): JsonElement = Json.parseToJsonElement(s)
    private fun m(p: String, c: String) = JsonMerge.merge(j(p), j(c))

    @Test fun recordsJoinById() {
        val out = m("""{"sessions":[{"id":"a","reps":1},{"id":"b","reps":2}]}""", """{"sessions":[{"id":"b","reps":9},{"id":"c","reps":3}]}""")
        assertEquals(j("""{"sessions":[{"id":"a","reps":1},{"id":"b","reps":2},{"id":"c","reps":3}]}"""), out)
    }

    @Test fun phoneWinsSingleValuesAndKeepsCloudOnlyKeys() {
        assertEquals(j("""{"goalMl":3000,"units":"IMPERIAL"}"""), m("""{"goalMl":3000}""", """{"goalMl":2000,"units":"IMPERIAL"}"""))
    }

    @Test fun plainListsJoinWithoutRepeats() {
        assertEquals(j("""{"fav":["SQUAT","PUSH_UP","PLANK"]}"""), m("""{"fav":["SQUAT","PUSH_UP"]}""", """{"fav":["PUSH_UP","PLANK"]}"""))
    }

    @Test fun emptyPhoneTakesCloud() {
        assertEquals(j("""{"sessions":[{"id":"x"}]}"""), m("""{"sessions":[]}""", """{"sessions":[{"id":"x"}]}"""))
    }
}
