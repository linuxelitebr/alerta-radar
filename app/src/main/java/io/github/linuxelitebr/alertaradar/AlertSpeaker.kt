package io.github.linuxelitebr.alertaradar

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import io.github.linuxelitebr.alertaradar.core.Proximity
import io.github.linuxelitebr.alertaradar.core.Sound
import io.github.linuxelitebr.alertaradar.core.Speech
import io.github.linuxelitebr.alertaradar.core.SpeechQueue
import io.github.linuxelitebr.alertaradar.core.Tones
import kotlinx.coroutines.flow.StateFlow

/**
 * Toca o bipe e depois a fala, um aviso por vez, abaixando o som de outros apps.
 * O bipe não depende da síntese de voz. Use somente na thread principal.
 *
 * Tela e serviço dividem a mesma instância: cada um chama [acquire] uma vez e [release] ao terminar.
 */
class AlertSpeaker private constructor(context: Context) : Voice.Listener {
    private val handler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()
    private val normalBeep = Beep(Tones.NORMAL)
    private val arrivalBeep = Beep(Tones.ARRIVAL)
    private val urgentBeep = Beep(Tones.URGENT)
    private val markedBeep = Beep(Tones.MARKED)
    private val notMarkedBeep = Beep(Tones.NOT_MARKED)
    private val calmBeeps = Tones.CALM.map { Beep(it.sound) }
    private val checkBeep = Beep(Tones.CHECK.first().sound)
    private val alarmBeeps = Tones.ALARM.map { Beep(it.sound) }

    private val queue = SpeechQueue()
    private var utterance = 0
    private var pending: Runnable? = null
    private var waitingVoice: Speech? = null

    /** O que fazer quando a fala de [announceIfFree] chegar ao fim. */
    private var onSaid: (() -> Unit)? = null
    private var closed = false
    private var pulse: Proximity? = null
    private var pulseUpdatedAt = 0L
    private var nextPulse: Runnable? = null
    private val engine = Voice(context, attributes, this)
    val voice: StateFlow<VoiceStatus> = engine.status
    val voices: StateFlow<List<String>> = engine.installed

    override fun onConnected() {
        // Aviso que ficou esperando a voz voltar.
        waitingVoice?.takeIf { it === queue.speaking }?.let(::speak)
        waitingVoice = null
    }

    // O sintetizador às vezes responde sobre uma fala que já foi cortada.
    override fun onStarted(id: Int) {
        if (id == utterance) schedule(SPEECH_TIMEOUT_MS, ::next)
    }

    override fun onDone(id: Int) {
        if (id != utterance) return
        onSaid?.invoke()
        next()
    }

    override fun onFailed(id: Int) {
        if (id == utterance) retry()
    }

    /** Resposta ao toque no "+". Fora da fila: não pode atrasar nem cortar um aviso de radar. */
    fun confirmMark(saved: Boolean) {
        if (!closed) (if (saved) markedBeep else notMarkedBeep).play()
    }

    /** Interrompe o que estiver tocando, para comparar vozes sem esperar. */
    fun preview(text: String) {
        if (closed) return
        queue.clear()
        engine.stop()
        queue.add(Speech(text), SystemClock.elapsedRealtime())
        next()
    }

    fun announce(text: String) = announce(Speech(text))

    fun announce(speech: Speech) {
        if (closed || !queue.add(speech, SystemClock.elapsedRealtime())) return
        if (queue.speaking != null) engine.stop()
        next()
    }

    /**
     * Fala sem bipe, para não parecer um radar, e só se não houver mais nada a tocar. Qualquer aviso a corta.
     * Devolve false se não começou. [onSaid] só é chamado se a fala chegar ao fim.
     */
    fun announceIfFree(text: String, onSaid: () -> Unit): Boolean {
        if (closed || queue.speaking != null || pulse != null || voice.value != VoiceStatus.READY) return false
        announce(Speech(text, background = true))
        this.onSaid = onSaid
        return true
    }

    /**
     * Bipes repetidos conforme a proximidade, ou silêncio com null.
     * Precisa ser renovado a cada posição: sem notícia do GPS, os bipes param sozinhos.
     */
    fun setPulse(new: Proximity?) {
        if (closed) return
        pulseUpdatedAt = SystemClock.elapsedRealtime()
        if (new == pulse) return
        pulse = new
        nextPulse?.let(handler::removeCallbacks)
        if (new == null) {
            releaseFocusIfIdle()
        } else {
            audioManager.requestAudioFocus(focus)
            // Os bipes esperam a fala terminar, e uma fala que não é de radar não pode calá-los.
            if (queue.speaking?.background == true) {
                engine.stop()
                next()
            }
            tickPulse()
        }
    }

    private fun tickPulse() {
        val (stage, alarm, unknownLimit) = pulse ?: return
        if (SystemClock.elapsedRealtime() - pulseUpdatedAt > PULSE_TIMEOUT_MS) {
            setPulse(null)
            return
        }
        // A fala tem prioridade; os bipes voltam quando ela termina.
        if (queue.speaking == null) {
            val beep = if (unknownLimit) checkBeep else (if (alarm) alarmBeeps else calmBeeps)[stage - 1]
            beep.play()
        }
        val interval = (if (alarm) Tones.ALARM else Tones.CALM)[stage - 1].intervalMs
        nextPulse = Runnable(::tickPulse).also { handler.postDelayed(it, interval) }
    }

    private fun releaseFocusIfIdle() {
        if (queue.speaking == null && pulse == null) audioManager.abandonAudioFocusRequest(focus)
    }

    private fun next() {
        pending?.let(handler::removeCallbacks)
        onSaid = null
        val item = queue.next(SystemClock.elapsedRealtime())
        utterance++
        if (item == null) {
            releaseFocusIfIdle()
            return
        }
        // Se o foco for negado (ligação em curso, por exemplo), ainda vale tentar tocar.
        audioManager.requestAudioFocus(focus)
        if (item.background) {
            speak(item)
            return
        }
        val beep = when {
            item.text == null -> arrivalBeep
            item.urgent -> urgentBeep
            else -> normalBeep
        }
        beep.play()
        schedule(beep.durationMs) { speak(item) }
    }

    /** Só existe um próximo passo por vez; agendar outro descarta o anterior. */
    private fun schedule(delayMs: Long, step: () -> Unit) {
        pending?.let(handler::removeCallbacks)
        pending = Runnable(step).also { handler.postDelayed(it, delayMs) }
    }

    private fun speak(item: Speech) {
        val text = item.text ?: return schedule(0, ::next)
        // Outra tentativa da mesma fala não pode ser confundida com a anterior. Travado, o sintetizador nunca começa.
        if (engine.speak(++utterance, text)) schedule(Voice.WAIT_MS, ::retry) else retry()
    }

    /** A voz pode ter faltado só por um momento, como numa atualização do sintetizador: reconecta e repete a fala. */
    private fun retry() {
        // Uma fala que não é de radar não pode gastar a reconexão, que só se repete depois de um tempo.
        if (queue.speaking?.background == true) {
            engine.stop()
            next()
            return
        }
        if (engine.isStarting || engine.recover()) {
            waitingVoice = queue.speaking
            schedule(Voice.WAIT_MS, ::next)
        } else {
            engine.stop()
            schedule(0, ::next)
        }
    }

    fun release() {
        if (--users > 0) return
        shared = null
        close()
    }

    private fun close() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        audioManager.abandonAudioFocusRequest(focus)
        engine.close()
        normalBeep.release()
        arrivalBeep.release()
        urgentBeep.release()
        markedBeep.release()
        notMarkedBeep.release()
        checkBeep.release()
        (calmBeeps + alarmBeeps).forEach { it.release() }
    }

    private inner class Beep(sound: Sound) {
        val durationMs = sound.durationMs + 60L
        private val track: AudioTrack?

        init {
            val pcm = sound.render(SAMPLE_RATE)
            track = try {
                build(pcm)
            } catch (e: RuntimeException) {
                // Sem saída de áudio livre no aparelho: a fala ainda funciona.
                Log.w("AlertaRadar", "Bipe indisponível", e)
                null
            }
        }

        private fun build(pcm: ShortArray): AudioTrack {
            val track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            track.write(pcm, 0, pcm.size)
            return track
        }

        fun play() {
            if (track == null || track.state != AudioTrack.STATE_INITIALIZED) return
            track.stop()
            track.reloadStaticData()
            track.play()
        }

        fun release() {
            track?.release()
        }
    }

    companion object {
        private var shared: AlertSpeaker? = null
        private var users = 0

        fun acquire(context: Context): AlertSpeaker {
            users++
            return shared ?: AlertSpeaker(context.applicationContext).also { shared = it }
        }

        private const val SAMPLE_RATE = 44_100
        private const val PULSE_TIMEOUT_MS = 3_000L
        private const val SPEECH_TIMEOUT_MS = 8_000L
    }
}
