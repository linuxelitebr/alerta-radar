package io.github.linuxelitebr.alertaradar

import android.content.Context
import io.github.linuxelitebr.alertaradar.core.AlertEngine
import io.github.linuxelitebr.alertaradar.core.Proximity
import io.github.linuxelitebr.alertaradar.core.Speech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** "Testar som e voz": a fala e, com bipes progressivos, uma aproximação dentro do limite e outra acima dele. */
class BeepDemo(private val context: Context, private val speaker: AlertSpeaker, private val scope: CoroutineScope) {
    private var job: Job? = null

    fun play(progressive: Boolean) {
        job?.cancel()
        speaker.preview(context.getString(R.string.test_phrase))
        if (progressive) job = scope.launch { approach() }
    }

    private suspend fun approach() {
        delay(4_000)
        try {
            for (alarm in listOf(false, true)) {
                if (alarm) {
                    speaker.setPulse(null)
                    speaker.announce(Speech(context.getString(R.string.test_reduce), urgent = true))
                    delay(3_000)
                }
                for (stage in 1..AlertEngine.PROXIMITY_STAGES) {
                    if (Monitor.state.value.running) return
                    speaker.setPulse(Proximity(stage, alarm))
                    delay(1_800)
                }
            }
        } finally {
            if (!Monitor.state.value.running) speaker.setPulse(null)
        }
    }
}
