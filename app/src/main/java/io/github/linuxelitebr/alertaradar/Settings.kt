package io.github.linuxelitebr.alertaradar

import android.content.Context
import androidx.core.content.edit
import io.github.linuxelitebr.alertaradar.core.AlertConfig
import io.github.linuxelitebr.alertaradar.core.AlertType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Multiplicam o ritmo e o tom que o usuário escolheu no Android. */
enum class SpeechStyle(val rate: Float, val pitch: Float) { NORMAL(1f, 1f), LIVELY(1.12f, 1.08f), ENERGETIC(1.25f, 1.15f) }

data class UserSettings(
    val alerts: AlertConfig = AlertConfig(progressiveBeeps = true),
    /** Mostra o painel em picture-in-picture ao sair do app. */
    val miniWindow: Boolean = true,
    /** Impede a tela de apagar e bloquear enquanto o painel ou a janelinha estiver visível. */
    val keepScreenOn: Boolean = true,
    val gpsLossWarning: Boolean = true,
    val speechStyle: SpeechStyle = SpeechStyle.NORMAL,
    /** Nome da voz no sintetizador, ou null para a padrão do Android. */
    val voice: String? = null,
    /** Endereços Bluetooth que disparam o lembrete de iniciar. */
    val reminderDevices: Set<String> = emptySet(),
    /** Quando o usuário verificou se há versão nova ou dispensou o lembrete. */
    val updateSeenAt: Long = 0,
    /** Consulta a chance de chuva. Envia a localização, por isso nasce desligada. */
    val rainChance: Boolean = false,
)

class Settings private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val current: StateFlow<UserSettings> = state.asStateFlow()

    fun update(change: (UserSettings) -> UserSettings) {
        val new = change(state.value)
        state.value = new
        prefs.edit {
            // Grava os desligados: tipos criados em versões futuras já nascem ligados.
            putStringSet(DISABLED, (AlertType.entries - new.alerts.enabledTypes).map { it.name }.toSet())
            putInt(LEAD_TIME, new.alerts.leadTimeSeconds)
            putBoolean(OVERSPEED, new.alerts.overspeedWarning)
            putBoolean(ARRIVAL_BEEP, new.alerts.arrivalBeep)
            putBoolean(PROGRESSIVE, new.alerts.progressiveBeeps)
            putInt(PEAK, new.alerts.peakMeters)
            putBoolean(MINI_WINDOW, new.miniWindow)
            putBoolean(KEEP_SCREEN_ON, new.keepScreenOn)
            putBoolean(GPS_LOSS, new.gpsLossWarning)
            putString(SPEECH_STYLE, new.speechStyle.name)
            putString(VOICE, new.voice)
            putStringSet(REMINDER_DEVICES, new.reminderDevices)
            putLong(UPDATE_SEEN, new.updateSeenAt)
            putBoolean(RAIN, new.rainChance)
        }
    }

    private fun read(): UserSettings {
        val default = UserSettings()
        val disabled = prefs.getStringSet(DISABLED, emptySet()).orEmpty()
        return UserSettings(
            alerts = AlertConfig(
                enabledTypes = AlertType.entries.filter { it.name !in disabled }.toSet(),
                leadTimeSeconds = prefs.getInt(LEAD_TIME, default.alerts.leadTimeSeconds),
                overspeedWarning = prefs.getBoolean(OVERSPEED, default.alerts.overspeedWarning),
                arrivalBeep = prefs.getBoolean(ARRIVAL_BEEP, default.alerts.arrivalBeep),
                progressiveBeeps = prefs.getBoolean(PROGRESSIVE, default.alerts.progressiveBeeps),
                peakMeters = prefs.getInt(PEAK, default.alerts.peakMeters),
            ),
            miniWindow = prefs.getBoolean(MINI_WINDOW, default.miniWindow),
            keepScreenOn = prefs.getBoolean(KEEP_SCREEN_ON, default.keepScreenOn),
            gpsLossWarning = prefs.getBoolean(GPS_LOSS, default.gpsLossWarning),
            speechStyle = SpeechStyle.entries.find { it.name == prefs.getString(SPEECH_STYLE, null) } ?: default.speechStyle,
            voice = prefs.getString(VOICE, null),
            reminderDevices = prefs.getStringSet(REMINDER_DEVICES, emptySet()).orEmpty().toSet(),
            updateSeenAt = prefs.getLong(UPDATE_SEEN, default.updateSeenAt),
            rainChance = prefs.getBoolean(RAIN, default.rainChance),
        )
    }

    companion object {
        private const val DISABLED = "disabled_types"
        private const val LEAD_TIME = "lead_time"
        private const val OVERSPEED = "overspeed"
        private const val ARRIVAL_BEEP = "arrival_beep"
        private const val PROGRESSIVE = "progressive_beeps"
        private const val PEAK = "peak_meters"
        private const val MINI_WINDOW = "mini_window"
        private const val KEEP_SCREEN_ON = "keep_screen_on"
        private const val GPS_LOSS = "gps_loss"
        private const val SPEECH_STYLE = "speech_style"
        private const val VOICE = "voice"
        private const val REMINDER_DEVICES = "reminder_devices"
        private const val UPDATE_SEEN = "update_seen_at"
        private const val RAIN = "rain_chance"

        @Volatile private var instance: Settings? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Settings(context.applicationContext).also { instance = it }
        }
    }
}
