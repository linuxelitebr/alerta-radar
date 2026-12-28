package io.github.linuxelitebr.alertaradar

import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.Upcoming
import kotlinx.coroutines.flow.MutableStateFlow

enum class GpsStatus { SEARCHING, OK, DISABLED }

data class MonitorState(
    val running: Boolean = false,
    val gps: GpsStatus = GpsStatus.SEARCHING,
    val speedKmh: Int = 0,
    val ahead: List<Upcoming> = emptyList(),
    val overLimit: AlertPoint? = null,
    val volumeLow: Boolean = false,
    val startFailed: Boolean = false,
)

/** Estado publicado pelo serviço e lido pela tela, no mesmo processo. */
object Monitor {
    val state = MutableStateFlow(MonitorState())
}
