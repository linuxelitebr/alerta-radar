package io.github.linuxelitebr.alertaradar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import java.util.Locale

@Composable
fun AddButton(ready: Boolean, pending: Int, onClick: () -> Unit) {
    val color = if (ready) Palette.Amber else Palette.Dimmed
    val description = stringResource(R.string.add_point)
    Box {
        Box(
            Modifier.size(60.dp).clip(CircleShape).border(2.dp, color, CircleShape).clickable(onClick = onClick)
                .clearAndSetSemantics {
                    role = Role.Button
                    contentDescription = description
                    onClick {
                        onClick()
                        true
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(22.dp)) {
                val width = 3.dp.toPx()
                drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), width, StrokeCap.Round)
                drawLine(color, Offset(center.x, 0f), Offset(center.x, size.height), width, StrokeCap.Round)
            }
        }
        if (pending > 0) PendingCount(pending, Modifier.align(Alignment.TopEnd))
    }
}

/** Sobe a cada toque: quem estiver sem som ainda vê que o ponto ficou guardado. */
@Composable
private fun PendingCount(count: Int, modifier: Modifier) = Box(
    modifier.offset(x = 4.dp, y = (-4).dp).size(24.dp).background(Palette.Raised, CircleShape)
        .border(1.dp, Palette.Outline, CircleShape),
    contentAlignment = Alignment.Center,
) {
    Text(
        if (count > 9) "9+" else count.toString(), fontSize = 14.dp.asText(), lineHeight = 16.dp.asText(),
        fontWeight = FontWeight.SemiBold,
    )
}

fun describe(type: AlertType, limit: Int?) = if (limit == null) type.label else "${type.label}, $limit km/h"

@Composable
fun MyPoints(state: ScreenState, actions: ScreenActions, back: () -> Unit) = Scrollable {
    var removing by remember { mutableStateOf<AlertPoint?>(null) }
    Title(stringResource(R.string.mine_title), back)
    Text(stringResource(R.string.mine_help), Modifier.padding(top = 16.dp, bottom = 20.dp), color = Palette.Muted)
    // Os mais novos primeiro. O arquivo tem poucos pontos: não precisa de lista preguiçosa.
    state.personal.asReversed().take(MAX_SHOWN).forEach { point ->
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable(role = Role.Button) { actions.openMap(Position(point.latitude, point.longitude)) }
                    .heightIn(min = 64.dp).padding(vertical = 10.dp),
            ) {
                Text(describe(point.type, point.speedLimit))
                Text(
                    String.format(Locale.ROOT, "%.5f, %.5f", point.latitude, point.longitude),
                    color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton({ removing = point }) { Text(stringResource(R.string.remove), color = Palette.Amber) }
        }
    }
    if (state.personal.size > MAX_SHOWN) {
        Text(stringResource(R.string.mine_more, state.personal.size - MAX_SHOWN), color = Palette.Muted)
    }
    Spacer(Modifier.height(24.dp))
    Spacer(Modifier.weight(1f))
    if (state.personal.isNotEmpty()) {
        Text(
            stringResource(R.string.mine_privacy), Modifier.padding(bottom = 16.dp),
            color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
        )
        SecondaryButton(stringResource(R.string.mine_export), onClick = actions.exportPersonal)
        Spacer(Modifier.height(12.dp))
    }
    SecondaryButton(stringResource(R.string.mine_import), onClick = actions.importPersonal)

    removing?.let { point ->
        AlertDialog(
            onDismissRequest = { removing = null },
            confirmButton = {
                TextButton({
                    actions.removePoint(point)
                    removing = null
                }) { Text(stringResource(R.string.remove)) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.cancel)) } },
            text = { Text(stringResource(R.string.remove_confirm, point.type.label), color = Palette.Ink) },
            containerColor = Palette.Raised,
        )
    }
}

private const val MAX_SHOWN = 200
