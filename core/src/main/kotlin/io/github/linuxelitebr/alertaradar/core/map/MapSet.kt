package io.github.linuxelitebr.alertaradar.core.map

import io.github.linuxelitebr.alertaradar.core.Geo
import java.io.Closeable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor

/** Os níveis de detalhe dos arquivos, e em que ampliação cada um aparece. */
object MapLevel {
    const val COUNTRY = 0
    const val REGION = 1
    const val NEAR = 2
    const val STREET = 3

    /** Postos de combustível. À parte, para só serem lidos quando a pessoa liga. */
    const val STATIONS = 4

    const val REGION_ZOOM = 6.5
    const val NEAR_ZOOM = 9.5
    const val STREET_ZOOM = 12.0

    /** De mais longe, os postos das cidades virariam uma mancha. */
    const val STATIONS_ZOOM = 10.0

    /** De baixo para cima. As ruas somam-se às vias principais, que vêm no arquivo do Brasil. */
    fun shownAt(zoom: Double): List<Int> = when {
        zoom < REGION_ZOOM -> listOf(COUNTRY)
        zoom < NEAR_ZOOM -> listOf(REGION)
        zoom < STREET_ZOOM -> listOf(NEAR)
        else -> listOf(STREET, NEAR)
    }
}

/** Uma célula de um dos arquivos abertos. */
data class CellKey(val file: Int, val level: Int, val column: Int, val row: Int)

/** Os mapas baixados, vistos como um só. Na divisa, dois estados podem ter a mesma célula, e valem as duas. */
class MapSet(private val files: List<MapFile>) : Closeable {
    val isEmpty get() = files.isEmpty()
    val hasCountry get() = files.any { MapLevel.NEAR in it.levels }

    /** Os mapas publicados até a versão 0.11.0 não têm postos. */
    val hasStations get() = files.any { MapLevel.STATIONS in it.levels }

    /** Há ruas de um estado baixado na célula do centro ou nas vizinhas. */
    fun hasStreetsAt(camera: MapCamera): Boolean = files.any { file ->
        if (MapLevel.STREET !in file.levels) return@any false
        val side = file.side(MapLevel.STREET)
        val column = floor(Mercator.longitude(camera.x) / side).toInt()
        val row = floor(Mercator.latitude(camera.y) / side).toInt()
        (-1..1).any { dx -> (-1..1).any { dy -> file.has(MapLevel.STREET, column + dx, row + dy) } }
    }

    fun visible(frame: MapFrame, stations: Boolean = false): List<CellKey> {
        val zoom = frame.camera.zoom
        val extra = if (stations && zoom >= MapLevel.STATIONS_ZOOM) listOf(MapLevel.STATIONS) else emptyList()
        return (MapLevel.shownAt(zoom) + extra).flatMap { level -> visible(frame, level) }
    }

    private fun visible(frame: MapFrame, level: Int): List<CellKey> {
        val owners = files.withIndex().filter { level in it.value.levels }
        return owners.groupBy { it.value.side(level) }.flatMap { (side, same) ->
            frame.cells(side).flatMap { (column, row) ->
                same.filter { it.value.has(level, column, row) }.map { CellKey(it.index, level, column, row) }
            }
        }
    }

    /** As células do nível que tocam o quadrado de [meters] para cada lado do lugar. */
    fun around(level: Int, latitude: Double, longitude: Double, meters: Double): List<MapCell> {
        val dLat = meters / Geo.METERS_PER_DEGREE
        val dLon = dLat / cos(latitude * PI / 180).coerceAtLeast(0.01)
        return files.filter { level in it.levels }.flatMap { file ->
            val side = file.side(level)
            (floor((longitude - dLon) / side).toInt()..floor((longitude + dLon) / side).toInt()).flatMap { column ->
                (floor((latitude - dLat) / side).toInt()..floor((latitude + dLat) / side).toInt())
                    .mapNotNull { row -> file.read(level, column, row) }
            }
        }
    }

    fun read(key: CellKey): MapCell? = files[key.file].read(key.level, key.column, key.row)

    override fun close() = files.forEach(MapFile::close)
}
