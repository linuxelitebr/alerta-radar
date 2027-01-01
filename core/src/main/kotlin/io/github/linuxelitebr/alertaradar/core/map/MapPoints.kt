package io.github.linuxelitebr.alertaradar.core.map

import io.github.linuxelitebr.alertaradar.core.AlertGroup
import io.github.linuxelitebr.alertaradar.core.AlertIndex
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Os pontos de alerta prontos para o mapa, em ordem de célula de 0,5°. O mesmo radar nas duas bases
 * aparece uma vez. Posições em inteiros: um Float erraria alguns metros.
 */
class MapPoints(index: AlertIndex) {
    private val points: List<AlertPoint>
    private val xs: IntArray
    private val ys: IntArray
    private val starts: Map<Int, IntRange>

    init {
        val repeated = HashSet<AlertPoint>()
        val single = index.points.filter { point ->
            (repeated.isEmpty() || point !in repeated).also { if (it) index.twinOf(point)?.let(repeated::add) }
        }
        // Célula e posição na lista num número só: ordenar objetos demoraria segundos num aparelho lento.
        val order = LongArray(single.size) {
            (cell(column(single[it].longitude), row(single[it].latitude)).toLong() shl 32) or it.toLong()
        }
        order.sort()
        points = order.map { single[it.toInt()] }
        xs = IntArray(points.size) { fixed(Mercator.x(points[it].longitude)) }
        ys = IntArray(points.size) { fixed(Mercator.y(points[it].latitude)) }
        val ranges = HashMap<Int, IntRange>()
        var start = 0
        for (i in 1..order.size) {
            val cell = (order[i - 1] shr 32).toInt()
            if (i < order.size && (order[i] shr 32).toInt() == cell) continue
            ranges[cell] = start until i
            start = i
        }
        starts = ranges
    }

    val size get() = points.size

    /** Chama [use] com a posição na tela de cada ponto dos [groups] que aparece nela. */
    fun forEachVisible(frame: MapFrame, groups: Set<AlertGroup>, margin: Float, use: (AlertPoint, Float, Float) -> Unit) {
        val extra = margin / frame.scale
        val west = fixed(frame.west - extra)
        val east = fixed(frame.east + extra)
        val north = fixed(frame.north - extra)
        val south = fixed(frame.south + extra)
        val columns = column(Mercator.longitude(frame.west - extra))..column(Mercator.longitude(frame.east + extra))
        val rows = row(Mercator.latitude(frame.south + extra))..row(Mercator.latitude(frame.north - extra))
        for (column in columns) {
            for (row in rows) {
                for (i in starts[cell(column, row)] ?: continue) {
                    if (xs[i] !in west..east || ys[i] !in north..south) continue
                    val point = points[i]
                    if (point.type.group in groups) use(point, frame.screenX(xs[i] / FIXED), frame.screenY(ys[i] / FIXED))
                }
            }
        }
    }

    /** O ponto mais perto do toque, a até [reach] pixels. */
    fun nearest(frame: MapFrame, groups: Set<AlertGroup>, x: Float, y: Float, reach: Float): AlertPoint? {
        var best: AlertPoint? = null
        var distance = reach
        forEachVisible(frame, groups, reach) { point, px, py ->
            val away = hypot(px - x, py - y)
            if (away <= distance) {
                best = point
                distance = away
            }
        }
        return best
    }

    private companion object {
        const val CELL_DEGREES = 0.5
        const val FIXED = 2_147_483_647.0

        fun fixed(value: Double) = (value * FIXED).toInt()
        fun column(longitude: Double) = floor(longitude / CELL_DEGREES).toInt()
        fun row(latitude: Double) = floor(latitude / CELL_DEGREES).toInt()
        fun cell(column: Int, row: Int) = (column + 1_000) * 10_000 + row + 1_000
    }
}
