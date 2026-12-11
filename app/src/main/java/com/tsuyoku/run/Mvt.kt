package com.tsuyoku.run

/** A road or path from a vector tile, in the tile's own units (0..extent, spilling into its buffer). */
class TileLine(val xs: IntArray, val ys: IntArray, /** On the ground: not a bridge or a tunnel. */ val level: Boolean)

class TileRoads(val extent: Int, val lines: List<TileLine>)

/** Reads the walkable lines of the `transportation` layer out of a Mapbox Vector Tile (protobuf). */
object Mvt {
    /** OpenMapTiles classes you can run along. Motorways, rail, transit and ferries are left out. */
    private val WALKABLE = setOf("trunk", "primary", "secondary", "tertiary", "minor", "service", "track", "path", "pier")

    fun roads(tile: ByteArray): TileRoads {
        val reader = Pb(tile, 0, tile.size)
        while (reader.more) {
            val key = reader.varint().toInt()
            if (key == (3 shl 3 or 2)) layer(reader.message())?.let { return it }
            else reader.skip(key and 7)
        }
        return TileRoads(4096, emptyList())
    }

    /** Null unless this is the transportation layer. */
    private fun layer(layer: Pb): TileRoads? {
        var name = ""
        var extent = 4096
        val features = ArrayList<Pb>()
        val keys = ArrayList<String>()
        val values = ArrayList<String?>()
        while (layer.more) {
            val key = layer.varint().toInt()
            when (key) {
                1 shl 3 or 2 -> name = layer.message().text()
                2 shl 3 or 2 -> features += layer.message()
                3 shl 3 or 2 -> keys += layer.message().text()
                4 shl 3 or 2 -> values += stringValue(layer.message())
                5 shl 3 -> extent = layer.varint().toInt()
                else -> layer.skip(key and 7)
            }
        }
        if (name != "transportation") return null
        val lines = ArrayList<TileLine>()
        for (feature in features) {
            val tags = HashMap<String, String?>()
            var type = 0
            var geometry: Pb? = null
            while (feature.more) {
                val key = feature.varint().toInt()
                when (key) {
                    2 shl 3 or 2 -> {
                        val t = feature.message()
                        while (t.more) {
                            val k = t.varint().toInt()
                            val v = t.varint().toInt()
                            tags[keys[k]] = values[v]
                        }
                    }
                    3 shl 3 -> type = feature.varint().toInt()
                    4 shl 3 or 2 -> geometry = feature.message()
                    else -> feature.skip(key and 7)
                }
            }
            if (type != LINE || tags["class"] !in WALKABLE || tags["foot"] == "no") continue
            val level = tags["brunnel"].let { it != "bridge" && it != "tunnel" }
            geometry?.let { decode(it, level, lines) }
        }
        return TileRoads(extent, lines)
    }

    private fun stringValue(value: Pb): String? {
        while (value.more) {
            val key = value.varint().toInt()
            if (key == (1 shl 3 or 2)) return value.message().text()
            value.skip(key and 7)
        }
        return null
    }

    /** Drawing commands: move to starts a line, line to extends it; coordinates are zigzag deltas. */
    private fun decode(g: Pb, level: Boolean, into: MutableList<TileLine>) {
        var x = 0
        var y = 0
        val xs = ArrayList<Int>()
        val ys = ArrayList<Int>()
        fun flush() {
            if (xs.size >= 2) into += TileLine(xs.toIntArray(), ys.toIntArray(), level)
            xs.clear(); ys.clear()
        }
        while (g.more) {
            val command = g.varint().toInt()
            val id = command and 7
            if (id == 7) continue
            repeat(command ushr 3) {
                if (id == 1) flush()
                x += zigzag(g.varint().toInt())
                y += zigzag(g.varint().toInt())
                xs += x; ys += y
            }
        }
        flush()
    }

    private fun zigzag(n: Int) = (n ushr 1) xor -(n and 1)

    private const val LINE = 2

    /** Just enough protobuf. */
    private class Pb(private val bytes: ByteArray, private var pos: Int, private val end: Int) {
        val more get() = pos < end

        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                require(pos < end && shift < 64) { "bad tile" }
                val b = bytes[pos++].toInt()
                result = result or ((b and 0x7f).toLong() shl shift)
                if (b >= 0) return result
                shift += 7
            }
        }

        /** A length-delimited field's contents. */
        fun message(): Pb {
            val length = varint().toInt()
            require(length in 0..end - pos) { "bad tile" }
            return Pb(bytes, pos, pos + length).also { pos += length }
        }

        fun text(): String = String(bytes, pos, end - pos, Charsets.UTF_8)

        fun skip(wireType: Int) {
            when (wireType) {
                0 -> varint()
                1 -> pos += 8
                2 -> message()
                5 -> pos += 4
                else -> error("bad tile")
            }
        }
    }
}
