package io.github.linuxelitebr.alertaradar

import android.content.Context
import androidx.core.content.edit
import io.github.linuxelitebr.alertaradar.core.AlertConfig
import io.github.linuxelitebr.alertaradar.core.AlertType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UserSettings(
    val alerts: AlertConfig = AlertConfig(),
    /** Mostra o painel em picture-in-picture ao sair do app. */
    val miniWindow: Boolean = true,
    val gpsLossWarning: Boolean = true,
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
            putBoolean(MINI_WINDOW, new.miniWindow)
            putBoolean(GPS_LOSS, new.gpsLossWarning)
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
            ),
            miniWindow = prefs.getBoolean(MINI_WINDOW, default.miniWindow),
            gpsLossWarning = prefs.getBoolean(GPS_LOSS, default.gpsLossWarning),
        )
    }

    companion object {
        private const val DISABLED = "disabled_types"
        private const val LEAD_TIME = "lead_time"
        private const val OVERSPEED = "overspeed"
        private const val ARRIVAL_BEEP = "arrival_beep"
        private const val PROGRESSIVE = "progressive_beeps"
        private const val MINI_WINDOW = "mini_window"
        private const val GPS_LOSS = "gps_loss"

        @Volatile private var instance: Settings? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Settings(context.applicationContext).also { instance = it }
        }
    }
}
