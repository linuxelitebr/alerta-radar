package io.github.linuxelitebr.alertaradar.core.map

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Uma via com o comprimento medido, para escolher onde escrever o nome. */
class LinePath(val line: MapLine) {
    private val points = line.points
    private val distances = FloatArray(points.size / 2)
    val west: Float
    val east: Float
    val north: Float
    val south: Float

    init {
        for (i in 1 until distances.size) {
            distances[i] = distances[i - 1] +
                hypot(points[2 * i] - points[2 * i - 2], points[2 * i + 1] - points[2 * i - 1])
        }
        west = (points.indices step 2).minOf { points[it] }
        east = (points.indices step 2).maxOf { points[it] }
        north = (1 until points.size step 2).minOf { points[it] }
        south = (1 until points.size step 2).maxOf { points[it] }
    }

    val length get() = distances.last()

    /** Lugares fixos ao longo da via, a cada [spacing] ou pouco mais: o nome não escorrega quando o mapa é arrastado. */
    fun anchors(spacing: Float): List<Float> {
        val count = (length / spacing).toInt().coerceIn(1, MAX_ANCHORS)
        return List(count) { (it + 0.5f) * length / count }
    }

    /** O ponto a [distance] do começo, como x e y. */
    fun pointAt(distance: Float): Pair<Float, Float> {
        val next = distances.binarySearch(distance).let { if (it < 0) -it - 1 else it }.coerceIn(1, distances.size - 1)
        val before = distances[next - 1]
        val step = distances[next] - before
        val part = if (step > 0) ((distance - before) / step).coerceIn(0f, 1f) else 0f
        val i = 2 * next
        return points[i - 2] + (points[i] - points[i - 2]) * part to points[i - 1] + (points[i + 1] - points[i - 1]) * part
    }

    /**
     * O trecho de [size] centrado em [center], da esquerda para a direita, para o texto não sair de cabeça para baixo.
     * null se a via é curta demais ou faz uma curva em que as letras se amontoariam.
     */
    fun window(center: Float, size: Float): FloatArray? {
        val from = center - size / 2
        val to = center + size / 2
        if (from < 0 || to > length) return null
        val result = ArrayList<Float>()
        fun add(point: Pair<Float, Float>) {
            result += point.first
            result += point.second
        }
        add(pointAt(from))
        for (i in distances.indices) if (distances[i] > from && distances[i] < to) add(points[2 * i] to points[2 * i + 1])
        add(pointAt(to))
        if (bend(result) > MAX_BEND) return null
        if (result[0] <= result[result.size - 2]) return result.toFloatArray()
        return FloatArray(result.size) { i -> result[result.size - 2 - i + 2 * (i % 2)] }
    }

    private fun bend(points: List<Float>): Double {
        var total = 0.0
        var last: Double? = null
        for (i in 2 until points.size step 2) {
            val dx = points[i] - points[i - 2]
            val dy = points[i + 1] - points[i - 1]
            if (dx == 0f && dy == 0f) continue
            val angle = atan2(dy, dx).toDouble()
            last?.let { total += abs((angle - it + 3 * PI).mod(2 * PI) - PI) }
            last = angle
        }
        return total
    }

    private companion object {
        const val MAX_ANCHORS = 64
        const val MAX_BEND = PI / 3
    }
}
