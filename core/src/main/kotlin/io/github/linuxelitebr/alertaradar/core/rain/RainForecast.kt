package io.github.linuxelitebr.alertaradar.core.rain

data class Place(val latitude: Double, val longitude: Double)

/** As chances de chuva, uma por centro de previsão que respondeu, na hora que começa em [start] (milissegundos desde 1970). */
data class RainHour(val start: Long, val percents: List<Int>)

/**
 * O que os centros dizem juntos. [percent] é a chance que a maioria deles alcança: a do meio entre três e a menor entre duas.
 * Assim, ela só chega a [LIKELY] quando a maioria prevê chuva, e um centro sozinho não decide.
 */
data class RainChance(val percent: Int, val votes: Int, val of: Int) {
    companion object {
        /** Chance com que se diz que um centro prevê chuva. */
        const val LIKELY = 60

        fun of(percents: List<Int>): RainChance? {
            if (percents.isEmpty()) return null
            return RainChance(percents.sorted()[(percents.size - 1) / 2], percents.count { it >= LIKELY }, percents.size)
        }
    }
}

/** A previsão de um lugar, hora a hora. */
class RainSeries(private val hours: List<RainHour>) {
    fun at(time: Long): RainChance? =
        hours.firstOrNull { time >= it.start && time - it.start < HOUR_MS }?.let { RainChance.of(it.percents) }

    private companion object {
        const val HOUR_MS = 3_600_000L
    }
}

/** O que a fonte respondeu. */
sealed interface RainAnswer {
    /** Uma série para cada lugar pedido, na mesma ordem. */
    class Forecast(val series: List<RainSeries>) : RainAnswer

    /** Sem rede, lenta demais ou fora do ar: vale tentar logo. */
    data object NoAnswer : RainAnswer

    /** Recusou o pedido. Insistir pioraria. */
    data object Refused : RainAnswer
}

/** De onde vem a previsão. Não pode lançar exceção: uma falha é uma resposta. */
fun interface RainSource {
    suspend fun ask(places: List<Place>): RainAnswer
}

/**
 * A última previsão, sem nenhuma posição: só as chances e a hora da consulta.
 * [series] tem uma série só, a daqui, ou uma para cada item de [RainTracker.MINUTES].
 */
class RainForecast(private val series: List<RainSeries>, val askedAt: Long) {
    /** O veículo estava em viagem: as séries seguintes são de lugares mais adiante. */
    val moving = series.size > 1

    /** A chance onde o veículo deve estar daqui a [RainTracker.MINUTES] minutos, na mesma ordem. */
    fun chances(now: Long): List<RainChance?> = RainTracker.MINUTES.mapIndexed { index, minutes ->
        (series.getOrNull(index) ?: series.first()).at(now + minutes * 60_000L)
    }
}

/**
 * O que mostrar. Sem [here], ainda não há previsão que sirva, e o app continua tentando.
 * [votes] de [of] centros preveem chuva, no momento em que mais deles preveem.
 */
data class RainView(
    val here: Int?,
    val later: Int? = null,
    val moving: Boolean = false,
    val askedAt: Long = 0,
    val votes: Int = 0,
    val of: Int = 0,
) {
    val likely get() = maxOf(here ?: 0, later ?: 0) >= RainChance.LIKELY
}

/** Chuva provável em [minutes] minutos; 0 é agora. */
data class RainWarning(val minutes: Int, val moving: Boolean)
