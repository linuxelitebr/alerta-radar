package io.github.linuxelitebr.alertaradar

import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.Upcoming
import kotlinx.coroutines.flow.MutableStateFlow

enum class GpsStatus { SEARCHING, OK, DISABLED }

/** Onde o veículo está parado, com precisão suficiente para marcar um ponto. */
data class Position(val latitude: Double, val longitude: Double)

data class MonitorState(
    val running: Boolean = false,
    val gps: GpsStatus = GpsStatus.SEARCHING,
    val speedKmh: Int = 0,
    val ahead: List<Upcoming> = emptyList(),
    val overLimit: AlertPoint? = null,
    /** null em movimento ou sem boa precisão. */
    val stoppedAt: Position? = null,
    val volumeLow: Boolean = false,
    val startFailed: Boolean = false,
)

/** Estado publicado pelo serviço e lido pela tela, no mesmo processo. */
object Monitor {
    val state = MutableStateFlow(MonitorState())
}
