package io.github.linuxelitebr.alertaradar

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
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
import androidx.compose.runtime.setValue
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        speaker = AlertSpeaker.acquire(this)
        lifecycleScope.launch { repository.load() }
        val installed = packageManager.getPackageInfo(packageName, 0)
        val version = installed.versionName.orEmpty()

        setContent {
            val monitor by Monitor.state.collectAsStateWithLifecycle()
            val current by settings.current.collectAsStateWithLifecycle()
            val data by repository.data.collectAsStateWithLifecycle()
            val voice by speaker.voice.collectAsStateWithLifecycle()
            val voices by speaker.voices.collectAsStateWithLifecycle()
            val miniEnabled = monitor.running && current.miniWindow

            val keepScreenOn = monitor.running && current.keepScreenOn
            LaunchedEffect(keepScreenOn) {
                if (keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            LaunchedEffect(miniEnabled) {
                if (Build.VERSION.SDK_INT >= 31 && supportsMini()) setPictureInPictureParams(miniParams(miniEnabled))
            }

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
                        ),
                        actions = actions,
                    )
                    importMessage?.let { MessageDialog(it) { importMessage = null } }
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
            Toast.makeText(this, R.string.battery_help, Toast.LENGTH_LONG).show()
            openAppSettings()
        },
        openLocationSettings = { open { startActivity(Intent(ACTION_LOCATION_SOURCE_SETTINGS)) } },
        installVoice = { open { startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) } },
        openUrl = { url -> open { startActivity(Intent(Intent.ACTION_VIEW, getString(url).toUri())) } },
        addPoint = ::addPoint,
        removePoint = { point -> lifecycleScope.launch { repository.removePersonal(point) } },
        openMap = ::openMap,
        exportPersonal = { open { exporter.launch("meus-pontos.csv") } },
        importPersonal = { open { personalPicker.launch(arrayOf("*/*")) } },
    )

    private fun addPoint(position: Position, type: AlertType, limit: Int?) {
        // Seis casas, como no arquivo: assim o ponto exportado e reimportado é o mesmo.
        fun rounded(degrees: Double) = (degrees * 1e6).roundToLong() / 1e6
        val point = AlertPoint(rounded(position.latitude), rounded(position.longitude), type, limit)
        lifecycleScope.launch { toast(if (repository.addPersonal(point)) R.string.add_saved else R.string.add_exists) }
    }

    private fun openMap(point: AlertPoint) {
        val place = "${point.latitude},${point.longitude}"
        open { startActivity(Intent(Intent.ACTION_VIEW, "geo:$place?q=$place".toUri())) }
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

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
        if (MonitorService.hasPreciseLocation(this)) locationDenied = false
        batteryRestricted = !getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        volumeLow = MonitorService.isVolumeLow(this)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // A partir do Android 12, o próprio sistema abre a janelinha (setAutoEnterEnabled).
        if (Build.VERSION.SDK_INT < 31 && !openingOtherScreen) enterMini()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        mini = isInPictureInPictureMode
    }

    private fun isOld(date: Long) = System.currentTimeMillis() - date > DATA_MAX_AGE_MS

    private fun supportsMini() = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun miniParams(autoEnter: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
        if (Build.VERSION.SDK_INT >= 31) builder.setAutoEnterEnabled(autoEnter)
        return builder.build()
    }

    /** Devolve false se a janelinha está desligada, não existe no aparelho ou foi bloqueada pelo usuário. */
    private fun enterMini(): Boolean {
        if (!Monitor.state.value.running || !settings.current.value.miniWindow || !supportsMini()) return false
        return try {
            enterPictureInPictureMode(miniParams(true))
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
        Toast.makeText(this, R.string.no_app, Toast.LENGTH_LONG).show()
    }

    private companion object {
        /** A base gratuita do MapaRadar sai uma vez por mês; a folga evita avisar antes da nova. */
        const val DATA_MAX_AGE_MS = 35L * 24 * 60 * 60 * 1000
    }
}
