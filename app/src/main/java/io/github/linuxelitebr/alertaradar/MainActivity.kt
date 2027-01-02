package io.github.linuxelitebr.alertaradar

import android.Manifest
import android.app.PictureInPictureParams
import android.app.StatusBarManager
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
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.linuxelitebr.alertaradar.core.UpdateReminder
import io.github.linuxelitebr.alertaradar.map.Locator
import io.github.linuxelitebr.alertaradar.map.MapDownloads
import io.github.linuxelitebr.alertaradar.rain.RainWatch
import kotlinx.coroutines.launch
import java.text.NumberFormat

class MainActivity : ComponentActivity() {
    private val settings by lazy { Settings.get(this) }
    private val repository by lazy { AlertRepository.get(this) }
    private val pendingPoints by lazy { PendingPoints.get(this) }
    private lateinit var speaker: AlertSpeaker
    private var locationDenied by mutableStateOf(false)
    private var batteryRestricted by mutableStateOf(false)
    private var volumeLow by mutableStateOf(false)
    private var importing by mutableStateOf(false)
    private var importMessage by mutableStateOf<String?>(null)

    /** Arquivo que espera a pessoa aceitar uma base bem menor, com o texto da pergunta. */
    private var smaller by mutableStateOf<Pair<Uri, String>?>(null)
    private var mini by mutableStateOf(false)
    private var offered by mutableStateOf<Uri?>(null)
    private var bluetoothAllowed by mutableStateOf(false)
    private var notificationsOff by mutableStateOf(false)
    private var pairedDevices by mutableStateOf(emptyList<PairedDevice>())

    private val screens = OtherScreens(this) { toast(R.string.no_app) }
    private val marker by lazy { PointMarker(this, speaker, lifecycleScope, ::toast) }
    private val version by lazy { packageManager.getPackageInfo(packageName, 0).versionName.orEmpty() }
    private val updateCheck by lazy {
        UpdateCheck(lifecycleScope, version, { latestRelease(getString(R.string.url_latest)) }, ::updateSeen)
    }
    private val maps by lazy { MapDownloads.get(this) }
    private var me by mutableStateOf<Position?>(null)
    private var locating by mutableStateOf(false)
    private var canLocate by mutableStateOf(false)
    private val locator by lazy { Locator(this, { me = it }, { toast(R.string.map_no_position) }, { locating = it }) }
    private val demo by lazy { BeepDemo(this, speaker, lifecycleScope) }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        locationDenied = !MonitorService.hasPreciseLocation(this)
        if (!locationDenied) MonitorService.start(this)
    }

    /** Separada da que inicia os alertas: aqui a pessoa só quer se ver no mapa. */
    private val mapPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        canLocate = Locator.isAllowed(this)
        if (canLocate) locator.find(asked = true) else toast(R.string.map_need_location)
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
                if (repository.data.value?.index?.points?.isNotEmpty() == true && !Monitor.state.value.running) start()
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
        lifecycleScope.launch { pendingPoints.load() }
        if (savedInstanceState == null) handle(intent)
        val installed = packageManager.getPackageInfo(packageName, 0)

        setContent {
            val monitor by Monitor.state.collectAsStateWithLifecycle()
            val current by settings.current.collectAsStateWithLifecycle()
            val data by repository.data.collectAsStateWithLifecycle()
            val pending by pendingPoints.points.collectAsStateWithLifecycle()
            val saved by marker.saved.collectAsStateWithLifecycle()
            val update by updateCheck.status.collectAsStateWithLifecycle()
            val mapFiles by maps.state.collectAsStateWithLifecycle()
            val bundledBase = data?.let { it.base.isNotEmpty() && it.importedAt == null } ?: false
            val rain by RainWatch.view.collectAsStateWithLifecycle()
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
                            openCount = data?.open?.size ?: 0,
                            personal = data?.personal.orEmpty(),
                            pending = pending,
                            saved = saved,
                            dataOld = isOld(data?.importedAt ?: installed.lastUpdateTime),
                            updateDue = UpdateReminder.isDue(
                                now = System.currentTimeMillis(),
                                installedAt = installed.lastUpdateTime,
                                seenAt = current.updateSeenAt,
                                bundledBase = bundledBase,
                            ),
                            version = version,
                            locationDenied = locationDenied,
                            batteryRestricted = batteryRestricted,
                            voiceMissing = voice == VoiceStatus.MISSING,
                            volumeLow = volumeLow,
                            voices = voices,
                            bluetoothAllowed = bluetoothAllowed,
                            notificationsOff = notificationsOff,
                            pairedDevices = pairedDevices,
                            data = data,
                            maps = mapFiles,
                            me = me,
                            canLocate = canLocate,
                            locating = locating,
                            rain = rain,
                        ),
                        actions = actions,
                    )
                    update?.takeIf { !monitor.running }?.let {
                        UpdateDialog(it, version, bundledBase, { screens.url(R.string.url_latest) }, updateCheck::close)
                    }
                    importMessage?.let { MessageDialog(it) { importMessage = null } }
                    smaller?.let { (uri, question) ->
                        ConfirmImport(
                            question, R.string.import_smaller_yes,
                            onConfirm = {
                                smaller = null
                                importFile(uri, allowSmaller = true)
                            },
                            onDismiss = { smaller = null },
                        )
                    }
                    offered?.let { uri ->
                        ConfirmImport(
                            stringResource(R.string.confirm_import, remember(uri) { fileName(uri) }), R.string.confirm_import_yes,
                            onConfirm = {
                                offered = null
                                importFile(uri)
                            },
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
        importFile = { screens.open { picker.launch(arrayOf("*/*")) } },
        test = {
            volumeLow = MonitorService.isVolumeLow(this)
            demo.play(progressive = settings.current.value.alerts.progressiveBeeps)
        },
        previewVoice = { speaker.preview(getString(R.string.test_phrase)) },
        raiseVolume = {
            MonitorService.raiseVolume(this)
            volumeLow = MonitorService.isVolumeLow(this)
        },
        openAppSettings = screens::appSettings,
        openBatterySettings = {
            toast(R.string.battery_help)
            screens.appSettings()
        },
        openLocationSettings = screens::locationSettings,
        installVoice = screens::installVoice,
        openUrl = screens::url,
        checkUpdate = { updateCheck.start() },
        dismissUpdate = ::updateSeen,
        openWeather = screens::weather,
        markMoving = { marker.markMoving() },
        hold = { marker.hold(it) },
        keepForLater = { marker.keep(it) },
        saveHere = { point, type, limit -> marker.saveHere(point, type, limit) },
        undo = { marker.undo(it) },
        classify = { point, meters, type, limit -> marker.classify(point, meters, type, limit) },
        discard = { marker.discard(it) },
        removePoint = { point -> lifecycleScope.launch { repository.removePersonal(point) } },
        openMap = screens::map,
        exportPersonal = { screens.open { exporter.launch("meus-pontos.csv") } },
        importPersonal = { screens.open { personalPicker.launch(arrayOf("*/*")) } },
        addTile = ::addTile,
        allowBluetooth = ::allowBluetooth,
        openBluetoothSettings = screens::bluetoothSettings,
        locate = { asked ->
            if (Locator.isAllowed(this)) locator.find(asked) else mapPermission.launch(Locator.PERMISSIONS)
        },
        stopLocating = { locator.stop() },
        openMaps = { maps.store.open() },
        listMaps = { maps.list() },
        downloadMap = { maps.download(it) },
        cancelMap = { maps.cancel(it) },
        removeMap = { maps.remove(it) },
        dismissMapError = { maps.dismissError() },
    )

    private fun updateSeen() = settings.update { it.copy(updateSeenAt = System.currentTimeMillis()) }

    private fun toast(message: Int) = toast(getString(message))

    /** O Android enfileira os avisos; sem cancelar o anterior, toques repetidos os exibiriam um a um. */
    private fun toast(message: String) {
        lastToast?.cancel()
        lastToast = Toast.makeText(this, message, Toast.LENGTH_LONG).also { it.show() }
    }

    private var lastToast: Toast? = null

    override fun onResume() {
        super.onResume()
        screens.opening = false
        // O aviso de saída da janelinha pode se perder; sem isto, ela ocuparia a tela inteira.
        mini = isInPictureInPictureMode
        if (MonitorService.hasPreciseLocation(this)) locationDenied = false
        canLocate = Locator.isAllowed(this)
        batteryRestricted = !getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        volumeLow = MonitorService.isVolumeLow(this)
        refreshBluetooth()
    }

    override fun onStop() {
        locator.stop()
        super.onStop()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Não usa setAutoEnterEnabled: com navegação por gestos, ele depende da tela inicial de cada fabricante.
        if (!screens.opening) enterMini()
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

    private fun importFile(uri: Uri, allowSmaller: Boolean = false) {
        importing = true
        lifecycleScope.launch {
            val format = NumberFormat.getIntegerInstance()
            val message = when (val result = repository.import(uri, allowSmaller)) {
                is ImportResult.Success -> buildString {
                    append(getString(R.string.import_ok, format.format(result.points), format.format(result.skipped)))
                    if (result.missing.isNotEmpty()) {
                        append("\n\n").append(getString(R.string.import_missing, result.missing.joinToString { it.label }))
                    }
                }
                is ImportResult.Smaller -> {
                    val question = getString(
                        R.string.import_smaller, format.format(result.points), format.format(result.current),
                    )
                    smaller = uri to question
                    null
                }
                ImportResult.NoValidPoints -> getString(R.string.import_invalid)
                ImportResult.TooLarge -> getString(R.string.import_too_large)
                ImportResult.Unreadable -> getString(R.string.import_error)
            }
            importing = false
            importMessage = message
        }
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
