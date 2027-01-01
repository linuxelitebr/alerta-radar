package io.github.linuxelitebr.alertaradar

import android.content.Context
import android.os.SystemClock
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.Marking
import io.github.linuxelitebr.alertaradar.core.PendingPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

/** O que o "+" grava: na hora, com o carro parado, ou para classificar depois, com ele andando. */
class PointMarker(
    private val context: Context,
    private val speaker: AlertSpeaker,
    private val scope: CoroutineScope,
    private val toast: (String) -> Unit,
) {
    private val repository = AlertRepository.get(context)
    private val pending = PendingPoints.get(context)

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
        scope.launch { if (!pending.add(point)) toast(context.getString(R.string.mark_failed)) }
    }

    /** O carro saiu antes de o usuário escolher o tipo. */
    fun keep(point: PendingPoint) {
        scope.launch {
            val saved = pending.add(point)
            speaker.confirmMark(saved)
            if (!saved) toast(context.getString(R.string.mark_failed))
        }
    }

    fun discard(point: PendingPoint) {
        scope.launch { pending.remove(point) }
    }

    /** O pendente só sai da lista se o ponto ficou guardado, ou já existia. */
    fun classify(from: PendingPoint, meters: Int, type: AlertType, limit: Int?) {
        // Seis casas, como no arquivo: assim o ponto exportado e reimportado é o mesmo.
        fun rounded(degrees: Double) = (degrees * 1e6).roundToLong() / 1e6
        val (latitude, longitude) = from.moved(meters)
        val point = AlertPoint(rounded(latitude), rounded(longitude), type, limit)
        scope.launch {
            val result = repository.addPersonal(point)
            if (result != AddResult.FAILED) pending.remove(from)
            val text = when (result) {
                AddResult.SAVED -> R.string.add_saved
                AddResult.DUPLICATE -> R.string.add_exists
                AddResult.FAILED -> R.string.add_failed
            }
            val message = context.getString(text, type.label)
            toast(message)
            // Falado também: com capacete ou celular no suporte, o aviso no rodapé passa batido.
            speaker.announce(message)
        }
    }
}
