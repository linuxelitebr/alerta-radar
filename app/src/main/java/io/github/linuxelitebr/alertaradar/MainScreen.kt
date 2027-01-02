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
import io.github.linuxelitebr.alertaradar.core.map.MapOffer
import io.github.linuxelitebr.alertaradar.core.map.MapSet
import io.github.linuxelitebr.alertaradar.core.rain.RainView
import io.github.linuxelitebr.alertaradar.map.MapFilesPage
import io.github.linuxelitebr.alertaradar.map.MapPage
import io.github.linuxelitebr.alertaradar.map.MapsState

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
    /** O último ponto salvo com o veículo parado, enquanto dá para desfazer. */
    val saved: SavedPoint? = null,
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
    /** Os pontos, para a página do mapa. */
    val data: AlertData? = null,
    val maps: MapsState = MapsState(),
    /** Onde a pessoa está, se o mapa já procurou. */
    val me: Position? = null,
    /** Já liberou a localização: o mapa pode abrir nela sem perguntar nada. */
    val canLocate: Boolean = false,
    val locating: Boolean = false,
    /** null com a previsão desligada ou antes da primeira resposta. */
    val rain: RainView? = null,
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
    val checkUpdate: () -> Unit = {},
    val dismissUpdate: () -> Unit = {},
    val openWeather: () -> Unit = {},
    val markMoving: () -> Unit = {},
    /** Parado, antes de o usuário escolher o tipo. */
    val hold: (PendingPoint) -> Unit = {},
    /** O carro andou com a escolha do tipo aberta. */
    val keepForLater: (PendingPoint) -> Unit = {},
    /** Parado, com o tipo escolhido. */
    val saveHere: (PendingPoint, AlertType, Int?) -> Unit = { _, _, _ -> },
    val undo: (SavedPoint) -> Unit = {},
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
    /** true se a pessoa tocou no botão; false ao abrir o mapa, quando uma falha não merece aviso. */
    val locate: (Boolean) -> Unit = {},
    val stopLocating: () -> Unit = {},
    /** Lê arquivos. Quem chama fecha. */
    val openMaps: () -> MapSet? = { null },
    val listMaps: () -> Unit = {},
    val downloadMap: (MapOffer) -> Unit = {},
    val cancelMap: (String) -> Unit = {},
    val removeMap: (String) -> Unit = {},
    val dismissMapError: () -> Unit = {},
)

enum class Page { HOME, TYPES, HOW, ABOUT, DATA, MINE, PENDING, QUICK, MAP, MAP_FILES }

@Composable
fun AppScreen(state: ScreenState, actions: ScreenActions) {
    Surface(Modifier.fillMaxSize(), color = Palette.Black, contentColor = Palette.Ink) {
        if (state.monitor.running) {
            Driving(state, actions)
            return@Surface
        }
        var page by rememberSaveable { mutableStateOf(Page.HOME) }
        val back = { page = Page.HOME }
        val backToMap = { page = Page.MAP }
        BackHandler(page != Page.HOME) { if (page == Page.MAP_FILES) backToMap() else back() }
        when (page) {
            Page.HOME -> Home(state, actions) { page = it }
            Page.TYPES -> Types(state, actions, back)
            Page.HOW -> How(state, actions, back)
            Page.ABOUT -> About(state, actions, back) { page = Page.DATA }
            Page.DATA -> DataPage(state, actions, back)
            Page.MINE -> MyPoints(state, actions, back)
            Page.PENDING -> PendingPage(state, actions, back)
            Page.QUICK -> QuickStart(state, actions, back)
            Page.MAP -> MapPage(state, actions, back) { page = Page.MAP_FILES }
            Page.MAP_FILES -> MapFilesPage(state, actions, backToMap)
        }
    }
}
