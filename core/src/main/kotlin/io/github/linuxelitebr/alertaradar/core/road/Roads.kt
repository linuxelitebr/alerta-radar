package io.github.linuxelitebr.alertaradar.core.road

import io.github.linuxelitebr.alertaradar.core.Geo
import io.github.linuxelitebr.alertaradar.core.map.MapCell
import io.github.linuxelitebr.alertaradar.core.map.MapKind
import io.github.linuxelitebr.alertaradar.core.map.Mercator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor

/**
 * As vias em volta de um lugar, tiradas do mapa baixado. Pode ser montada em segundo plano;
 * depois, só uma thread lê, porque as saídas de cada via são calculadas no primeiro uso.
 */
class Roads internal constructor(private val latitude: Double, private val longitude: Double, private val all: List<Road>) {
    private val perDegree = Geo.METERS_PER_DEGREE * cos(latitude * PI / 180)
    private val grid = HashMap<Long, ArrayList<Road>>()
    private val exits = HashMap<Road, Pair<List<Exit>, List<Exit>>>()

    init {
        for (road in all) {
            for (i in 0 until road.last) {
                cells(
                    minOf(road.x[i], road.x[i + 1]), minOf(road.y[i], road.y[i + 1]),
                    maxOf(road.x[i], road.x[i + 1]), maxOf(road.y[i], road.y[i + 1]),
                ).forEach { key ->
                    val roads = grid.getOrPut(key) { ArrayList(4) }
                    if (roads.lastOrNull() !== road) roads += road
                }
            }
        }
    }

    internal fun x(longitude: Double) = (longitude - this.longitude) * perDegree
    internal fun y(latitude: Double) = (latitude - this.latitude) * Geo.METERS_PER_DEGREE

    /** Cada via a até [radius] metros, no ponto mais perto. */
    internal fun near(x: Double, y: Double, radius: Double): List<Snap> = touching(
        (x - radius).toFloat(), (y - radius).toFloat(), (x + radius).toFloat(), (y + radius).toFloat(),
    ).mapNotNull { road -> road.snap(x, y).takeIf { it.distance <= radius } }

    private fun touching(west: Float, south: Float, east: Float, north: Float): Set<Road> {
        val found = LinkedHashSet<Road>()
        cells(west, south, east, north).forEach { key -> grid[key]?.let(found::addAll) }
        return found
    }

    /** Por onde dá para sair desta via andando no sentido [forward], na ordem em que aparecem. */
    internal fun exits(road: Road, forward: Boolean): List<Exit> {
        val both = exits.getOrPut(road) { findExits(road, true) to findExits(road, false) }
        return if (forward) both.first else both.second
    }

    private fun findExits(road: Road, forward: Boolean): List<Exit> {
        val found = ArrayList<Exit>()
        // Alças e bifurcações: outra via começa nesta.
        for (i in 0 until road.last) {
            val near = touching(
                minOf(road.x[i], road.x[i + 1]) - JOIN_METERS, minOf(road.y[i], road.y[i + 1]) - JOIN_METERS,
                maxOf(road.x[i], road.x[i + 1]) + JOIN_METERS, maxOf(road.y[i], road.y[i + 1]) + JOIN_METERS,
            )
            for (other in near) {
                if (other === road) continue
                for (start in listOf(0, other.last)) {
                    val snap = road.snapTo(i, other.x[start].toDouble(), other.y[start].toDouble())
                    if (snap.distance > JOIN_METERS) continue
                    found += exit(road.at[i] + snap.along, road.course(i, forward), other, other.at[start].toDouble(), start == 0)
                }
            }
        }
        // No fim desta, também a via em que ela desemboca, nos dois sentidos.
        val end = if (forward) road.last else 0
        val course = road.course(if (forward) road.last - 1 else 0, forward)
        for (snap in near(road.x[end].toDouble(), road.y[end].toDouble(), JOIN_METERS.toDouble())) {
            if (snap.road === road) continue
            for (way in listOf(true, false)) {
                val left = if (way) snap.road.length - snap.position else snap.position
                if (left > JOIN_METERS) found += exit(road.at[end].toDouble(), course, snap.road, snap.position, way)
            }
        }
        val useful = found.filter { it.turn <= MAX_TURN }
        return if (forward) useful.sortedBy { it.at } else useful.sortedByDescending { it.at }
    }

    private fun exit(at: Double, course: Double, to: Road, position: Double, forward: Boolean) =
        Exit(at, to, position, forward, Geo.angleDifference(to.course(to.segmentAt(position), forward), course))

    private fun cells(west: Float, south: Float, east: Float, north: Float): List<Long> {
        val rows = cell(south)..cell(north)
        return (cell(west)..cell(east)).flatMap { column -> rows.map { row -> key(column, row) } }
    }

    private fun cell(meters: Float) = floor(meters / CELL).toInt()
    private fun key(column: Int, row: Int) = (column.toLong() shl 32) or (row.toLong() and 0xFFFFFFFFL)

    companion object {
        private const val CELL = 250f

        /** Os traços do mapa são simplificados e não guardam os cruzamentos: a folga cobre a diferença. */
        private const val JOIN_METERS = 10f
        private const val MAX_TURN = 135.0

        /** Só o que passa a até [radius] metros do lugar; o resto das células é descartado. */
        fun around(latitude: Double, longitude: Double, radius: Double, cells: List<MapCell>): Roads {
            val perDegree = Geo.METERS_PER_DEGREE * cos(latitude * PI / 180)
            val roads = ArrayList<Road>()
            val lines = cells.flatMap { cell -> cell.lines.map { cell to it } }
            for ((cell, line) in lines) {
                if (line.kind > MapKind.STREET || line.points.size < 4) continue
                val count = line.points.size / 2
                val x = FloatArray(count) {
                    ((Mercator.longitude(cell.originX + line.points[2 * it] * cell.unit) - longitude) * perDegree).toFloat()
                }
                val y = FloatArray(count) {
                    ((Mercator.latitude(cell.originY + line.points[2 * it + 1] * cell.unit) - latitude) * Geo.METERS_PER_DEGREE)
                        .toFloat()
                }
                clip(x, y, radius.toFloat(), roads)
            }
            return Roads(latitude, longitude, roads)
        }

        private fun clip(x: FloatArray, y: FloatArray, radius: Float, into: MutableList<Road>) {
            var start = -1
            for (i in 0 until x.size - 1) {
                val inside = minOf(x[i], x[i + 1]) <= radius && maxOf(x[i], x[i + 1]) >= -radius &&
                    minOf(y[i], y[i + 1]) <= radius && maxOf(y[i], y[i + 1]) >= -radius
                if (inside && start < 0) start = i
                if (start >= 0 && (!inside || i == x.size - 2)) {
                    val end = if (inside) i + 1 else i
                    Road(x.copyOfRange(start, end + 1), y.copyOfRange(start, end + 1)).let { if (it.length > 0) into += it }
                    start = -1
                }
            }
        }
    }
}
