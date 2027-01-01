package io.github.linuxelitebr.alertaradar.core.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** Lê os mapas fictícios gerados por scripts/mapa/exemplo.py. */
class MapFileTest {
    @get:Rule val folder = TemporaryFolder()

    private fun sample(name: String): File = File(folder.root, name).also { file ->
        file.writeBytes(checkNotNull(javaClass.getResourceAsStream("/$name")).readBytes())
    }

    @Test
    fun `le o cabecalho`() = MapFile.open(sample("sp.mapa")).use { map ->
        assertEquals(listOf("SP", "São Paulo", "2026-12-28"), listOf(map.code, map.name, map.date))
        assertEquals(setOf(MapLevel.STREET), map.levels)
        assertEquals(0.1, map.side(MapLevel.STREET), 1e-12)
    }

    @Test
    fun `as vias, as siglas e os lugares saem no lugar certo`() = MapFile.open(sample("br.mapa")).use { map ->
        val cell = checkNotNull(map.read(MapLevel.NEAR, -230, -116))
        val road = cell.lines.first { it.kind == MapKind.MOTORWAY }
        assertEquals("BR-999" to "Rod. de Teste", road.ref to road.name)
        assertEquals("" to "Av. de Teste", cell.lines.first { it.kind == MapKind.SECONDARY }.let { it.ref to it.name })
        val y = cell.originY + road.points[1] * cell.unit
        assertEquals(-23.0, Mercator.latitude(y), 2e-5)
        val x = cell.originX + road.points[0] * cell.unit
        assertTrue(Mercator.longitude(x) in -46.2001..-45.8)
    }

    @Test
    fun `uma via que cruza celulas continua na vizinha`() = MapFile.open(sample("br.mapa")).use { map ->
        val ends = (-240..-220).mapNotNull { map.read(MapLevel.NEAR, it, -116) }
            .flatMap { cell ->
                cell.lines.filter { it.kind == MapKind.MOTORWAY }.flatMap { line ->
                    listOf(0, line.points.size - 2).map { cell.originX + line.points[it] * cell.unit }
                }
            }.map { Math.round(Mercator.longitude(it) * 1e5) }.sorted()
        // Cada emenda aparece duas vezes; só as pontas da via aparecem uma.
        val loose = ends.groupingBy { it }.eachCount().filterValues { it == 1 }.keys
        assertTrue("$loose", loose.size <= 2)
    }

    @Test
    fun `celula vazia e nivel ausente devolvem null`() = MapFile.open(sample("sp.mapa")).use { map ->
        assertNull(map.read(MapLevel.STREET, 0, 0))
        assertNull(map.read(MapLevel.COUNTRY, 0, 0))
        assertFalse(map.has(MapLevel.STREET, 0, 0))
    }

    @Test
    fun `arquivo cortado, alheio ou de outra versao nao abre`() {
        val whole = sample("sp.mapa").readBytes()
        val broken = listOf(
            whole.copyOf(whole.size - 1), whole.copyOf(20), whole + 0, "longitude,latitude".toByteArray(), ByteArray(0),
            whole.clone().also { it[4] = 9 },
        )
        for (bytes in broken) {
            val file = folder.newFile().apply { writeBytes(bytes) }
            assertThrows(IOException::class.java) { MapFile.open(file).close() }
        }
    }

    @Test
    fun `conteudo danificado nao derruba o app`() {
        val whole = sample("br.mapa").readBytes()
        for (position in 200 until whole.size step 7) {
            val file = File(folder.root, "ruim.mapa")
            file.writeBytes(whole.clone().also { it[position] = (it[position] + 85).toByte() })
            val map = try {
                MapFile.open(file)
            } catch (_: IOException) {
                continue
            }
            map.use { for (level in it.levels) for (column in -240..-220) for (row in -120..-110) it.read(level, column, row) }
        }
    }

    @Test
    fun `cada ampliacao mostra o seu nivel, e as ruas somam-se as vias principais`() {
        MapSet(listOf(MapFile.open(sample("br.mapa")), MapFile.open(sample("sp.mapa")))).use { maps ->
            fun levels(zoom: Double) =
                maps.visible(MapFrame(MapCamera.at(-23.0, -46.0, zoom), 1080f, 2000f, 2.6f)).map { it.level }.toSet()
            assertEquals(setOf(MapLevel.COUNTRY), levels(4.0))
            assertEquals(setOf(MapLevel.REGION), levels(8.0))
            assertEquals(setOf(MapLevel.NEAR), levels(11.0))
            assertEquals(setOf(MapLevel.NEAR, MapLevel.STREET), levels(14.0))
            maps.visible(MapFrame(MapCamera.at(-23.0, -46.0, 14.0), 1080f, 2000f, 2.6f)).forEach { assertNotNull(maps.read(it)) }
        }
    }

    @Test
    fun `os postos so sao lidos quando ligados e de perto`() {
        MapSet(listOf(MapFile.open(sample("br.mapa")))).use { maps ->
            fun stations(zoom: Double, on: Boolean) =
                maps.visible(MapFrame(MapCamera.at(-23.0, -46.0, zoom), 1080f, 2000f, 2.6f), on)
                    .filter { it.level == MapLevel.STATIONS }
            assertTrue(maps.hasStations)
            assertEquals(emptyList<CellKey>(), stations(14.0, on = false))
            assertEquals(emptyList<CellKey>(), stations(MapLevel.STATIONS_ZOOM - 0.1, on = true))
            val place = stations(14.0, on = true).flatMap { checkNotNull(maps.read(it)).places }.single()
            assertEquals(MapPlace.FUEL to "Posto de Teste", place.rank to place.name)
            assertEquals(-23.0, Mercator.latitude(place.y), 2e-5)
            assertEquals(-46.0, Mercator.longitude(place.x), 2e-5)
        }
        MapSet(listOf(MapFile.open(sample("sp.mapa")))).use { assertFalse(it.hasStations) }
    }

    @Test
    fun `sabe se ha ruas perto do centro`() {
        MapSet(listOf(MapFile.open(sample("br.mapa")), MapFile.open(sample("sp.mapa")))).use { maps ->
            assertTrue(maps.hasStreetsAt(MapCamera.at(-23.0, -46.0, 14.0)))
            assertFalse(maps.hasStreetsAt(MapCamera.at(-22.0, -45.0, 14.0)))
        }
        MapSet(listOf(MapFile.open(sample("br.mapa")))).use {
            assertFalse(it.hasStreetsAt(MapCamera.at(-23.0, -46.0, 14.0)))
        }
    }

    @Test
    fun `um nome por via em cada celula`() {
        fun line(name: String, kind: Int, length: Float) = MapLine(kind, "", name, floatArrayOf(0f, 0f, length, 0f))
        val lines = listOf(line("A", 5, 1f), line("A", 5, 9f), line("", 5, 50f), line("B", 2, 3f))
        val cell = MapCell(0.0, 0.0, 1.0, lines, emptyList())
        assertEquals(listOf("B" to 3f, "A" to 9f), cell.labels().map { it.name to it.length })
    }
}
