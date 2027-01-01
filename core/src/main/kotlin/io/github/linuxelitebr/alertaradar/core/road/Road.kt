package io.github.linuxelitebr.alertaradar.core.road

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt

/** Uma via em metros a partir do centro de [Roads]: [x] para o leste e [y] para o norte. */
internal class Road(val x: FloatArray, val y: FloatArray) {
    val last = x.size - 1

    /** Distância do começo da via até cada vértice. */
    val at = FloatArray(x.size).also {
        for (i in 1..last) it[i] = it[i - 1] + length(x[i] - x[i - 1].toDouble(), y[i] - y[i - 1].toDouble()).toFloat()
    }
    val length get() = at[last].toDouble()

    fun snap(px: Double, py: Double, from: Double = 0.0, to: Double = length): Snap {
        var best: Snap? = null
        for (i in segmentAt(from)..segmentAt(to)) {
            val snap = snapTo(i, px, py, from, to)
            if (best == null || snap.distance < best.distance) best = snap
        }
        return best!!
    }

    /** O lugar mais perto no trecho [i], sem sair do intervalo de [from] a [to] metros da via. */
    fun snapTo(i: Int, px: Double, py: Double, from: Double = 0.0, to: Double = length): Snap {
        val size = (at[i + 1] - at[i]).toDouble()
        if (size == 0.0) return Snap(this, i, 0.0, length(x[i] - px, y[i] - py))
        val dx = (x[i + 1] - x[i]) / size
        val dy = (y[i + 1] - y[i]) / size
        val along = ((px - x[i]) * dx + (py - y[i]) * dy)
            .coerceAtMost(minOf(size, to - at[i])).coerceAtLeast(maxOf(0.0, from - at[i]))
        return Snap(this, i, along, length(x[i] + dx * along - px, y[i] + dy * along - py))
    }

    fun segmentAt(position: Double): Int {
        val found = at.binarySearch(position.toFloat())
        return (if (found >= 0) found else -found - 2).coerceIn(0, last - 1)
    }

    fun course(segment: Int, forward: Boolean): Double {
        val angle = atan2((x[segment + 1] - x[segment]).toDouble(), (y[segment + 1] - y[segment]).toDouble()) * 180 / PI
        return (angle + if (forward) 360 else 180).mod(360.0)
    }

    private fun length(dx: Double, dy: Double) = sqrt(dx * dx + dy * dy)
}

/** O ponto de uma via mais perto de um lugar: no trecho [segment], a [along] metros do começo dele. */
internal class Snap(val road: Road, val segment: Int, val along: Double, val distance: Double) {
    val position get() = road.at[segment] + along
}

/** Passagem para outra via, a [at] metros do começo da atual, com um desvio de [turn] graus. */
internal class Exit(val at: Double, val road: Road, val position: Double, val forward: Boolean, val turn: Double)
