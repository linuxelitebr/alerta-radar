package io.github.linuxelitebr.alertaradar

import android.content.Context
import androidx.core.content.edit
import io.github.linuxelitebr.alertaradar.core.AlertConfig
import io.github.linuxelitebr.alertaradar.core.AlertType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class Settings private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val config: StateFlow<AlertConfig> = state.asStateFlow()

    /** O usuário dispensou a orientação sobre economia de bateria. */
    var batteryTipDismissed: Boolean
        get() = prefs.getBoolean(BATTERY_TIP, false)
        set(value) = prefs.edit { putBoolean(BATTERY_TIP, value) }

    fun update(change: (AlertConfig) -> AlertConfig) {
        val config = change(state.value)
        state.value = config
        prefs.edit {
            // Grava os desligados: tipos criados em versões futuras já nascem ligados.
            putStringSet(DISABLED, (AlertType.entries - config.enabledTypes).map { it.name }.toSet())
            putInt(LEAD_TIME, config.leadTimeSeconds)
            putBoolean(OVERSPEED, config.overspeedWarning)
        }
    }

    private fun read(): AlertConfig {
        val default = AlertConfig()
        val disabled = prefs.getStringSet(DISABLED, emptySet()).orEmpty()
        return AlertConfig(
            enabledTypes = AlertType.entries.filter { it.name !in disabled }.toSet(),
            leadTimeSeconds = prefs.getInt(LEAD_TIME, default.leadTimeSeconds),
            overspeedWarning = prefs.getBoolean(OVERSPEED, default.overspeedWarning),
        )
    }

    companion object {
        private const val DISABLED = "disabled_types"
        private const val LEAD_TIME = "lead_time"
        private const val BATTERY_TIP = "battery_tip_dismissed"
        private const val OVERSPEED = "overspeed"

        @Volatile private var instance: Settings? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Settings(context.applicationContext).also { instance = it }
        }
    }
}
