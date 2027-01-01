package io.github.linuxelitebr.alertaradar.core.rain

data class Place(val latitude: Double, val longitude: Double)

/** Chance de chuva na hora que começa em [start], em milissegundos desde 1970. */
data class RainHour(val start: Long, val percent: Int)

/** A previsão de um lugar, hora a hora. */
class RainSeries(private val hours: List<RainHour>) {
    fun at(time: Long): Int? = hours.firstOrNull { time >= it.start && time - it.start < HOUR_MS }?.percent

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
    fun chances(now: Long): List<Int?> = RainTracker.MINUTES.mapIndexed { index, minutes ->
        (series.getOrNull(index) ?: series.first()).at(now + minutes * 60_000L)
    }
}

/** O que mostrar. Sem [here], ainda não há previsão que sirva, e o app continua tentando. */
data class RainView(val here: Int?, val later: Int? = null, val moving: Boolean = false, val askedAt: Long = 0)

/** Chuva provável em [minutes] minutos; 0 é agora. */
data class RainWarning(val minutes: Int, val moving: Boolean)
