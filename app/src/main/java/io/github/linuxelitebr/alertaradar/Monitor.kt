package io.github.linuxelitebr.alertaradar

import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.Fix
import io.github.linuxelitebr.alertaradar.core.Upcoming
import kotlinx.coroutines.flow.MutableStateFlow

/** [IMPRECISE]: chegam posições, mas com erro grande demais para avisar. */
enum class GpsStatus { SEARCHING, IMPRECISE, OK, DISABLED }

/** Onde o veículo está parado, com precisão suficiente para marcar um ponto. */
data class Position(val latitude: Double, val longitude: Double)

data class MonitorState(
    val running: Boolean = false,
    val gps: GpsStatus = GpsStatus.SEARCHING,
    /** Ainda sem rumo: o carro não andou desde o início. */
    val waitingToMove: Boolean = false,
    val speedKmh: Int = 0,
    val ahead: List<Upcoming> = emptyList(),
    val overLimit: AlertPoint? = null,
    /** null em movimento ou sem boa precisão. */
    val stoppedAt: Position? = null,
    /** A precisão permite marcar um ponto, parado ou andando. */
    val canMark: Boolean = false,
    val volumeLow: Boolean = false,
    val startFailed: Boolean = false,
)

/** Estado publicado pelo serviço e lido pela tela, no mesmo processo. */
object Monitor {
    /** [at] é o relógio desde que o aparelho ligou. */
    class LastFix(val fix: Fix, val at: Long)

    /** Fora de [state]: mudaria a cada segundo, e só o toque no "+" precisa dela. Use na thread principal. */
    var lastFix: LastFix? = null

    val state = MutableStateFlow(MonitorState())
}
