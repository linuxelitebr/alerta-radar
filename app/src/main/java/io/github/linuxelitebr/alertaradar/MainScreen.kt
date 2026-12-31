package io.github.linuxelitebr.alertaradar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType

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
    val addPoint: (Position, AlertType, Int?) -> Unit = { _, _, _ -> },
    /** Por que não dá para marcar agora: em movimento ou com GPS impreciso. */
    val explainAdd: (Boolean) -> Unit = {},
    val removePoint: (AlertPoint) -> Unit = {},
    val openMap: (AlertPoint) -> Unit = {},
    val exportPersonal: () -> Unit = {},
    val importPersonal: () -> Unit = {},
    val addTile: () -> Unit = {},
    val allowBluetooth: () -> Unit = {},
    val openBluetoothSettings: () -> Unit = {},
)

enum class Page { HOME, TYPES, HOW, ABOUT, DATA, MINE, QUICK }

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
            Page.QUICK -> QuickStart(state, actions, back)
        }
    }
}

@Composable
private fun Driving(state: ScreenState, actions: ScreenActions) {
    // A posição é a do toque no "+": escolher o tipo com o veículo já saindo não desloca o ponto.
    var adding by remember { mutableStateOf<Position?>(null) }
    val moving = state.monitor.speedKmh > MOVING_KMH
    LaunchedEffect(moving) { if (moving) adding = null }
    val position = adding
    if (position == null) {
        DrivingPanel(state, actions) {
            val here = state.monitor.stoppedAt
            if (here == null) actions.explainAdd(state.monitor.speedKmh > MonitorService.STOPPED_KMH) else adding = here
        }
    } else {
        AddPoint(
            onSave = { type, limit ->
                actions.addPoint(position, type, limit)
                adding = null
            },
            onCancel = { adding = null },
        )
    }
}

/** Em movimento, o painel volta a ocupar a tela. */
private const val MOVING_KMH = 10
