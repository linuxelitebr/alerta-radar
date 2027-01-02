package io.github.linuxelitebr.alertaradar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linuxelitebr.alertaradar.core.HomeNotice

@Composable
fun Home(state: ScreenState, actions: ScreenActions, open: (Page) -> Unit) {
    val total = state.countByType.values.sum()
    val empty = !state.loading && total == 0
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
        if (state.batteryRestricted) {
            Notice(
                R.string.battery_notice, R.string.battery_notice_detail, R.string.battery_restricted,
                onClick = actions.openBatterySettings,
            )
        }
        if (!state.loading && !empty) {
            when (HomeNotice.pick(state.pending.isNotEmpty(), state.baseCount > 0, state.dataOld, state.updateDue)) {
                HomeNotice.PENDING ->
                    Notice(R.string.pending_title, R.string.pending_notice_detail) { open(Page.PENDING) }
                HomeNotice.BASE_OLD -> Notice(R.string.data_old) { open(Page.DATA) }
                HomeNotice.UPDATE -> Notice(
                    R.string.update_notice, R.string.update_notice_detail,
                    onDismiss = actions.dismissUpdate, onClick = actions.checkUpdate,
                )
                HomeNotice.BASE_MISSING ->
                    Notice(R.string.base_missing, R.string.base_missing_detail) { open(Page.DATA) }
                null -> Unit
            }
        }
        Spacer(Modifier.height(32.dp))
        Spacer(Modifier.weight(1f))
        val alerts = state.settings.alerts
        val shown = shownTypes(state)
        LinkRow(stringResource(R.string.map_title)) { open(Page.MAP) }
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
fun Notice(
    message: Int,
    detail: Int? = null,
    button: Int = R.string.see,
    onDismiss: (() -> Unit)? = null,
    onClick: () -> Unit,
) = Notice(stringResource(message), detail?.let { stringResource(it) }, stringResource(button), onDismiss, onClick)

@Composable
fun Notice(
    message: String,
    detail: String? = null,
    button: String,
    onDismiss: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Raised)
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(10.dp).background(Palette.Amber, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(message, fontWeight = FontWeight.SemiBold)
            if (detail != null) {
                Text(detail, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(button, color = Palette.Amber)
        if (onDismiss != null) Dismiss(onDismiss)
    }
}

@Composable
fun Dismiss(onClick: () -> Unit) {
    val description = stringResource(R.string.dismiss)
    Box(
        // A área de toque é maior que o X; o deslocamento alinha o desenho à margem do cartão.
        Modifier.offset(x = 12.dp).size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(14.dp)) {
            val width = 2.dp.toPx()
            drawLine(Palette.Muted, Offset.Zero, Offset(size.width, size.height), width, StrokeCap.Round)
            drawLine(Palette.Muted, Offset(size.width, 0f), Offset(0f, size.height), width, StrokeCap.Round)
        }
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
fun DataPage(state: ScreenState, actions: ScreenActions, back: () -> Unit) = Scrollable {
    Title(stringResource(R.string.data_title), back)
    Text(
        stringResource(if (state.dataOld) R.string.data_old_detail else R.string.data_detail),
        Modifier.padding(top = 16.dp, bottom = 24.dp), color = Palette.Muted,
    )
    ImportSteps(state, actions)
}
