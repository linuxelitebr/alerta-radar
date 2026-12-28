package io.github.linuxelitebr.alertaradar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linuxelitebr.alertaradar.core.AlertConfig
import io.github.linuxelitebr.alertaradar.core.AlertType
import java.text.NumberFormat
import kotlin.math.roundToInt

data class ScreenState(
    val monitor: MonitorState = MonitorState(),
    val config: AlertConfig = AlertConfig(),
    val loading: Boolean = false,
    val countByType: Map<AlertType, Int> = emptyMap(),
    val locationDenied: Boolean = false,
    val voiceMissing: Boolean = false,
)

class ScreenActions(
    val toggle: () -> Unit = {},
    val updateConfig: ((AlertConfig) -> AlertConfig) -> Unit = {},
    val importFile: () -> Unit = {},
    val test: () -> Unit = {},
    val testInBackground: () -> Unit = {},
    val openAppSettings: () -> Unit = {},
    val openLocationSettings: () -> Unit = {},
    val installVoice: () -> Unit = {},
)

private val LimitRed = Color(0xFFD32F2F)

@Composable
fun AlertaRadarTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Color(0xFFFFB020), onPrimary = Color(0xFF2A1A00),
            background = Color(0xFF10171F), surface = Color(0xFF10171F),
            onBackground = Color(0xFFE6EBF0), onSurface = Color(0xFFE6EBF0),
            onSurfaceVariant = Color(0xFFAAB6C2), surfaceContainer = Color(0xFF1B2530),
            secondaryContainer = Color(0xFF4A3510), onSecondaryContainer = Color(0xFFFFDDA6),
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF8A5200), onPrimary = Color.White,
            background = Color(0xFFF7F8FA), surface = Color(0xFFF7F8FA),
            onBackground = Color(0xFF16202B), onSurface = Color(0xFF16202B),
            onSurfaceVariant = Color(0xFF4C5966), surfaceContainer = Color(0xFFE9EDF1),
            secondaryContainer = Color(0xFFFFDDB0), onSecondaryContainer = Color(0xFF2C1A00),
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
fun MainScreen(state: ScreenState, actions: ScreenActions) {
    val total = state.countByType.values.sum()
    Scaffold { insets ->
        Box(Modifier.padding(insets).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                Dashboard(state.monitor)
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = actions.toggle,
                    enabled = state.monitor.running || total > 0,
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                    colors = if (state.monitor.running) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                ) {
                    Text(stringResource(if (state.monitor.running) R.string.stop else R.string.start), fontSize = 18.sp)
                }

                Problems(state, actions)

                SectionTitle(stringResource(R.string.section_types))
                AlertType.entries.filter { it != AlertType.OTHER || it in state.countByType }.forEach { type ->
                    SwitchRow(
                        title = type.label,
                        detail = state.countByType[type]?.let(::formatNumber),
                        checked = type in state.config.enabledTypes,
                    ) { on ->
                        actions.updateConfig {
                            it.copy(enabledTypes = if (on) it.enabledTypes + type else it.enabledTypes - type)
                        }
                    }
                }

                SectionTitle(stringResource(R.string.section_behavior))
                LeadTime(state.config, actions)
                SwitchRow(
                    title = stringResource(R.string.overspeed),
                    subtitle = stringResource(R.string.overspeed_detail),
                    checked = state.config.overspeedWarning,
                ) { on -> actions.updateConfig { it.copy(overspeedWarning = on) } }
                OutlinedButton(
                    onClick = if (state.monitor.running) actions.testInBackground else actions.test,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Text(
                        stringResource(if (state.monitor.running) R.string.test_background else R.string.test_alert),
                    )
                }

                SectionTitle(stringResource(R.string.section_data))
                Text(
                    when {
                        state.loading -> stringResource(R.string.data_loading)
                        total == 0 -> stringResource(R.string.data_empty)
                        else -> pluralStringResource(R.plurals.data_points, total, formatNumber(total))
                    },
                )
                OutlinedButton(
                    onClick = actions.importFile,
                    enabled = !state.loading,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) { Text(stringResource(R.string.import_file)) }

                Text(
                    stringResource(R.string.disclaimer),
                    Modifier.padding(vertical = 24.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Dashboard(monitor: MonitorState) {
    Column(Modifier.fillMaxWidth().heightIn(min = 220.dp), verticalArrangement = Arrangement.Center) {
        if (!monitor.running) {
            Text(
                stringResource(R.string.app_name),
                Modifier.semantics { heading() },
                fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.idle), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        val next = monitor.next
        val limit = next?.point?.speedLimit
        val over = next != null && limit != null && next.point.type.enforcesSpeed && monitor.speedKmh > limit
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f)) {
                Text(
                    if (monitor.gps == GpsStatus.OK) monitor.speedKmh.toString() else "–",
                    Modifier.alignByBaseline(),
                    fontSize = 96.sp, lineHeight = 100.sp, fontWeight = FontWeight.Bold,
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    stringResource(R.string.kmh),
                    Modifier.alignByBaseline().padding(start = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (limit != null) LimitSign(limit)
        }
        Text(
            when {
                monitor.gps != GpsStatus.OK -> stringResource(R.string.searching_gps)
                next == null -> stringResource(R.string.nothing_ahead)
                else -> next.point.type.label + " " +
                    stringResource(R.string.next_distance, (next.distance / 10).roundToInt() * 10)
            },
            fontSize = 24.sp, lineHeight = 30.sp,
            fontWeight = if (next != null) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun LimitSign(limit: Int) {
    val description = stringResource(R.string.limit, limit)
    Box(
        Modifier
            .size(88.dp)
            .background(Color.White, CircleShape)
            .border(9.dp, LimitRed, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            limit.toString(),
            Modifier.semantics { contentDescription = description },
            color = Color.Black, fontSize = 32.sp, fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun Problems(state: ScreenState, actions: ScreenActions) {
    if (state.locationDenied) {
        Problem(R.string.need_location, R.string.open_settings, actions.openAppSettings)
    }
    if (state.monitor.startFailed) Problem(R.string.start_failed)
    if (state.monitor.running && state.monitor.gps == GpsStatus.DISABLED) {
        Problem(R.string.gps_disabled, R.string.enable_gps, actions.openLocationSettings)
    }
    if (state.voiceMissing) Problem(R.string.voice_missing, R.string.install_voice, actions.installVoice)
}

@Composable
private fun Problem(message: Int, button: Int? = null, action: () -> Unit = {}) {
    Surface(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = if (button == null) 12.dp else 0.dp)) {
            Text(stringResource(message))
            if (button != null) {
                TextButton(
                    onClick = action,
                    modifier = Modifier.align(Alignment.End),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
                ) { Text(stringResource(button)) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    HorizontalDivider(Modifier.padding(top = 24.dp))
    Text(
        text,
        Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    detail: String? = null,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (detail != null) Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun LeadTime(config: AlertConfig, actions: ScreenActions) {
    val options = listOf(10 to R.string.lead_short, 15 to R.string.lead_normal, 25 to R.string.lead_long)
    Text(stringResource(R.string.lead_time))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        options.forEachIndexed { index, (seconds, label) ->
            SegmentedButton(
                selected = config.leadTimeSeconds == seconds,
                onClick = { actions.updateConfig { it.copy(leadTimeSeconds = seconds) } },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(stringResource(label)) }
        }
    }
    Text(
        stringResource(R.string.lead_example, (config.leadTimeSeconds * 80 / 3.6 / 10).roundToInt() * 10),
        Modifier.padding(bottom = 12.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun formatNumber(value: Int): String = NumberFormat.getIntegerInstance().format(value)
