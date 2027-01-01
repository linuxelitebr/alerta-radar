package io.github.linuxelitebr.alertaradar

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.linuxelitebr.alertaradar.core.AlertConfig
import io.github.linuxelitebr.alertaradar.core.AlertType
import kotlin.math.roundToInt

val leadTimes = listOf(10 to R.string.lead_short, 15 to R.string.lead_normal, 25 to R.string.lead_long)

private val speechStyles = listOf(
    SpeechStyle.NORMAL to R.string.style_normal,
    SpeechStyle.LIVELY to R.string.style_lively,
    SpeechStyle.ENERGETIC to R.string.style_energetic,
)

/** Metros antes do radar em que os bipes chegam ao máximo. */
private val peaks = listOf(50, 100, 150, 200)

/** "Outros" só aparece quando a base tem pontos de tipo desconhecido. */
fun shownTypes(state: ScreenState) =
    AlertType.entries.filter { it != AlertType.OTHER || it in state.countByType }

private fun ScreenActions.updateAlerts(change: (AlertConfig) -> AlertConfig) =
    update { it.copy(alerts = change(it.alerts)) }

@Composable
fun Types(state: ScreenState, actions: ScreenActions, back: () -> Unit) = Scrollable {
    Title(stringResource(R.string.types_title), back)
    Spacer(Modifier.height(16.dp))
    shownTypes(state).forEach { type ->
        SwitchRow(
            title = type.label,
            value = state.countByType[type]?.let(::formatNumber),
            checked = type in state.settings.alerts.enabledTypes,
        ) { on ->
            actions.updateAlerts { it.copy(enabledTypes = if (on) it.enabledTypes + type else it.enabledTypes - type) }
        }
    }
    Text(
        stringResource(R.string.types_tip), Modifier.padding(top = 20.dp),
        color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
fun How(state: ScreenState, actions: ScreenActions, back: () -> Unit) = Scrollable {
    val settings = state.settings
    val alerts = settings.alerts
    val peak = if (alerts.progressiveBeeps) alerts.peakMeters else 0
    Title(stringResource(R.string.how_title), back)
    Text(stringResource(R.string.lead_time), Modifier.padding(top = 16.dp))
    Choice(leadTimes.map { (seconds, label) -> seconds to stringResource(label) }, alerts.leadTimeSeconds) { seconds ->
        actions.updateAlerts { it.copy(leadTimeSeconds = seconds) }
    }
    Text(
        stringResource(R.string.lead_example, (alerts.leadTimeSeconds * 80 / 3.6 / 10).roundToInt() * 10 + peak),
        Modifier.padding(bottom = 20.dp), color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
    )
    SwitchRow(stringResource(R.string.overspeed), alerts.overspeedWarning, stringResource(R.string.overspeed_detail)) { on ->
        actions.updateAlerts { it.copy(overspeedWarning = on) }
    }
    SwitchRow(stringResource(R.string.arrival_beep), alerts.arrivalBeep, stringResource(R.string.arrival_beep_detail)) { on ->
        actions.updateAlerts { it.copy(arrivalBeep = on) }
    }
    SwitchRow(
        stringResource(R.string.progressive), alerts.progressiveBeeps, stringResource(R.string.progressive_detail),
    ) { on ->
        actions.updateAlerts { it.copy(progressiveBeeps = on) }
    }
    if (alerts.progressiveBeeps) {
        Text(
            stringResource(R.string.peak), Modifier.padding(top = 4.dp),
            color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
        )
        Choice(peaks.map { it to stringResource(R.string.meters, it) }, alerts.peakMeters) { meters ->
            actions.updateAlerts { it.copy(peakMeters = meters) }
        }
        Spacer(Modifier.height(10.dp))
    }
    SwitchRow(stringResource(R.string.keep_screen), settings.keepScreenOn, stringResource(R.string.keep_screen_detail)) { on ->
        actions.update { it.copy(keepScreenOn = on) }
    }
    SwitchRow(stringResource(R.string.mini_window), settings.miniWindow, stringResource(R.string.mini_window_detail)) { on ->
        actions.update { it.copy(miniWindow = on) }
    }
    SwitchRow(stringResource(R.string.gps_loss), settings.gpsLossWarning, stringResource(R.string.gps_loss_detail)) { on ->
        actions.update { it.copy(gpsLossWarning = on) }
    }
    SwitchRow(stringResource(R.string.rain), settings.rainChance, stringResource(R.string.rain_detail)) { on ->
        actions.update { it.copy(rainChance = on) }
    }
    if (!state.voiceMissing) VoiceOptions(state, actions)
    Problems(state, actions)
    Spacer(Modifier.height(24.dp))
    Spacer(Modifier.weight(1f))
    SecondaryButton(stringResource(R.string.test_sound), onClick = actions.test)
}

/** Cada mudança toca uma amostra. */
@Composable
private fun VoiceOptions(state: ScreenState, actions: ScreenActions) {
    val settings = state.settings
    HorizontalDivider()
    Text(stringResource(R.string.speech_style), Modifier.padding(top = 16.dp))
    Choice(speechStyles.map { (style, label) -> style.ordinal to stringResource(label) }, settings.speechStyle.ordinal) { index ->
        actions.update { it.copy(speechStyle = SpeechStyle.entries[index]) }
        actions.previewVoice()
    }
    Spacer(Modifier.height(10.dp))
    if (state.voices.size < 2) return
    val position = state.voices.indexOf(settings.voice)
    LinkRow(
        stringResource(R.string.change_voice),
        if (position < 0) stringResource(R.string.voice_default)
        else stringResource(R.string.types_count, position + 1, state.voices.size),
    ) {
        actions.update { it.copy(voice = state.voices.getOrNull(position + 1)) }
        actions.previewVoice()
    }
}
