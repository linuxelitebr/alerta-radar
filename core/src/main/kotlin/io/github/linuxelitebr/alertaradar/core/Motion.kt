package io.github.linuxelitebr.alertaradar.core

/**
 * Completa a posição quando o GPS não informa velocidade ou rumo, a partir do caminho recente.
 * Sem isso, o carro em movimento pareceria parado e nenhum aviso sairia. O que o GPS informa não é alterado.
 */
class Motion {
    private class Sample(val latitude: Double, val longitude: Double, val accuracy: Double, val at: Long)

    private class Course(val speedMps: Double, val bearing: Double)

    private val recent = ArrayDeque<Sample>()

    /** [at] é a hora da posição em milissegundos, num relógio que não volta. */
    fun fix(
        latitude: Double,
        longitude: Double,
        speedMps: Double?,
        bearing: Double?,
        accuracyMeters: Double,
        at: Long,
    ): Fix {
        val now = Sample(latitude, longitude, accuracyMeters, at)
        // Hora repetida ou que voltou: o caminho guardado não serve mais.
        if (recent.isNotEmpty() && at <= recent.last().at) recent.clear()
        while (recent.isNotEmpty() && at - recent.first().at > LONGEST_MS) recent.removeFirst()
        val course = if (speedMps == null || bearing == null) course(now) else null
        recent.addLast(now)
        val speed = speedMps ?: course?.speedMps ?: 0.0
        return Fix(latitude, longitude, speed, bearing ?: course?.bearing.takeIf { speed > 0 }, accuracyMeters)
    }

    /** Usa o trecho mais curto em que o deslocamento supera o erro do GPS. Parado, nenhum supera. */
    private fun course(now: Sample): Course? {
        for (from in recent.asReversed()) {
            val elapsed = now.at - from.at
            if (elapsed < SHORTEST_MS) continue
            val meters = Geo.distance(from.latitude, from.longitude, now.latitude, now.longitude)
            if (meters < maxOf(MIN_METERS, from.accuracy, now.accuracy)) continue
            val speed = meters * 1_000 / elapsed
            if (speed > MAX_MPS) {
                // A posição saltou, como na saída de um túnel.
                recent.clear()
                return null
            }
            return Course(speed, Geo.bearing(from.latitude, from.longitude, now.latitude, now.longitude))
        }
        return null
    }

    private companion object {
        /** Menos que isto, o erro de cada posição pesaria demais na velocidade. */
        const val SHORTEST_MS = 2_900L
        const val LONGEST_MS = 10_000L
        const val MIN_METERS = 8.0

        /** 250 km/h. */
        const val MAX_MPS = 70.0
    }
}
