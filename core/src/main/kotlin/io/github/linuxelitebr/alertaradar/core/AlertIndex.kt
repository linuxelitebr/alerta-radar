package io.github.linuxelitebr.alertaradar.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor

/** Grade de células de cerca de 1 km, para não percorrer a base inteira a cada posição do GPS. */
class AlertIndex(val points: List<AlertPoint>, private val twins: Map<AlertPoint, AlertPoint> = emptyMap()) {
    constructor(merged: Merged) : this(merged.points, merged.twins)

    /** O mesmo lugar visto pela outra base. */
    fun twinOf(point: AlertPoint): AlertPoint? = twins[point]

    /** Quantos lugares há de cada tipo, contando cada par uma vez. */
    fun countByType(): Map<AlertType, Int> {
        val counted = HashSet<AlertPoint>()
        return points.filter { point -> twins[point] !in counted && counted.add(point) }.groupingBy { it.type }.eachCount()
    }

    private val cells: Map<Long, List<AlertPoint>> = points.groupBy { key(cell(it.latitude), cell(it.longitude)) }

    fun near(latitude: Double, longitude: Double, radius: Double): List<AlertPoint> {
        val dLat = radius / Geo.METERS_PER_DEGREE
        val dLon = dLat / cos(latitude * PI / 180).coerceAtLeast(0.01)
        val found = ArrayList<AlertPoint>()
        for (y in cell(latitude - dLat)..cell(latitude + dLat)) {
            for (x in cell(longitude - dLon)..cell(longitude + dLon)) {
                cells[key(y, x)]?.filterTo(found) {
                    Geo.distance(latitude, longitude, it.latitude, it.longitude) <= radius
                }
            }
        }
        return found
    }

    /** Já há um ponto igual aqui? A folga cobre o erro do GPS entre duas marcações. */
    fun hasSame(point: AlertPoint, radius: Double = 30.0) =
        near(point.latitude, point.longitude, radius).any { it.type == point.type }

    private fun cell(degrees: Double) = floor(degrees / CELL_DEGREES).toInt()
    private fun key(y: Int, x: Int) = (y.toLong() shl 32) or (x.toLong() and 0xFFFFFFFFL)

    private companion object {
        const val CELL_DEGREES = 0.01
    }
}
