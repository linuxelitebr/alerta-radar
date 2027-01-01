package io.github.linuxelitebr.alertaradar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.PendingPoint

data class ScreenState(
    val monitor: MonitorState = MonitorState(),
    val settings: UserSettings = UserSettings(),
    val loading: Boolean = false,
    val countByType: Map<AlertType, Int> = emptyMap(),
    val importedAt: Long? = null,
    /** Só os pontos da base do MapaRadar, ou de outro arquivo importado. */
    val baseCount: Int = 0,
    /** Só os do OpenStreetMap. */
    val openCount: Int = 0,
    val personal: List<AlertPoint> = emptyList(),
    /** Marcados em movimento, à espera do tipo. */
    val pending: List<PendingPoint> = emptyList(),
    /** A base tem mais de um mês, contado da importação ou da instalação do app. */
    val dataOld: Boolean = false,
    /** Faz tempo que esta versão foi instalada, ou que o usuário conferiu se há outra. */
    val updateDue: Boolean = false,
    val version: String = "",
    val locationDenied: Boolean = false,
    val batteryRestricted: Boolean = false,
    val voiceMissing: Boolean = false,
    val voices: List<String> = emptyList(),
    val bluetoothAllowed: Boolean = false,
    val notificationsOff: Boolean = false,
    val pairedDevices: List<PairedDevice> = emptyList(),
    val volumeLow: Boolean = false,
)

class ScreenActions(
    val start: () -> Unit = {},
    val stop: () -> Unit = {},
    val update: ((UserSettings) -> UserSettings) -> Unit = {},
    val importFile: () -> Unit = {},
    val test: () -> Unit = {},
    val previewVoice: () -> Unit = {},
    val raiseVolume: () -> Unit = {},
    val openAppSettings: () -> Unit = {},
    val openBatterySettings: () -> Unit = {},
    val openLocationSettings: () -> Unit = {},
    val installVoice: () -> Unit = {},
    val openUrl: (Int) -> Unit = {},
    val openReleases: () -> Unit = {},
    val dismissUpdate: () -> Unit = {},
    val openWeather: () -> Unit = {},
    val markMoving: () -> Unit = {},
    /** Parado, antes de o usuário escolher o tipo. */
    val hold: (PendingPoint) -> Unit = {},
    /** O carro andou com a escolha do tipo aberta. */
    val keepForLater: (PendingPoint) -> Unit = {},
    /** O número é o ajuste em metros, negativo para antes do toque. */
    val classify: (PendingPoint, Int, AlertType, Int?) -> Unit = { _, _, _, _ -> },
    val discard: (PendingPoint) -> Unit = {},
    val removePoint: (AlertPoint) -> Unit = {},
    val openMap: (Position) -> Unit = {},
    val exportPersonal: () -> Unit = {},
    val importPersonal: () -> Unit = {},
    val addTile: () -> Unit = {},
    val allowBluetooth: () -> Unit = {},
    val openBluetoothSettings: () -> Unit = {},
)

enum class Page { HOME, TYPES, HOW, ABOUT, DATA, MINE, PENDING, QUICK }

@Composable
fun AppScreen(state: ScreenState, actions: ScreenActions) {
    Surface(Modifier.fillMaxSize(), color = Palette.Black, contentColor = Palette.Ink) {
        if (state.monitor.running) {
            Driving(state, actions)
            return@Surface
        }
        var page by rememberSaveable { mutableStateOf(Page.HOME) }
        val back = { page = Page.HOME }
        BackHandler(page != Page.HOME, back)
        when (page) {
            Page.HOME -> Home(state, actions) { page = it }
            Page.TYPES -> Types(state, actions, back)
            Page.HOW -> How(state, actions, back)
            Page.ABOUT -> About(state, actions, back) { page = Page.DATA }
            Page.DATA -> DataPage(state, actions, back)
            Page.MINE -> MyPoints(state, actions, back)
            Page.PENDING -> PendingPage(state, actions, back)
            Page.QUICK -> QuickStart(state, actions, back)
        }
    }
}
