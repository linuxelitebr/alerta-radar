package io.github.linuxelitebr.alertaradar.core

import kotlin.math.roundToInt

object Phrases {
    /** Texto falado, ou null quando o aviso é só o bipe. */
    fun of(event: AlertEvent): String? = when (event) {
        is AlertEvent.Arriving -> null
        is AlertEvent.SlowDown -> "Reduza! Limite ${event.point.speedLimit}."
        is AlertEvent.Another -> buildString {
            append(event.point.type.spokenAnother ?: event.point.type.spoken).append(" à frente.")
            if (event.overLimit) append(" Reduza.")
        }
        is AlertEvent.Approaching -> buildString {
            append(event.point.type.spoken).append(' ').append(distance(event.distance)).append('.')
            if (event.lanes.isNotEmpty()) append(" Limite ").append(options(event.lanes)).append(", conforme a pista.")
            else event.point.speedLimit?.let { append(" Limite ").append(it).append('.') }
            if (event.overLimit) append(" Reduza.")
        }
    }

    private fun options(limits: List<Int>) = limits.dropLast(1).joinToString(", ") + " ou " + limits.last()

    fun distance(meters: Double): String = when {
        meters < 40 -> "logo à frente"
        meters < 100 -> "a ${roundTo(meters, 10)} metros"
        else -> "a ${roundTo(meters, 50)} metros"
    }

    private fun roundTo(value: Double, step: Int) = (value / step).roundToInt() * step
}
