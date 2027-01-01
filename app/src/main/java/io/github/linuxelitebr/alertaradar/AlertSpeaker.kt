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
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import io.github.linuxelitebr.alertaradar.core.Proximity
import io.github.linuxelitebr.alertaradar.core.Sound
import io.github.linuxelitebr.alertaradar.core.Speech
import io.github.linuxelitebr.alertaradar.core.SpeechQueue
import io.github.linuxelitebr.alertaradar.core.Tones
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale
import android.provider.Settings.Secure as SystemSettings

enum class VoiceStatus { LOADING, READY, MISSING }

/**
 * Toca o bipe e depois a fala, um aviso por vez, abaixando o som de outros apps.
 * O bipe não depende da síntese de voz. Use somente na thread principal.
 *
 * Tela e serviço dividem a mesma instância: cada um chama [acquire] uma vez e [release] ao terminar.
 */
class AlertSpeaker private constructor(private val context: Context) {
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
    val voice = MutableStateFlow(VoiceStatus.LOADING)

    /** Vozes em português do Brasil já instaladas, que funcionam sem internet. */
    val voices = MutableStateFlow(emptyList<String>())
    private var appliedVoice: String? = null

    private var tts: TextToSpeech = connect()
    private var lastConnection = SystemClock.elapsedRealtime()

    private fun connect(): TextToSpeech = TextToSpeech(context) { status ->
        // Encerrar antes deste ponto deixaria a conexão presa na memória; por isso close() espera por aqui.
        handler.post { if (closed) tts.shutdown() else configureVoice(status) }
    }

    /** O sintetizador é outro app e pode cair ou ser atualizado no meio da viagem. */
    private fun reconnect(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastConnection < RECONNECT_INTERVAL_MS) return false
        lastConnection = now
        voice.value = VoiceStatus.LOADING
        tts.shutdown()
        tts = connect()
        return true
    }

    private fun configureVoice(status: Int) {
        val available = status == TextToSpeech.SUCCESS &&
            tts.setLanguage(BRAZILIAN) >= TextToSpeech.LANG_AVAILABLE
        if (available) {
            appliedVoice = null
            voices.value = installedVoices().map { it.name }
            tts.setAudioAttributes(attributes)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) = Unit
                override fun onDone(id: String) = finished(id)

                @Suppress("OVERRIDE_DEPRECATION")
                override fun onError(id: String) = finished(id)
                override fun onError(id: String, errorCode: Int) = finished(id)
            })
        }
        voice.value = if (available) VoiceStatus.READY else VoiceStatus.MISSING
        // Aviso que ficou esperando a voz voltar.
        waitingVoice?.takeIf { it === queue.speaking }?.let(::speak)
        waitingVoice = null
    }

    private fun installedVoices(): List<Voice> = try {
        tts.voices.orEmpty().filter {
            it.locale.language in PORTUGUESE && it.locale.country in BRAZIL && !it.isNetworkConnectionRequired &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() &&
                // No sintetizador do Google, é só outro nome para a voz padrão.
                !it.name.endsWith("-language")
        }.sortedBy { it.name }
    } catch (e: RuntimeException) {
        // Alguns sintetizadores falham ao listar as vozes; a padrão continua valendo.
        Log.w("AlertaRadar", "Vozes indisponíveis", e)
        emptyList()
    }

    private fun applyStyle() {
        val settings = Settings.get(context).current.value
        tts.setSpeechRate(systemSpeech(SystemSettings.TTS_DEFAULT_RATE) * settings.speechStyle.rate)
        tts.setPitch(systemSpeech(SystemSettings.TTS_DEFAULT_PITCH) * settings.speechStyle.pitch)
        if (settings.voice == appliedVoice) return
        appliedVoice = settings.voice
        val chosen = settings.voice?.let { name -> installedVoices().find { it.name == name } }
        // Voz removida do aparelho: volta à padrão.
        if (chosen == null || tts.setVoice(chosen) != TextToSpeech.SUCCESS) tts.setLanguage(BRAZILIAN)
    }

    /** Ajuste feito nas configurações de fala do Android, em que 100 é o normal. */
    private fun systemSpeech(name: String) = SystemSettings.getInt(context.contentResolver, name, 100) / 100f

    /** Resposta ao toque no "+". Fora da fila: não pode atrasar nem cortar um aviso de radar. */
    fun confirmMark(saved: Boolean) {
        if (!closed) (if (saved) markedBeep else notMarkedBeep).play()
    }

    /** Interrompe o que estiver tocando, para comparar vozes sem esperar. */
    fun preview(text: String) {
        if (closed) return
        queue.clear()
        tts.stop()
        queue.add(Speech(text), SystemClock.elapsedRealtime())
        next()
    }

    fun announce(text: String) = announce(Speech(text))

    fun announce(speech: Speech) {
        if (closed || !queue.add(speech, SystemClock.elapsedRealtime())) return
        if (queue.speaking != null) tts.stop()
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
                tts.stop()
                next()
            }
            tickPulse()
        }
    }

    private fun tickPulse() {
        val (stage, alarm) = pulse ?: return
        if (SystemClock.elapsedRealtime() - pulseUpdatedAt > PULSE_TIMEOUT_MS) {
            setPulse(null)
            return
        }
        // A fala tem prioridade; os bipes voltam quando ela termina.
        if (queue.speaking == null) (if (alarm) alarmBeeps else calmBeeps)[stage - 1].play()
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
        val id = utterance.toString()
        if (item.text != null && voice.value == VoiceStatus.READY) applyStyle()
        val started = item.text != null && voice.value == VoiceStatus.READY &&
            tts.speak(item.text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS
        // Reconectar leva segundos sem voz: só vale a pena por um aviso de radar.
        if (item.text != null && !item.background && voice.value == VoiceStatus.READY && !started && reconnect()) {
            waitingVoice = item
            schedule(RECONNECT_WAIT_MS, ::next)
            return
        }
        // A espera também protege a fila de um sintetizador que não responde.
        schedule(if (started) SPEECH_TIMEOUT_MS else 0, ::next)
    }

    private fun finished(id: String) {
        handler.post {
            if (closed || id != utterance.toString()) return@post
            onSaid?.invoke()
            next()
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
        if (voice.value != VoiceStatus.LOADING) tts.shutdown()
        normalBeep.release()
        arrivalBeep.release()
        urgentBeep.release()
        markedBeep.release()
        notMarkedBeep.release()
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

        private val BRAZILIAN = Locale.forLanguageTag("pt-BR")

        // Há sintetizadores que usam códigos de duas letras e outros, de três.
        private val PORTUGUESE = setOf("pt", "por")
        private val BRAZIL = setOf("BR", "BRA")
        private const val SAMPLE_RATE = 44_100
        private const val PULSE_TIMEOUT_MS = 3_000L
        private const val RECONNECT_INTERVAL_MS = 30_000L
        private const val RECONNECT_WAIT_MS = 4_000L
        private const val SPEECH_TIMEOUT_MS = 8_000L
    }
}
