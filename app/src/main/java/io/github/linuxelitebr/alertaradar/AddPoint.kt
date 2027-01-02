package io.github.linuxelitebr.alertaradar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linuxelitebr.alertaradar.core.AlertType
import kotlinx.coroutines.delay

private val limits = listOf(20, 30, 40, 50, 60, 70, 80, 90, 100, 110)

/** De luva, um toque sai dobrado. O segundo cairia num limite, que já salva. */
private const val DOUBLE_TAP_MS = 400L

/**
 * O tipo e, se ele fiscaliza velocidade, o limite.
 * Com [adjust], termina numa confirmação com o ajuste do lugar; sem ele, o último toque já salva.
 */
@Composable
fun AddPoint(
    detail: String,
    onSave: (AlertType, Int?) -> Unit,
    onCancel: () -> Unit,
    onDiscard: (() -> Unit)? = null,
    adjust: (@Composable () -> Unit)? = null,
) {
    var type by remember { mutableStateOf<AlertType?>(null) }
    var limit by remember { mutableStateOf<Int?>(null) }
    var confirming by remember { mutableStateOf(false) }
    val finish = { chosen: AlertType, value: Int? ->
        if (adjust == null) {
            onSave(chosen, value)
        } else {
            type = chosen
            limit = value
            confirming = true
        }
    }
    val back = {
        when {
            confirming && type?.enforcesSpeed == true -> confirming = false
            type != null -> {
                type = null
                confirming = false
            }
            else -> onCancel()
        }
    }
    BackHandler(onBack = back)
    val chosen = type
    when {
        chosen == null -> Scrollable {
            Title(stringResource(R.string.add_title), back)
            Text(detail, Modifier.padding(top = 8.dp, bottom = 16.dp), color = Palette.Muted)
            TypeGrid { if (it.enforcesSpeed) type = it else finish(it, null) }
            if (onDiscard != null) {
                Spacer(Modifier.height(24.dp))
                SecondaryButton(stringResource(R.string.discard), onClick = onDiscard)
            }
        }
        !confirming -> LimitChoice(chosen, back) { finish(chosen, it) }
        else -> Scrollable {
            Title(stringResource(R.string.add_confirm), back)
            Text(describe(chosen, limit), Modifier.padding(top = 24.dp), fontSize = 26.sp, lineHeight = 32.sp)
            Text(detail, Modifier.padding(top = 8.dp, bottom = 32.dp), color = Palette.Muted)
            adjust?.invoke()
            PrimaryButton(stringResource(R.string.save)) { onSave(chosen, limit) }
            Spacer(Modifier.height(12.dp))
            SecondaryButton(stringResource(R.string.cancel), onClick = onCancel)
        }
    }
}

@Composable
private fun LimitChoice(type: AlertType, back: () -> Unit, onChoose: (Int?) -> Unit) = Scrollable {
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(DOUBLE_TAP_MS)
        ready = true
    }
    val choose = { value: Int? -> if (ready) onChoose(value) }
    Title(type.label, back)
    Text(stringResource(R.string.add_limit), Modifier.padding(top = 8.dp, bottom = 16.dp), color = Palette.Muted)
    limits.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
            pair.forEach { value -> SecondaryButton(value.toString(), Modifier.weight(1f)) { choose(value) } }
        }
    }
    SecondaryButton(stringResource(R.string.add_unknown)) { choose(null) }
}
