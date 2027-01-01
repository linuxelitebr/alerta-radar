package io.github.linuxelitebr.alertaradar.rain

import android.content.Context
import android.os.SystemClock
import io.github.linuxelitebr.alertaradar.AlertSpeaker
import io.github.linuxelitebr.alertaradar.R
import io.github.linuxelitebr.alertaradar.core.Fix
import io.github.linuxelitebr.alertaradar.core.rain.Place
import io.github.linuxelitebr.alertaradar.core.rain.RainForecast
import io.github.linuxelitebr.alertaradar.core.rain.RainSource
import io.github.linuxelitebr.alertaradar.core.rain.RainTracker
import io.github.linuxelitebr.alertaradar.core.rain.RainView
import io.github.linuxelitebr.alertaradar.core.rain.RainWarning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Consulta a chuva enquanto os alertas estão ligados. Os radares não esperam por nada daqui:
 * a rede fica em outra thread, e a fala só sai com a voz livre e é cortada por qualquer aviso.
 * Use na thread principal.
 */
class RainWatch(private val context: Context, scope: CoroutineScope, private val speaker: AlertSpeaker) {
    private val tracker = RainTracker(last)
    private val job = scope.launch {
        while (isActive) {
            tracker.request(SystemClock.elapsedRealtime())?.let { places ->
                val answer = source.ask(places)
                tracker.answered(answer, SystemClock.elapsedRealtime(), System.currentTimeMillis())
                tracker.forecast?.let { last = it }
            }
            shown.value = tracker.view(System.currentTimeMillis())
            delay(TICK_MS)
        }
    }

    /** [calm]: nenhum radar sendo avisado agora. */
    fun onFix(fix: Fix, calm: Boolean) {
        val now = SystemClock.elapsedRealtime()
        tracker.moved(Place(fix.latitude, fix.longitude), now)
        if (!calm) return
        val warning = tracker.toSay(now) ?: return
        if (speaker.announceIfFree(phrase(warning), tracker::said)) tracker.started(now)
    }

    private fun phrase(warning: RainWarning) = context.getString(
        when {
            warning.minutes == 0 -> R.string.spoken_rain_here
            warning.moving && warning.minutes <= 30 -> R.string.spoken_rain_ahead_half
            warning.moving -> R.string.spoken_rain_ahead_hour
            warning.minutes <= 30 -> R.string.spoken_rain_half
            else -> R.string.spoken_rain_hour
        },
    )

    fun stop() {
        job.cancel()
        shown.value = null
    }

    companion object {
        private const val TICK_MS = 10_000L

        /** Trocar de serviço de clima é trocar esta linha; os testes também passam por aqui. */
        var source: RainSource = OpenMeteo()

        /** Sobrevive a parar e iniciar de novo, mas não ao fim do app. Não traz nenhuma posição. */
        private var last: RainForecast? = null
        private val shown = MutableStateFlow<RainView?>(null)

        /** null com a função desligada ou antes da primeira resposta. */
        val view: StateFlow<RainView?> = shown.asStateFlow()
    }
}
