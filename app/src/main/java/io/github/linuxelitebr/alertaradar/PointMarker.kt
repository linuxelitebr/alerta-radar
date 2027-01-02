package io.github.linuxelitebr.alertaradar

import android.content.Context
import android.os.SystemClock
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.Marking
import io.github.linuxelitebr.alertaradar.core.PendingPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToLong

/** Salvo com um toque só, e ainda dá para desfazer. */
data class SavedPoint(val from: PendingPoint, val point: AlertPoint)

/** O que o "+" grava: na hora, com o carro parado, ou para classificar depois, com ele andando. */
class PointMarker(
    private val context: Context,
    private val speaker: AlertSpeaker,
    private val scope: CoroutineScope,
    private val toast: (String) -> Unit,
) {
    private val repository = AlertRepository.get(context)
    private val pending = PendingPoints.get(context)
    private val undoable = MutableStateFlow<SavedPoint?>(null)

    /** null quando não há o que desfazer, ou o prazo passou. */
    val saved: StateFlow<SavedPoint?> = undoable.asStateFlow()

    /** Desfazer e escolher de novo logo em seguida: a segunda gravação precisa ver o resultado da primeira. */
    private val order = Mutex()

    /** Responde só com som, para o motorista não olhar a tela. O texto aparece se não deu certo. */
    fun markMoving() {
        val last = Monitor.lastFix
        if (last == null || !Marking.isUsable(last.fix, SystemClock.elapsedRealtime() - last.at)) {
            speaker.confirmMark(saved = false)
            toast(context.getString(R.string.add_imprecise))
            return
        }
        keep(PendingPoint(last.fix.latitude, last.fix.longitude, last.fix.bearing, System.currentTimeMillis()))
    }

    /** Guarda sem som, enquanto o usuário escolhe o tipo. */
    fun hold(point: PendingPoint) {
        undoable.value = null
        inOrder { if (!pending.add(point)) toast(context.getString(R.string.mark_failed)) }
    }

    /** O carro saiu antes de o usuário escolher o tipo. */
    fun keep(point: PendingPoint) {
        inOrder {
            val saved = pending.add(point)
            speaker.confirmMark(saved)
            if (!saved) toast(context.getString(R.string.mark_failed))
        }
    }

    fun discard(point: PendingPoint) {
        inOrder { pending.remove(point) }
    }

    /** Com o veículo parado: um toque salva, e o painel oferece desfazer. */
    fun saveHere(from: PendingPoint, type: AlertType, limit: Int?) = inOrder {
        val point = from.toAlert(0, type, limit)
        val result = store(from, point)
        announce(result, type, show = result != AddResult.SAVED)
        if (result == AddResult.SAVED) offerUndo(SavedPoint(from, point))
    }

    fun classify(from: PendingPoint, meters: Int, type: AlertType, limit: Int?) = inOrder {
        announce(store(from, from.toAlert(meters, type, limit)), type, show = true)
    }

    /** O lugar volta a ser um pendente, para escolher outro tipo ou descartar. */
    fun undo(saved: SavedPoint) {
        undoable.value = null
        inOrder {
            // Nesta ordem, uma falha no meio não perde o lugar.
            val kept = pending.add(saved.from)
            if (!kept || !repository.removePersonal(saved.point)) toast(context.getString(R.string.undo_failed))
        }
    }

    /** O pendente só sai da lista se o ponto ficou guardado, ou já existia. */
    private suspend fun store(from: PendingPoint, point: AlertPoint): AddResult =
        repository.addPersonal(point).also { if (it != AddResult.FAILED) pending.remove(from) }

    private fun announce(result: AddResult, type: AlertType, show: Boolean) {
        val text = when (result) {
            AddResult.SAVED -> R.string.add_saved
            AddResult.DUPLICATE -> R.string.add_exists
            AddResult.FAILED -> R.string.add_failed
        }
        val message = context.getString(text, type.label)
        if (show) toast(message)
        // Falado também: com capacete ou celular no suporte, o aviso no rodapé passa batido.
        speaker.announce(message)
    }

    private fun offerUndo(point: SavedPoint) {
        undoable.value = point
        scope.launch {
            delay(UNDO_MS)
            undoable.compareAndSet(point, null)
        }
    }

    private fun inOrder(block: suspend () -> Unit) {
        scope.launch { order.withLock { block() } }
    }

    private companion object {
        const val UNDO_MS = 8_000L
    }
}

private fun PendingPoint.toAlert(meters: Int, type: AlertType, limit: Int?): AlertPoint {
    // Seis casas, como no arquivo: assim o ponto exportado e reimportado é o mesmo.
    fun rounded(degrees: Double) = (degrees * 1e6).roundToLong() / 1e6
    val (latitude, longitude) = moved(meters)
    return AlertPoint(rounded(latitude), rounded(longitude), type, limit)
}
