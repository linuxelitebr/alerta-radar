package io.github.linuxelitebr.alertaradar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat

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

/** Escolha única entre opções lado a lado. */
@Composable
fun Choice(options: List<Pair<Int, String>>, value: Int, onSelect: (Int) -> Unit) = Row(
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
fun PrimaryButton(text: String, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
        Text(text, fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier.fillMaxWidth().heightIn(min = 60.dp)) {
        Text(text, color = Palette.Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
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

/** Diálogo, e não Toast: o Android 12 corta mensagens com mais de duas linhas. */
@Composable
fun MessageDialog(message: String, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.ok), fontWeight = FontWeight.SemiBold) } },
    text = { Text(message, color = Palette.Ink) },
    containerColor = Palette.Raised,
)

/** Arquivo aberto por outro app: só substitui a base depois da confirmação. */
@Composable
fun ConfirmImport(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    confirmButton = {
        TextButton(onConfirm) { Text(stringResource(R.string.confirm_import_yes), fontWeight = FontWeight.SemiBold) }
    },
    dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    text = { Text(stringResource(R.string.confirm_import, name), color = Palette.Ink) },
    containerColor = Palette.Raised,
)

fun formatNumber(value: Int): String = NumberFormat.getIntegerInstance().format(value)
