package io.github.linuxelitebr.alertaradar

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.text.NumberFormat

class MainActivity : ComponentActivity() {
    private val settings by lazy { Settings.get(this) }
    private val repository by lazy { AlertRepository.get(this) }
    private lateinit var speaker: AlertSpeaker
    private var locationDenied by mutableStateOf(false)
    private var batteryRestricted by mutableStateOf(false)
    private var importing by mutableStateOf(false)

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        locationDenied = !MonitorService.hasPreciseLocation(this)
        if (!locationDenied) MonitorService.start(this)
    }

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importFile(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        speaker = AlertSpeaker(this)
        lifecycleScope.launch { repository.load() }

        setContent {
            val monitor by Monitor.state.collectAsStateWithLifecycle()
            val config by settings.config.collectAsStateWithLifecycle()
            val data by repository.data.collectAsStateWithLifecycle()
            val voice by speaker.voice.collectAsStateWithLifecycle()

            LaunchedEffect(monitor.running) {
                if (monitor.running) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }

            AlertaRadarTheme {
                MainScreen(
                    state = ScreenState(
                        monitor = monitor,
                        config = config,
                        loading = data == null || importing,
                        countByType = data?.countByType.orEmpty(),
                        locationDenied = locationDenied,
                        batteryRestricted = batteryRestricted,
                        voiceMissing = voice == VoiceStatus.MISSING,
                    ),
                    actions = ScreenActions(
                        toggle = ::toggle,
                        updateConfig = settings::update,
                        importFile = { open { picker.launch(arrayOf("*/*")) } },
                        test = { speaker.announce(getString(R.string.test_phrase)) },
                        testInBackground = { startService(MonitorService.intent(this, MonitorService.ACTION_TEST)) },
                        openAppSettings = {
                            open {
                                startActivity(
                                    Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
                                )
                            }
                        },
                        dismissBatteryTip = {
                            settings.batteryTipDismissed = true
                            batteryRestricted = false
                        },
                        openLocationSettings = { open { startActivity(Intent(ACTION_LOCATION_SOURCE_SETTINGS)) } },
                        installVoice = {
                            open { startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }
                        },
                    ),
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (MonitorService.hasPreciseLocation(this)) locationDenied = false
        batteryRestricted = !settings.batteryTipDismissed &&
            !getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
    }

    override fun onDestroy() {
        speaker.close()
        super.onDestroy()
    }

    private fun toggle() {
        if (Monitor.state.value.running) {
            startService(MonitorService.intent(this, MonitorService.ACTION_STOP))
            return
        }
        permissions.launch(
            buildList {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }.toTypedArray(),
        )
    }

    private fun importFile(uri: Uri) {
        importing = true
        lifecycleScope.launch {
            val format = NumberFormat.getIntegerInstance()
            val message = when (val result = repository.import(uri)) {
                is ImportResult.Success ->
                    getString(R.string.import_ok, format.format(result.points), format.format(result.skipped))
                ImportResult.NoValidPoints -> getString(R.string.import_invalid)
                ImportResult.Unreadable -> getString(R.string.import_error)
            }
            importing = false
            Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun open(action: () -> Unit) = try {
        action()
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_app, Toast.LENGTH_LONG).show()
    }
}
