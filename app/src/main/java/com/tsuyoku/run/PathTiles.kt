package com.tsuyoku.run

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * Path data for the area of a run: the zoom-14 tiles of the same OpenFreeMap source the maps are
 * drawn from, kept in [dir] (at most [maxBytes]). Blocking; call it off the main thread.
 */
class PathTiles(
    private val dir: File,
    private val maxBytes: Long = 50L * 1024 * 1024,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val download: (String) -> ByteArray? = ::httpGet,
) {
    /** All of [ids], or null if any can't be had (offline, say): half a map would mislead. */
    fun load(ids: Collection<Tiles.Id>): List<Tiles.Placed>? {
        if (ids.isEmpty() || ids.size > MAX_TILES) return null
        var template: String? = null
        val out = ids.map { id ->
            val file = File(dir, "${id.x}_${id.y}.pbf")
            val kept = file.takeIf { it.isFile && nowMs() - it.lastModified() < KEEP_MS }
            val bytes = kept?.readBytes() ?: run {
                val url = template ?: tileUrl()?.also { template = it } ?: return null
                val fresh = download(url.replace("{z}", "${Tiles.ZOOM}").replace("{x}", "${id.x}").replace("{y}", "${id.y}"))
                    ?.let(::unzip) ?: return null
                dir.mkdirs()
                file.writeBytes(fresh)
                file.setLastModified(nowMs())
                fresh
            }
            Tiles.Placed(id, runCatching { Mvt.roads(bytes) }.getOrElse { file.delete(); return null })
        }
        trim()
        return out
    }

    /** The source's current tile address, from its TileJSON (it changes when the map data does). */
    private fun tileUrl(): String? = runCatching {
        val json = Json.parseToJsonElement(String(unzip(download(SOURCE)!!)))
        json.jsonObject["tiles"]!!.jsonArray.first().jsonPrimitive.content
    }.getOrNull()

    /** Drops the oldest tiles once the cache is over its size. */
    private fun trim() {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        for (f in files) {
            total += f.length()
            if (total > maxBytes) f.delete()
        }
    }

    private fun unzip(bytes: ByteArray): ByteArray =
        if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) GZIPInputStream(ByteArrayInputStream(bytes)).readBytes()
        else bytes

    companion object {
        const val SOURCE = "https://tiles.openfreemap.org/planet"
        private const val MAX_TILES = 80
        private const val KEEP_MS = 90L * 24 * 3_600_000
        private const val MAX_TILE_BYTES = 8 * 1024 * 1024

        private fun httpGet(url: String): ByteArray? = runCatching {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                if (connection.responseCode != 200 || connection.contentLength > MAX_TILE_BYTES) return@runCatching null
                connection.inputStream.use { it.readBytes() }
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }
}
