package com.tsuyoku.run

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

/** A tiny vector-tile writer, for made-up streets. */
object TileWriter {
    class Road(val klass: String, val points: List<Pair<Int, Int>>, val brunnel: String? = null)

    private fun ByteArrayOutputStream.varint(value: Long) {
        var v = value
        while (v and 0x7f.inv().toLong() != 0L) { write((v and 0x7f or 0x80).toInt()); v = v ushr 7 }
        write(v.toInt())
    }
    private fun message(build: ByteArrayOutputStream.() -> Unit) = ByteArrayOutputStream().apply(build).toByteArray()
    private fun ByteArrayOutputStream.bytes(field: Int, content: ByteArray) {
        varint((field shl 3 or 2).toLong()); varint(content.size.toLong()); write(content)
    }
    private fun zigzag(n: Int) = ((n shl 1) xor (n shr 31)).toLong()

    fun tile(roads: List<Road>, layer: String = "transportation"): ByteArray = message {
        val keys = listOf("class", "brunnel")
        val values = (roads.map { it.klass } + roads.mapNotNull { it.brunnel }).distinct()
        bytes(3, message {
            bytes(1, layer.toByteArray())
            for (road in roads) bytes(2, message {
                bytes(2, message {
                    varint(0); varint(values.indexOf(road.klass).toLong())
                    road.brunnel?.let { varint(1); varint(values.indexOf(it).toLong()) }
                })
                varint(3 shl 3); varint(2)
                bytes(4, message {
                    var x = 0
                    var y = 0
                    road.points.forEachIndexed { i, (px, py) ->
                        if (i == 0) varint(1L shl 3 or 1)
                        if (i == 1) varint(((road.points.size - 1).toLong() shl 3) or 2)
                        varint(zigzag(px - x)); varint(zigzag(py - y))
                        x = px; y = py
                    }
                })
            })
            keys.forEach { bytes(3, it.toByteArray()) }
            values.forEach { v -> bytes(4, message { bytes(1, v.toByteArray()) }) }
            varint(5 shl 3); varint(4096)
        })
    }
}

class PathDataTest {
    private val id = Tiles.at(51.5, -0.1)

    private fun graph(vararg roads: TileWriter.Road) =
        PathGraph.build(listOf(Tiles.Placed(id, Mvt.roads(TileWriter.tile(roads.toList())))), 51.5, -0.1)

    /** Can you walk from one node to every other? */
    private fun connected(g: PathGraph): Boolean {
        val seen = HashSet<Int>()
        val todo = ArrayDeque(listOf(0))
        while (todo.isNotEmpty()) {
            val n = todo.removeFirst()
            if (seen.add(n)) g.edgesAt[n].forEach { todo.add(g.edgeA[it]); todo.add(g.edgeB[it]) }
        }
        return seen.size == g.nodeX.size
    }

    @Test
    fun walkableWaysAreReadAndMotorwaysAndRailLeftOut() {
        val roads = Mvt.roads(
            TileWriter.tile(
                listOf("path", "minor", "motorway", "rail", "ferry", "primary").mapIndexed { i, c ->
                    TileWriter.Road(c, listOf(100 to i * 100, 900 to i * 100, 900 to i * 100 + 50))
                },
            ),
        )
        assertEquals(4096, roads.extent)
        assertEquals(3, roads.lines.size)
        assertEquals(listOf(100, 900, 900), roads.lines[0].xs.toList())
        assertEquals(listOf(0, 0, 50), roads.lines[0].ys.toList())
        assertTrue(Mvt.roads(TileWriter.tile(emptyList(), layer = "water")).lines.isEmpty())
    }

    @Test
    fun streetsJoinWhereTheyCrossOrEndOnOneAnother() {
        val across = TileWriter.Road("minor", listOf(0 to 1000, 2000 to 1000))
        assertTrue("crossroads", connected(graph(across, TileWriter.Road("minor", listOf(1000 to 0, 1000 to 2000)))))
        assertTrue("T-junction", connected(graph(across, TileWriter.Road("path", listOf(1000 to 999, 1000 to 2000)))))
        assertTrue("a bridge passes over", !connected(graph(across, TileWriter.Road("minor", listOf(1000 to 0, 1000 to 2000), "bridge"))))
        assertTrue("near is not joined", !connected(graph(across, TileWriter.Road("path", listOf(1000 to 1040, 1000 to 2000)))))
    }

    @Test
    fun aStreetCarriesOnIntoTheNextTile() {
        // Both tiles draw into their buffers, past the shared edge.
        fun tile(x: Int, from: Int, to: Int) =
            Tiles.Placed(Tiles.Id(id.x + x, id.y), Mvt.roads(TileWriter.tile(listOf(TileWriter.Road("minor", listOf(from to 500, to to 500))))))
        val g = PathGraph.build(listOf(tile(0, 3000, 4160), tile(1, -64, 800)), 51.5, -0.1)
        assertTrue(connected(g))
        assertEquals(3, g.nodeX.size)
    }

    @Test
    fun theGraphSitsWhereTheTileIs() {
        val g = graph(TileWriter.Road("minor", listOf(0 to 0, 4096 to 0)))
        val (lat, lon) = g.latLon(g.nodeX[0], g.nodeY[0])
        assertEquals(id, Tiles.at(lat - 0.0001, lon + 0.0001))
        // A zoom-14 tile at 51.5° is about 1.5 km wide.
        assertEquals(1523.0, g.edgeLength.single(), 5.0)
        assertEquals(1, g.near(g.nodeX[0] + 100, g.nodeY[0] - 8, 20.0).size)
        assertTrue(g.near(g.nodeX[0] + 100, g.nodeY[0] - 30, 20.0).isEmpty())
    }

    @Test
    fun tilesAreFetchedOnceAndTheCacheStaysSmall() {
        val dir = Files.createTempDirectory("tiles").toFile()
        val asked = ArrayList<String>()
        val tile = TileWriter.tile(listOf(TileWriter.Road("path", listOf(0 to 0, 100 to 100))))
        fun tiles(max: Long = 1_000_000) = PathTiles(dir, max) { url ->
            asked += url
            if (url == PathTiles.SOURCE) """{"tiles":["https://example.test/{z}/{x}/{y}.pbf"]}""".toByteArray() else tile
        }
        assertEquals(1, tiles().load(listOf(id))!!.single().roads.lines.size)
        assertEquals(listOf(PathTiles.SOURCE, "https://example.test/14/${id.x}/${id.y}.pbf"), asked)
        asked.clear()
        assertEquals(1, tiles().load(listOf(id))!!.size)
        assertTrue("from the cache", asked.isEmpty())
        tiles(max = 2L * tile.size).load((1..5).map { Tiles.Id(id.x + it, id.y) })
        assertTrue(File(dir, "").listFiles()!!.sumOf { it.length() } <= 2L * tile.size)
        assertNull("offline", PathTiles(dir) { null }.load(listOf(Tiles.Id(1, 1))))
        dir.deleteRecursively()
    }

    @Test
    fun aRouteAsksForEveryTileItPasses() {
        val route = listOf(listOf(RunPoint(51.5, -0.10, 0), RunPoint(51.5, -0.04, 1)))
        val ids = Tiles.along(route)
        val first = Tiles.at(51.5, -0.10).x
        val last = Tiles.at(51.5, -0.04).x
        assertTrue((first..last).all { x -> ids.any { it.x == x } })
    }
}
