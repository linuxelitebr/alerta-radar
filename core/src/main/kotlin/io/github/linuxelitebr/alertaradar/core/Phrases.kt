package io.github.linuxelitebr.alertaradar.core

import kotlin.math.roundToInt

object Phrases {
    private const val CHECK_LIMIT = " Confira o limite na placa."

    /** Texto falado, ou null quando o aviso é só o bipe. */
    fun of(event: AlertEvent): String? = when (event) {
        is AlertEvent.Arriving -> null
        is AlertEvent.SlowDown -> "Reduza! Limite ${event.point.speedLimit}."
        is AlertEvent.Another -> buildString {
            append(event.point.type.spokenAnother ?: event.point.type.spoken).append(" à frente.")
            // Sem isto, pareceria valer o limite do radar anterior.
            if (event.point.hasUnknownLimit) append(CHECK_LIMIT)
            if (event.overLimit) append(" Reduza.")
        }
        is AlertEvent.Approaching -> buildString {
            append(event.point.type.spoken).append(' ').append(distance(event.distance)).append('.')
            append(limit(event))
            if (event.overLimit) append(" Reduza.")
        }
    }

    /** O mesmo aviso sem a distância, para quando ele demora a sair. Null quando não vale a pena dizer depois. */
    fun late(event: AlertEvent): String? = when (event) {
        is AlertEvent.Arriving, is AlertEvent.SlowDown -> null
        is AlertEvent.Another -> of(event)
        is AlertEvent.Approaching -> "${event.point.type.spoken} à frente.${limit(event)}"
    }

    private fun limit(event: AlertEvent.Approaching) = when {
        event.lanes.isNotEmpty() -> " Limite ${limits(event.lanes)}, conforme a pista."
        event.point.speedLimit != null -> " Limite ${event.point.speedLimit}."
        // Calar deixaria o motorista sem saber que falta a informação.
        event.point.hasUnknownLimit -> CHECK_LIMIT
        else -> ""
    }

    /** "90, 70 ou 60". */
    fun limits(limits: List<Int>) = limits.dropLast(1).joinToString(", ") + " ou " + limits.last()

    fun distance(meters: Double): String = when {
        meters < 40 -> "logo à frente"
        meters < 100 -> "a ${roundTo(meters, 10)} metros"
        else -> "a ${roundTo(meters, 50)} metros"
    }

    private fun roundTo(value: Double, step: Int) = (value / step).roundToInt() * step
}
