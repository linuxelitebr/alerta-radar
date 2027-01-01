package io.github.linuxelitebr.alertaradar.core.rain

import io.github.linuxelitebr.alertaradar.core.Geo

/**
 * Para onde o veículo vai, pelo caminho dos últimos minutos. O rumo do instante não serve: numa curva, aponta para o lado.
 * As posições ficam só na memória, uma por minuto, e as velhas saem.
 */
class Course {
    private class Sample(val place: Place, val at: Long)

    private val samples = ArrayDeque<Sample>()

    fun add(place: Place, now: Long) {
        while (samples.isNotEmpty() && now - samples.first().at > WINDOW_MS) samples.removeFirst()
        if (samples.isEmpty() || now - samples.last().at >= STEP_MS) samples.addLast(Sample(place, now))
    }

    /**
     * Onde o veículo estará daqui a cada um dos [minutes], se mantiver a direção e o ritmo.
     * null sem caminho suficiente, ou quando em meia hora ele ainda estaria na mesma região.
     */
    fun ahead(from: Place, now: Long, minutes: List<Int>): List<Place>? {
        val first = samples.firstOrNull() ?: return null
        val span = now - first.at
        if (span !in MIN_SPAN_MS..WINDOW_MS + STEP_MS) return null
        val done = Geo.distance(first.place.latitude, first.place.longitude, from.latitude, from.longitude)
        if (done / span * HALF_HOUR_MS < SAME_REGION_METERS) return null
        return minutes.map {
            val times = it * 60_000.0 / span
            Place(
                from.latitude + (from.latitude - first.place.latitude) * times,
                from.longitude + (from.longitude - first.place.longitude) * times,
            )
        }
    }

    private companion object {
        const val STEP_MS = 60_000L
        const val WINDOW_MS = 10 * 60_000L
        const val MIN_SPAN_MS = 4 * 60_000L
        const val HALF_HOUR_MS = 30 * 60_000L

        /** A previsão enxerga áreas de uns 25 km: mais perto que isto, a resposta seria a mesma. */
        const val SAME_REGION_METERS = 12_000.0
    }
}
