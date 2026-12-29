package io.github.linuxelitebr.alertaradar

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linuxelitebr.alertaradar.core.AlertConfig
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import java.text.NumberFormat
import java.util.Date
import kotlin.math.roundToInt

data class ScreenState(
    val monitor: MonitorState = MonitorState(),
    val settings: UserSettings = UserSettings(),
    val loading: Boolean = false,
    val countByType: Map<AlertType, Int> = emptyMap(),
    val importedAt: Long? = null,
    /** Só os pontos da base principal, sem os da comunidade e os do usuário. */
    val baseCount: Int = 0,
    val personal: List<AlertPoint> = emptyList(),
    /** A base tem mais de um mês, contado da importação ou da instalação do app. */
    val dataOld: Boolean = false,
    val version: String = "",
    val locationDenied: Boolean = false,
    val batteryRestricted: Boolean = false,
    val voiceMissing: Boolean = false,
    val voices: List<String> = emptyList(),
    val bluetoothAllowed: Boolean = false,
    val notificationsOff: Boolean = false,
    val pairedDevices: List<PairedDevice> = emptyList(),
    val volumeLow: Boolean = false,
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
    val openWeather: () -> Unit = {},
    val addPoint: (Position, AlertType, Int?) -> Unit = { _, _, _ -> },
    /** Por que não dá para marcar agora: em movimento ou com GPS impreciso. */
    val explainAdd: (Boolean) -> Unit = {},
    val removePoint: (AlertPoint) -> Unit = {},
    val openMap: (AlertPoint) -> Unit = {},
    val exportPersonal: () -> Unit = {},
    val importPersonal: () -> Unit = {},
    val addTile: () -> Unit = {},
    val allowBluetooth: () -> Unit = {},
    val openBluetoothSettings: () -> Unit = {},
)

private enum class Page { HOME, TYPES, HOW, ABOUT, DATA, MINE, QUICK }

@Composable
fun AppScreen(state: ScreenState, actions: ScreenActions) {
    Surface(Modifier.fillMaxSize(), color = Palette.Black, contentColor = Palette.Ink) {
        if (state.monitor.running) {
            Driving(state, actions)
            return@Surface
        }
        var page by rememberSaveable { mutableStateOf(Page.HOME) }
        val back = { page = Page.HOME }
        BackHandler(page != Page.HOME, back)
        when (page) {
            Page.HOME -> Home(state, actions) { page = it }
            Page.TYPES -> Types(state, actions, back)
            Page.HOW -> How(state, actions, back)
            Page.ABOUT -> About(state, actions, back) { page = Page.DATA }
            Page.DATA -> DataPage(state, actions, back)
            Page.MINE -> MyPoints(state, actions, back)
            Page.QUICK -> QuickStart(state, actions, back)
        }
    }
}

@Composable
private fun Driving(state: ScreenState, actions: ScreenActions) {
    // A posição é a do toque no "+": escolher o tipo com o veículo já saindo não desloca o ponto.
    var adding by remember { mutableStateOf<Position?>(null) }
    val moving = state.monitor.speedKmh > MOVING_KMH
    LaunchedEffect(moving) { if (moving) adding = null }
    val position = adding
    if (position == null) {
        DrivingPanel(state, actions) {
            val here = state.monitor.stoppedAt
            if (here == null) actions.explainAdd(state.monitor.speedKmh > MonitorService.STOPPED_KMH) else adding = here
        }
    } else {
        AddPoint(
            onSave = { type, limit ->
                actions.addPoint(position, type, limit)
                adding = null
            },
            onCancel = { adding = null },
        )
    }
}

/** Em movimento, o painel volta a ocupar a tela. */
private const val MOVING_KMH = 10

/** Arquivo aberto por outro app: só substitui a base depois da confirmação. */
@Composable
fun ConfirmImport(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    confirmButton = { TextButton(onConfirm) { Text(stringResource(R.string.confirm_import_yes), fontWeight = FontWeight.SemiBold) } },
    dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    text = { Text(stringResource(R.string.confirm_import, name), color = Palette.Ink) },
    containerColor = Palette.Raised,
)

/** Diálogo, e não Toast: o Android 12 corta mensagens com mais de duas linhas. */
@Composable
fun MessageDialog(message: String, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.ok), fontWeight = FontWeight.SemiBold) } },
    text = { Text(message, color = Palette.Ink) },
    containerColor = Palette.Raised,
)

@Composable
fun Scrollable(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 20.dp),
            content = content,
        )
    }
}

@Composable
fun Title(text: String, back: (() -> Unit)? = null) {
    Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) {
            val description = stringResource(R.string.back)
            Box(
                Modifier.offset(x = (-14).dp).size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = back)
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) { Chevron(left = true) }
        }
        Text(
            text,
            Modifier.offset(x = if (back != null) (-8).dp else 0.dp).semantics { heading() },
            fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 44.sp,
        )
    }
}

@Composable
private fun Chevron(left: Boolean = false) {
    Canvas(Modifier.size(10.dp, 18.dp)) {
        val (from, to) = if (left) size.width to 0f else 0f to size.width
        val middle = Offset(to, size.height / 2)
        drawLine(Palette.Ink, Offset(from, 0f), middle, 2.5.dp.toPx(), StrokeCap.Round)
        drawLine(Palette.Ink, middle, Offset(from, size.height), 2.5.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
fun LinkRow(title: String, value: String = "", valueColor: Color = Palette.Muted, onClick: () -> Unit) {
    HorizontalDivider()
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 60.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, Modifier.weight(1f))
        Text(value, color = valueColor)
        Chevron()
    }
}

@Composable
private fun Home(state: ScreenState, actions: ScreenActions, open: (Page) -> Unit) {
    val total = state.countByType.values.sum()
    val empty = !state.loading && state.baseCount == 0 && state.personal.isEmpty()
    Scrollable {
        Title(stringResource(R.string.app_name))
        Text(
            when {
                state.loading -> stringResource(R.string.data_loading)
                empty -> stringResource(R.string.data_empty)
                else -> stringResource(R.string.data_ready, formatNumber(total))
            },
            color = Palette.Muted,
        )
        Spacer(Modifier.height(32.dp))
        if (empty) {
            Text(stringResource(R.string.data_empty_help), Modifier.padding(bottom = 20.dp))
            ImportSteps(state, actions)
        } else {
            StartButton(enabled = total > 0, actions.start, Modifier.align(Alignment.CenterHorizontally))
        }
        Problems(state, actions)
        when {
            state.loading || empty -> Unit
            state.baseCount == 0 -> DataNotice(R.string.base_missing) { open(Page.DATA) }
            state.dataOld -> DataNotice(R.string.data_old) { open(Page.DATA) }
        }
        Spacer(Modifier.height(32.dp))
        Spacer(Modifier.weight(1f))
        val alerts = state.settings.alerts
        val shown = shownTypes(state)
        LinkRow(
            stringResource(R.string.types_title),
            stringResource(R.string.types_count, shown.count { it in alerts.enabledTypes }, shown.size),
        ) { open(Page.TYPES) }
        LinkRow(
            stringResource(R.string.how_title),
            leadTimes.firstOrNull { it.first == alerts.leadTimeSeconds }?.let { stringResource(it.second) }.orEmpty(),
        ) { open(Page.HOW) }
        LinkRow(stringResource(R.string.quick_title)) { open(Page.QUICK) }
        LinkRow(stringResource(R.string.mine_title), formatNumber(state.personal.size)) { open(Page.MINE) }
        LinkRow(stringResource(R.string.weather), onClick = actions.openWeather)
        LinkRow(
            stringResource(R.string.battery),
            stringResource(if (state.batteryRestricted) R.string.battery_restricted else R.string.battery_ok),
            if (state.batteryRestricted) Palette.Amber else Palette.Muted,
            actions.openBatterySettings,
        )
        LinkRow(stringResource(R.string.about_row), state.version) { open(Page.ABOUT) }
    }
}

@Composable
private fun StartButton(enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val description = stringResource(R.string.start_description)
    Box(modifier.size(290.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val inset = 6.dp.toPx()
            drawArc(
                Color(0xFF4A3A17), 135f, 270f, false, Offset(inset, inset),
                Size(size.width - 2 * inset, size.height - 2 * inset),
                style = Stroke(12.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        Box(
            Modifier.size(218.dp).clip(CircleShape).background(if (enabled) Palette.Amber else Palette.Line)
                .clickable(enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.start),
                color = if (enabled) Palette.OnAmber else Palette.Muted,
                fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 54.sp, lineHeight = 60.sp,
            )
        }
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
        Text(text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier.fillMaxWidth().heightIn(min = 60.dp)) {
        Text(text, color = Palette.Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DataNotice(message: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Raised)
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(10.dp).background(Palette.Amber, CircleShape))
        Text(stringResource(message), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.see), color = Palette.Amber)
    }
}

/** O site exporta vários formatos e, sem marcar todos os tipos, a base vem incompleta. */
@Composable
private fun ImportSteps(state: ScreenState, actions: ScreenActions) {
    listOf(R.string.step_open, R.string.step_format, R.string.step_types, R.string.step_import)
        .forEachIndexed { index, step ->
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${index + 1}", Modifier.width(14.dp), color = Palette.Amber, fontWeight = FontWeight.Bold)
                Text(AnnotatedString.fromHtml(stringResource(step)), Modifier.weight(1f))
            }
        }
    Spacer(Modifier.height(10.dp))
    PrimaryButton(stringResource(R.string.open_maparadar)) { actions.openUrl(R.string.url_maparadar) }
    SecondaryButton(
        stringResource(if (state.loading) R.string.data_loading else R.string.import_file),
        Modifier.padding(top = 12.dp), actions.importFile,
    )
}

@Composable
private fun DataPage(state: ScreenState, actions: ScreenActions, back: () -> Unit) = Scrollable {
    Title(stringResource(R.string.data_title), back)
    Text(
        stringResource(if (state.dataOld) R.string.data_old_detail else R.string.data_detail),
        Modifier.padding(top = 16.dp, bottom = 24.dp), color = Palette.Muted,
    )
    ImportSteps(state, actions)
}

/** "Outros" só aparece quando a base tem pontos de tipo desconhecido. */
private fun shownTypes(state: ScreenState) =
    AlertType.entries.filter { it != AlertType.OTHER || it in state.countByType }

@Composable
private fun Types(state: ScreenState, actions: ScreenActions, back: () -> Unit) = Scrollable {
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

private fun ScreenActions.updateAlerts(change: (AlertConfig) -> AlertConfig) =
    update { it.copy(alerts = change(it.alerts)) }

private val leadTimes = listOf(10 to R.string.lead_short, 15 to R.string.lead_normal, 25 to R.string.lead_long)

private val speechStyles = listOf(
    SpeechStyle.NORMAL to R.string.style_normal,
    SpeechStyle.LIVELY to R.string.style_lively,
    SpeechStyle.ENERGETIC to R.string.style_energetic,
)

/** Metros antes do radar em que os bipes chegam ao máximo. */
private val peaks = listOf(50, 100, 150, 200)

@Composable
private fun How(state: ScreenState, actions: ScreenActions, back: () -> Unit) = Scrollable {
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

/** Escolha única entre opções lado a lado. */
@Composable
private fun Choice(options: List<Pair<Int, String>>, value: Int, onSelect: (Int) -> Unit) = Row(
    Modifier.padding(vertical = 10.dp).fillMaxWidth().background(Palette.Raised, RoundedCornerShape(16.dp))
        .padding(4.dp).selectableGroup(),
) {
    for ((option, label) in options) {
        val selected = option == value
        Box(
            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                .background(if (selected) Palette.Amber else Color.Transparent)
                .selectable(selected, role = Role.RadioButton) { onSelect(option) },
            contentAlignment = Alignment.Center,
        ) {
            Text(label, color = if (selected) Palette.OnAmber else Palette.Ink, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun About(
    state: ScreenState,
    actions: ScreenActions,
    back: () -> Unit,
    openData: () -> Unit,
) = Scrollable {
    val total = state.countByType.values.sum()
    val small = MaterialTheme.typography.bodySmall
    Title(stringResource(R.string.about_title), back)
    Row(Modifier.padding(top = 16.dp, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(84.dp).clip(RoundedCornerShape(21.dp)).background(Color(0xFF1B1917)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(R.drawable.ic_foreground), contentDescription = null,
                Modifier.requiredSize(126.dp), contentScale = ContentScale.FillBounds,
            )
        }
        Column(Modifier.padding(start = 18.dp)) {
            Text(stringResource(R.string.app_name), fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.version, state.version), color = Palette.Muted)
        }
    }
    PrimaryButton(stringResource(R.string.check_updates)) { actions.openUrl(R.string.url_releases) }
    Text(
        stringResource(R.string.check_updates_detail),
        Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp, bottom = 24.dp),
        color = Palette.Muted, style = small,
    )
    HorizontalDivider()
    Spacer(Modifier.height(14.dp))
    Fact(stringResource(R.string.data_row), stringResource(R.string.data_points, formatNumber(total)))
    if (state.baseCount > 0) {
        val date = state.importedAt?.let { DateFormat.getDateFormat(LocalContext.current).format(Date(it)) }
        Fact(
            stringResource(R.string.data_origin),
            if (date == null) stringResource(R.string.data_bundled) else stringResource(R.string.data_imported, date),
        )
    }
    Spacer(Modifier.height(14.dp))
    LinkRow(stringResource(R.string.data_title), onClick = openData)
    LinkRow(stringResource(R.string.source_code)) { actions.openUrl(R.string.url_source) }
    LinkRow(stringResource(R.string.privacy)) { actions.openUrl(R.string.url_privacy) }
    LinkRow(stringResource(R.string.license), stringResource(R.string.license_name)) { actions.openUrl(R.string.url_license) }
    Spacer(Modifier.height(16.dp))
    Spacer(Modifier.weight(1f))
    Text(stringResource(R.string.works_offline), Modifier.padding(bottom = 12.dp), style = small)
    Text(stringResource(R.string.disclaimer), color = Palette.Muted, style = small)
    Text(stringResource(R.string.made_in_brazil), Modifier.padding(top = 12.dp), style = small)
}

@Composable
private fun Fact(name: String, value: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Text(name, Modifier.weight(1f))
    Text(value, color = Palette.Muted)
}

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    value: String? = null,
    onChange: (Boolean) -> Unit,
) {
    HorizontalDivider()
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 64.dp).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (subtitle != null) Text(subtitle, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
        }
        if (value != null) Text(value, color = Palette.Muted)
        Switch(
            checked, onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Palette.OnAmber, checkedTrackColor = Palette.Amber,
                uncheckedThumbColor = Palette.Muted, uncheckedTrackColor = Palette.Line, uncheckedBorderColor = Palette.Line,
            ),
        )
    }
}

@Composable
fun Problems(state: ScreenState, actions: ScreenActions) {
    val monitor = state.monitor
    if (state.locationDenied) Problem(R.string.need_location, R.string.open_settings, actions.openAppSettings)
    if (monitor.startFailed) Problem(R.string.start_failed)
    if (monitor.running && monitor.gps == GpsStatus.DISABLED) {
        Problem(R.string.gps_disabled, R.string.enable_gps, actions.openLocationSettings)
    }
    if (if (monitor.running) monitor.volumeLow else state.volumeLow) {
        Problem(R.string.volume_low, R.string.raise_volume, actions.raiseVolume)
    }
    if (state.voiceMissing) Problem(R.string.voice_missing, R.string.install_voice, actions.installVoice)
}

@Composable
fun Problem(message: Int, button: Int? = null, action: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp)
            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(14.dp))
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(message), Modifier.weight(1f).padding(vertical = 6.dp),
            color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall,
        )
        if (button != null) {
            TextButton(action, colors = ButtonDefaults.textButtonColors(contentColor = Palette.Amber)) {
                Text(stringResource(button), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun formatNumber(value: Int): String = NumberFormat.getIntegerInstance().format(value)
