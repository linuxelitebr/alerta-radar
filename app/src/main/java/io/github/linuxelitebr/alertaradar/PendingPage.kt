package io.github.linuxelitebr.alertaradar

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.linuxelitebr.alertaradar.core.PendingPoint
import kotlin.math.abs

/** Um ponto por linha, do mais novo ao mais antigo; o toque abre a escolha do tipo. */
@Composable
fun PendingPage(state: ScreenState, actions: ScreenActions, back: () -> Unit) {
    var chosen by remember { mutableStateOf<PendingPoint?>(null) }
    val point = chosen
    if (point != null) {
        Classify(point, actions) { chosen = null }
        return
    }
    // Classificado ou descartado o último, não há mais o que fazer aqui.
    LaunchedEffect(state.pending.isEmpty()) { if (state.pending.isEmpty()) back() }
    val context = LocalContext.current
    Scrollable {
        Title(stringResource(R.string.pending_page), back)
        Text(stringResource(R.string.pending_help), Modifier.padding(top = 8.dp, bottom = 16.dp), color = Palette.Muted)
        state.pending.asReversed().take(MAX_SHOWN).forEach { LinkRow(markedAt(context, it)) { chosen = it } }
    }
}

private fun markedAt(context: Context, point: PendingPoint): String = DateUtils.formatDateTime(
    context, point.markedAt,
    DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
)

@Composable
private fun Classify(point: PendingPoint, actions: ScreenActions, close: () -> Unit) {
    var meters by remember { mutableIntStateOf(0) }
    var discarding by remember { mutableStateOf(false) }
    AddPoint(
        detail = markedAt(LocalContext.current, point),
        onSave = { type, limit ->
            actions.classify(point, meters, type, limit)
            close()
        },
        onCancel = close,
        onDiscard = { discarding = true },
        adjust = { Adjust(point, meters, actions) { meters = it } },
    )
    if (discarding) {
        AlertDialog(
            onDismissRequest = { discarding = false },
            confirmButton = {
                TextButton({
                    actions.discard(point)
                    close()
                }) { Text(stringResource(R.string.discard)) }
            },
            dismissButton = { TextButton({ discarding = false }) { Text(stringResource(R.string.cancel)) } },
            text = { Text(stringResource(R.string.discard_confirm), color = Palette.Ink) },
            containerColor = Palette.Raised,
        )
    }
}

/** O toque costuma sair depois do obstáculo. A correção segue a linha do rumo, que basta para poucos metros. */
@Composable
private fun Adjust(point: PendingPoint, meters: Int, actions: ScreenActions, change: (Int) -> Unit) {
    if (point.bearing != null) {
        Text(
            when {
                meters < 0 -> stringResource(R.string.adjust_before, -meters)
                meters > 0 -> stringResource(R.string.adjust_after, meters)
                else -> stringResource(R.string.adjust_none)
            },
            Modifier.padding(bottom = 12.dp), fontWeight = FontWeight.SemiBold,
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            for (step in listOf(-STEP_METERS, STEP_METERS)) {
                val label = if (step < 0) R.string.step_before else R.string.step_after
                SecondaryButton(stringResource(label, abs(step)), Modifier.weight(1f)) {
                    change((meters + step).coerceIn(-MAX_METERS, MAX_METERS))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    SecondaryButton(stringResource(R.string.see_map)) {
        val (latitude, longitude) = point.moved(meters)
        actions.openMap(Position(latitude, longitude))
    }
    Spacer(Modifier.height(32.dp))
}

private const val STEP_METERS = 10

/** Mais longe que isso, a linha reta já pode ter saído da rua. */
private const val MAX_METERS = 200
private const val MAX_SHOWN = 100
