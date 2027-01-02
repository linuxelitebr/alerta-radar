package io.github.linuxelitebr.alertaradar

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.linuxelitebr.alertaradar.core.PendingPoint
import kotlinx.coroutines.delay

/** Com os alertas ligados: o painel e, só com o carro parado, a escolha do tipo dos pontos. */
@Composable
fun Driving(state: ScreenState, actions: ScreenActions) {
    // A posição é a do toque no "+": escolher o tipo com o veículo já saindo não desloca o ponto.
    var adding by remember { mutableStateOf<PendingPoint?>(null) }
    var classifying by remember { mutableStateOf(false) }
    val moving = state.monitor.speedKmh > MOVING_KMH
    LaunchedEffect(moving) {
        if (!moving) return@LaunchedEffect
        adding?.let(actions.keepForLater)
        adding = null
        classifying = false
    }
    val point = adding
    when {
        point != null -> AddPoint(
            detail = stringResource(R.string.add_help),
            onSave = { type, limit ->
                actions.saveHere(point, type, limit)
                adding = null
            },
            onCancel = {
                actions.discard(point)
                adding = null
            },
        )
        classifying -> {
            BackHandler { classifying = false }
            PendingPage(state, actions) { classifying = false }
        }
        else -> DrivingPanel(
            state, actions,
            onAdd = {
                val here = state.monitor.stoppedAt
                if (here == null) actions.markMoving()
                else adding = PendingPoint(here.latitude, here.longitude, null, System.currentTimeMillis())
                    // Guardado já: abrir outro app no meio da escolha não pode perder o ponto.
                    .also(actions.hold)
            },
            onClassify = { classifying = true }.takeIf { settled(state) && state.pending.isNotEmpty() },
            // Andando, não: o painel é dos alertas, e o ponto pode ser removido depois em "Meus pontos".
            saved = state.saved.takeIf { !moving },
            onUndo = { saved ->
                adding = saved.from
                actions.undo(saved)
            },
        )
    }
}

/** Parado há alguns segundos: no anda e para do trânsito, o aviso não fica piscando. */
@Composable
private fun settled(state: ScreenState): Boolean {
    val stopped = state.monitor.gps == GpsStatus.OK && state.monitor.speedKmh <= MonitorService.STOPPED_KMH
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(stopped) {
        if (stopped) delay(SETTLE_MS)
        settled = stopped
    }
    return stopped && settled
}

/** Em movimento, o painel volta a ocupar a tela. */
private const val MOVING_KMH = 10
private const val SETTLE_MS = 3_000L
