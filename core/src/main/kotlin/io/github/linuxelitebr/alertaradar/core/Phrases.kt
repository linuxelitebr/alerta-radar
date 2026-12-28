package io.github.linuxelitebr.alertaradar.core

import kotlin.math.roundToInt

object Phrases {
    fun of(event: AlertEvent): String = when (event) {
        is AlertEvent.SlowDown -> "Reduza! Limite ${event.point.speedLimit}."
        is AlertEvent.Approaching -> buildString {
            append(event.point.type.spoken).append(' ').append(distance(event.distance)).append('.')
            event.point.speedLimit?.let { append(" Limite ").append(it).append('.') }
            if (event.overLimit) append(" Reduza.")
        }
    }

    fun distance(meters: Double): String = when {
        meters < 40 -> "logo à frente"
        meters < 100 -> "a ${roundTo(meters, 10)} metros"
        else -> "a ${roundTo(meters, 50)} metros"
    }

    private fun roundTo(value: Double, step: Int) = (value / step).roundToInt() * step
}
