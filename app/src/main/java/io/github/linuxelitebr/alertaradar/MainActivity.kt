package io.github.linuxelitebr.alertaradar

import android.Manifest
import android.app.PictureInPictureParams
import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings.ACTION_BLUETOOTH_SETTINGS
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS
import android.speech.tts.TextToSpeech
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.linuxelitebr.alertaradar.core.AlertEngine
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.Proximity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import kotlin.math.roundToLong

class MainActivity : ComponentActivity() {
    private val settings by lazy { Settings.get(this) }
    private val repository by lazy { AlertRepository.get(this) }
    private lateinit var speaker: AlertSpeaker
    private var locationDenied by mutableStateOf(false)
    private var batteryRestricted by mutableStateOf(false)
    private var volumeLow by mutableStateOf(false)
    private var importing by mutableStateOf(false)
    private var importMessage by mutableStateOf<String?>(null)
    private var mini by mutableStateOf(false)
    private var offered by mutableStateOf<Uri?>(null)
    private var bluetoothAllowed by mutableStateOf(false)
    private var notificationsOff by mutableStateOf(false)
    private var pairedDevices by mutableStateOf(emptyList<PairedDevice>())

    /** Sair para as configurações ou para o navegador não deve abrir a janelinha. */
    private var openingOtherScreen = false

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        locationDenied = !MonitorService.hasPreciseLocation(this)
        if (!locationDenied) MonitorService.start(this)
    }

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importFile(uri)
    }

    private val personalPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) lifecycleScope.launch {
            val added = repository.importPersonal(uri)
            importMessage = if (added == null) getString(R.string.mine_import_failed)
            else resources.getQuantityString(R.plurals.mine_imported, added, added)
        }
    }

    private val exporter = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) lifecycleScope.launch {
            toast(if (repository.exportPersonal(uri)) R.string.mine_exported else R.string.mine_export_failed)
        }
    }

    private val bluetoothPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refreshBluetooth()
        if (!bluetoothAllowed) toast(R.string.need_bluetooth)
    }

    /** Vem do botão rápido, do lembrete ou de um arquivo aberto em outro app. */
    private fun handle(intent: Intent) {
        // Reaberto pela lista de recentes, o app recebe de novo o pedido antigo.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        when (intent.action) {
            ACTION_START -> lifecycleScope.launch {
                repository.load()
                val hasPoints = repository.data.value?.let { it.base.isNotEmpty() || it.personal.isNotEmpty() } == true
                if (hasPoints && !Monitor.state.value.running) start()
            }
            Intent.ACTION_VIEW -> offerImport(intent.data)
            Intent.ACTION_SEND ->
                offerImport(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        }
    }

    private fun offerImport(uri: Uri?) {
        if (uri?.scheme == ContentResolver.SCHEME_CONTENT) offered = uri
    }

    private fun fileName(uri: Uri): String = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    } catch (_: RuntimeException) {
        null // O nome é só informativo, e o outro app pode falhar de qualquer jeito.
    } ?: getString(R.string.this_file)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun refreshBluetooth() {
        bluetoothAllowed = BluetoothReminder.isAllowed(this)
        pairedDevices = BluetoothReminder.pairedDevices(this)
        notificationsOff = !NotificationManagerCompat.from(this).areNotificationsEnabled()
    }

    private fun allowBluetooth() = bluetoothPermission.launch(
        buildList {
            if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray(),
    )

    private fun addTile() {
        if (Build.VERSION.SDK_INT < 33) return
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, StartTile::class.java), getString(R.string.app_name),
            Icon.createWithResource(this, R.drawable.ic_notification), mainExecutor,
        ) { result ->
            when (result) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> toast(R.string.tile_added)
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> toast(R.string.tile_exists)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        speaker = AlertSpeaker.acquire(this)
        lifecycleScope.launch { repository.load() }
        if (savedInstanceState == null) handle(intent)
        val installed = packageManager.getPackageInfo(packageName, 0)
        val version = installed.versionName.orEmpty()

        setContent {
            val monitor by Monitor.state.collectAsStateWithLifecycle()
            val current by settings.current.collectAsStateWithLifecycle()
            val data by repository.data.collectAsStateWithLifecycle()
            val voice by speaker.voice.collectAsStateWithLifecycle()
            val voices by speaker.voices.collectAsStateWithLifecycle()

            val keepScreenOn = monitor.running && current.keepScreenOn
            LaunchedEffect(keepScreenOn) {
                if (keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }

            // Parados pelo botão rápido ou pela notificação: a janelinha não tem mais o que mostrar.
            LaunchedEffect(mini, monitor.running) { if (mini && !monitor.running) finishAndRemoveTask() }

            AlertaRadarTheme {
                BackHandler(monitor.running) { if (!enterMini()) moveTaskToBack(true) }
                if (mini) {
                    MiniPanel(monitor)
                } else {
                    AppScreen(
                        state = ScreenState(
                            monitor = monitor,
                            settings = current,
                            loading = data == null || importing,
                            countByType = data?.countByType.orEmpty(),
                            importedAt = data?.importedAt,
                            baseCount = data?.base?.size ?: 0,
                            personal = data?.personal.orEmpty(),
                            dataOld = isOld(data?.importedAt ?: installed.lastUpdateTime),
                            version = version,
                            locationDenied = locationDenied,
                            batteryRestricted = batteryRestricted,
                            voiceMissing = voice == VoiceStatus.MISSING,
                            volumeLow = volumeLow,
                            voices = voices,
                            bluetoothAllowed = bluetoothAllowed,
                            notificationsOff = notificationsOff,
                            pairedDevices = pairedDevices,
                        ),
                        actions = actions,
                    )
                    importMessage?.let { MessageDialog(it) { importMessage = null } }
                    offered?.let { uri ->
                        ConfirmImport(
                            name = remember(uri) { fileName(uri) },
                            onConfirm = { offered = null; importFile(uri) },
                            onDismiss = { offered = null },
                        )
                    }
                }
            }
        }
    }

    private val actions = ScreenActions(
        start = ::start,
        stop = { startService(MonitorService.intent(this, MonitorService.ACTION_STOP)) },
        update = { settings.update(it) },
        importFile = { open { picker.launch(arrayOf("*/*")) } },
        test = {
            volumeLow = MonitorService.isVolumeLow(this)
            demonstration?.cancel()
            speaker.preview(getString(R.string.test_phrase))
            if (settings.current.value.alerts.progressiveBeeps) demonstrateBeeps()
        },
        previewVoice = { speaker.preview(getString(R.string.test_phrase)) },
        raiseVolume = {
            MonitorService.raiseVolume(this)
            volumeLow = MonitorService.isVolumeLow(this)
        },
        openAppSettings = ::openAppSettings,
        openBatterySettings = {
            toast(R.string.battery_help)
            openAppSettings()
        },
        openLocationSettings = { open { startActivity(Intent(ACTION_LOCATION_SOURCE_SETTINGS)) } },
        installVoice = { open { startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) } },
        openUrl = { url -> open { startActivity(Intent(Intent.ACTION_VIEW, getString(url).toUri())) } },
        openWeather = ::openWeather,
        addPoint = ::addPoint,
        explainAdd = { moving -> toast(if (moving) R.string.add_moving else R.string.add_imprecise) },
        removePoint = { point -> lifecycleScope.launch { repository.removePersonal(point) } },
        openMap = ::openMap,
        exportPersonal = { open { exporter.launch("meus-pontos.csv") } },
        importPersonal = { open { personalPicker.launch(arrayOf("*/*")) } },
        addTile = ::addTile,
        allowBluetooth = ::allowBluetooth,
        openBluetoothSettings = { open { startActivity(Intent(ACTION_BLUETOOTH_SETTINGS)) } },
    )

    private fun addPoint(position: Position, type: AlertType, limit: Int?) {
        // Seis casas, como no arquivo: assim o ponto exportado e reimportado é o mesmo.
        fun rounded(degrees: Double) = (degrees * 1e6).roundToLong() / 1e6
        val point = AlertPoint(rounded(position.latitude), rounded(position.longitude), type, limit)
        lifecycleScope.launch {
            val saved = repository.addPersonal(point)
            val message = getString(if (saved) R.string.add_saved else R.string.add_exists, type.label)
            toast(message)
            // Falado também: com capacete ou celular no suporte, o aviso no rodapé passa batido.
            speaker.announce(message)
        }
    }

    /**
     * O app de clima do aparelho ou, na falta dele, uma busca na web.
     * Sem a posição no endereço: quem abrir decide se informa onde está.
     */
    private fun openWeather() {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                openingOtherScreen = true
                startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_WEATHER))
                return
            } catch (_: ActivityNotFoundException) {
                // Nem todo fabricante declara o app de clima.
            } catch (_: SecurityException) {
                // Declarado, mas fechado para outros apps.
            }
        }
        open { startActivity(Intent(Intent.ACTION_VIEW, getString(R.string.url_weather).toUri())) }
    }

    private fun openMap(point: AlertPoint) {
        val place = "${point.latitude},${point.longitude}"
        open { startActivity(Intent(Intent.ACTION_VIEW, "geo:$place?q=$place".toUri())) }
    }

    private fun toast(message: Int) = toast(getString(message))

    /** O Android enfileira os avisos; sem cancelar o anterior, toques repetidos os exibiriam um a um. */
    private fun toast(message: String) {
        lastToast?.cancel()
        lastToast = Toast.makeText(this, message, Toast.LENGTH_LONG).also { it.show() }
    }

    private var lastToast: Toast? = null

    private var demonstration: Job? = null

    /** Uma aproximação dentro do limite e outra acima dele. */
    private fun demonstrateBeeps() {
        demonstration?.cancel()
        demonstration = lifecycleScope.launch {
            delay(4_000)
            try {
                for (alarm in listOf(false, true)) {
                    if (alarm) {
                        speaker.setPulse(null)
                        speaker.announce(getString(R.string.test_reduce), urgent = true)
                        delay(3_000)
                    }
                    for (stage in 1..AlertEngine.PROXIMITY_STAGES) {
                        if (Monitor.state.value.running) return@launch
                        speaker.setPulse(Proximity(stage, alarm))
                        delay(1_800)
                    }
                }
            } finally {
                if (!Monitor.state.value.running) speaker.setPulse(null)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        openingOtherScreen = false
        // O aviso de saída da janelinha pode se perder; sem isto, ela ocuparia a tela inteira.
        mini = isInPictureInPictureMode
        if (MonitorService.hasPreciseLocation(this)) locationDenied = false
        batteryRestricted = !getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        volumeLow = MonitorService.isVolumeLow(this)
        refreshBluetooth()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Não usa setAutoEnterEnabled: com navegação por gestos, ele depende da tela inicial de cada fabricante.
        if (!openingOtherScreen) enterMini()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        mini = isInPictureInPictureMode
    }

    private fun isOld(date: Long) = System.currentTimeMillis() - date > DATA_MAX_AGE_MS

    private fun supportsMini() = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** Devolve false se a janelinha está desligada, não existe no aparelho ou foi bloqueada pelo usuário. */
    private fun enterMini(): Boolean {
        if (!Monitor.state.value.running || !settings.current.value.miniWindow || !supportsMini()) return false
        return try {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        } catch (_: IllegalStateException) {
            false
        }
    }

    override fun onDestroy() {
        speaker.release()
        super.onDestroy()
    }

    private fun start() = permissions.launch(
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray(),
    )

    private fun openAppSettings() = open {
        startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    private fun importFile(uri: Uri) {
        importing = true
        lifecycleScope.launch {
            val format = NumberFormat.getIntegerInstance()
            val message = when (val result = repository.import(uri)) {
                is ImportResult.Success -> buildString {
                    append(getString(R.string.import_ok, format.format(result.points), format.format(result.skipped)))
                    if (result.missing.isNotEmpty()) {
                        append("\n\n").append(getString(R.string.import_missing, result.missing.joinToString { it.label }))
                    }
                }
                ImportResult.NoValidPoints -> getString(R.string.import_invalid)
                ImportResult.TooLarge -> getString(R.string.import_too_large)
                ImportResult.Unreadable -> getString(R.string.import_error)
            }
            importing = false
            importMessage = message
        }
    }

    private fun open(action: () -> Unit) = try {
        openingOtherScreen = true
        action()
    } catch (_: ActivityNotFoundException) {
        failedToOpen()
    } catch (_: SecurityException) {
        failedToOpen()
    }

    private fun failedToOpen() {
        openingOtherScreen = false
        toast(R.string.no_app)
    }

    companion object {
        private const val ACTION_START = "io.github.linuxelitebr.alertaradar.START"

        /** Abre o app e inicia os alertas. */
        fun startIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
            .setAction(ACTION_START).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** A base gratuita do MapaRadar sai uma vez por mês; a folga evita avisar antes da nova. */
        private const val DATA_MAX_AGE_MS = 35L * 24 * 60 * 60 * 1000
    }
}
