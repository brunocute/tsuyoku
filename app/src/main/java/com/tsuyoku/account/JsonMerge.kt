package com.tsuyoku.account

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * First sign-in merge (item 27): nothing from either side is silently lost. Objects merge key by
 * key; lists of records with an "id" (workouts, runs, water entries) are joined by id; plain
 * lists of values (favourites, badges) are joined without repeats. Where both have a different
 * single value (a setting), the phone wins.
 */
object JsonMerge {
    fun merge(phone: JsonElement, cloud: JsonElement): JsonElement = when {
        phone is JsonObject && cloud is JsonObject ->
            JsonObject((phone.keys + cloud.keys).associateWith { k ->
                val p = phone[k]; val c = cloud[k]
                if (p != null && c != null) merge(p, c) else (p ?: c)!!
            })
        phone is JsonArray && cloud is JsonArray -> mergeLists(phone, cloud)
        else -> phone
    }

    private fun id(e: JsonElement): String? = ((e as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull

    private fun mergeLists(phone: JsonArray, cloud: JsonArray): JsonArray {
        val all = phone + cloud
        if (all.isNotEmpty() && all.all { id(it) != null }) {
            val byId = LinkedHashMap<String, JsonElement>()
            phone.forEach { byId[id(it)!!] = it }
            cloud.forEach { c -> val k = id(c)!!; byId[k] = byId[k]?.let { merge(it, c) } ?: c }
            return JsonArray(byId.values.toList())
        }
        if (all.all { it is JsonPrimitive }) return JsonArray(all.distinct())
        // Records without ids: keep the phone's, add the cloud's that aren't already there.
        return JsonArray(phone + cloud.filter { it !in phone })
    }
}
