package com.tsuyoku.account

import com.tsuyoku.data.AppJson
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * What never leaves the phone, even with cloud backup on (item 31): what you can and can't do yet
 * (abilities, personal ranges, which checks were asked) and the old trainer numbers. Goals and
 * what the coach learned live in goals.json, which isn't backed up at all. The first backup after
 * this update rewrites each cloud file without these keys.
 */
object BackupPrivacy {
    val privateKeys: Map<String, Set<String>> = mapOf(
        "settings.json" to setOf("abilities", "ranges", "abilityAsked"),
        "progress.json" to setOf("trainer"),
    )

    /** The file as it may be sent: [json] without its private keys. */
    fun strip(name: String, json: String): String {
        val keys = privateKeys[name] ?: return json
        val o = AppJson.parseToJsonElement(json) as? JsonObject ?: return json
        return AppJson.encodeToString(JsonElement.serializer(), JsonObject(o.filterKeys { it !in keys }))
    }

    /** [incoming] (from the cloud) with this phone's own private keys put back, never the cloud's. */
    fun keepLocal(name: String, local: String, incoming: String): String {
        val keys = privateKeys[name] ?: return incoming
        val inc = AppJson.parseToJsonElement(incoming) as? JsonObject ?: return incoming
        val loc = AppJson.parseToJsonElement(local) as? JsonObject ?: JsonObject(emptyMap())
        val out = inc.filterKeys { it !in keys } + loc.filterKeys { it in keys }
        return AppJson.encodeToString(JsonElement.serializer(), JsonObject(out))
    }
}
