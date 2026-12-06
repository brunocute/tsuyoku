package com.tsuyoku.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File

/**
 * NEXT2 7: anonymous usage, opt-in. In this version nothing is ever sent anywhere: when the user
 * says yes, what would be sent is written to a local log they can read and delete. No analytics SDK.
 */
object UsageConsent {
    const val QUESTION = "Share anonymous usage to help set break times, rep targets and sets?"
    const val WHAT = "Only: the exercise, reps, target, rest taken, whether you changed the rest or target, and the phone's class (low, mid or high). Never camera, video, location, your name or account."
    const val NOT_YET = "Nothing is sent yet: it's kept in a log on this phone that you can see and delete."

    /** Ask once; never under 18 (a parent's OK isn't collected in this version). */
    fun shouldAsk(usageShare: Boolean?, minor: Boolean): Boolean = usageShare == null && !minor

    /** On only after a yes, and never for under-18s. */
    fun active(usageShare: Boolean?, minor: Boolean): Boolean = usageShare == true && !minor
}

@Serializable
data class UsageRecord(
    val exercise: String,
    val reps: Int,
    val target: Int,
    val restTakenSec: Int,
    val restEdited: Boolean,
    val targetEdited: Boolean,
    val deviceClass: String,
) {
    companion object {
        fun deviceClass(ramGb: Double): String = when { ramGb >= 8 -> "high"; ramGb >= 4 -> "mid"; else -> "low" }
    }
}

/** The local "would be sent" log (usage/would_send.jsonl). */
class UsageLog(dir: File) {
    private val file = File(dir, "would_send.jsonl")

    fun record(r: UsageRecord, active: Boolean) {
        if (!active) return
        file.parentFile?.mkdirs()
        file.appendText(line(r) + "\n")
    }

    fun read(): List<String> = if (file.exists()) file.readLines().filter { it.isNotBlank() } else emptyList()

    /** "Delete what I sent": clears the local log. */
    fun delete() { file.delete() }

    companion object {
        private val json = Json { encodeDefaults = true }
        fun line(r: UsageRecord): String = json.encodeToString(r)
        fun keys(line: String): Set<String> = (Json.parseToJsonElement(line) as JsonObject).keys
    }
}
