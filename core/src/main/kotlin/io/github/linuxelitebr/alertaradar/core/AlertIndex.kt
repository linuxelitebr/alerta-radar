package io.github.linuxelitebr.alertaradar.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor

/** Grade de células de cerca de 1 km, para não percorrer a base inteira a cada posição do GPS. */
class AlertIndex(val points: List<AlertPoint>, private val twins: Map<AlertPoint, AlertPoint> = emptyMap()) {
    constructor(merged: Merged) : this(merged.points, merged.twins)

    /** O mesmo lugar visto pela outra base. */
    fun twinOf(point: AlertPoint): AlertPoint? = twins[point]

    /** Quantos lugares há de cada tipo, contando cada par uma vez. */
    fun countByType(): Map<AlertType, Int> {
        val repeated = HashSet<AlertPoint>()
        val counts = IntArray(AlertType.entries.size)
        for (point in points) {
            if (point in repeated) continue
            counts[point.type.ordinal]++
            twins[point]?.let(repeated::add)
        }
        return AlertType.entries.filter { counts[it.ordinal] > 0 }.associateWith { counts[it.ordinal] }
    }

    private val cells: Map<Long, List<AlertPoint>> = points.groupBy { key(cell(it.latitude), cell(it.longitude)) }

    /** Pontos examinados desde o início. Só o teste de carga lê: mede o trabalho sem depender da máquina. */
    internal var examined = 0L
        private set

    fun near(latitude: Double, longitude: Double, radius: Double): List<AlertPoint> {
        val dLat = radius / Geo.METERS_PER_DEGREE
        val dLon = dLat / cos(latitude * PI / 180).coerceAtLeast(0.01)
        var found: ArrayList<AlertPoint>? = null
        for (y in cell(latitude - dLat)..cell(latitude + dLat)) {
            for (x in cell(longitude - dLon)..cell(longitude + dLon)) {
                val points = cells[key(y, x)] ?: continue
                examined += points.size
                for (point in points) {
                    // Descarta pela diferença de graus, com folga: a distância exata custa muito mais.
                    if (abs(point.latitude - latitude) > dLat * SLACK) continue
                    if (abs(point.longitude - longitude) > dLon * SLACK) continue
                    if (Geo.distance(latitude, longitude, point.latitude, point.longitude) > radius) continue
                    found = (found ?: ArrayList()).apply { add(point) }
                }
            }
        }
        return found.orEmpty()
    }

    /** Já há um ponto igual aqui? A folga cobre o erro do GPS entre duas marcações. */
    fun hasSame(point: AlertPoint, radius: Double = 30.0) =
        near(point.latitude, point.longitude, radius).any { it.type == point.type }

    private fun cell(degrees: Double) = floor(degrees / CELL_DEGREES).toInt()
    private fun key(y: Int, x: Int) = (y.toLong() shl 32) or (x.toLong() and 0xFFFFFFFFL)

    private companion object {
        const val CELL_DEGREES = 0.01
        const val SLACK = 1.01
    }
}
