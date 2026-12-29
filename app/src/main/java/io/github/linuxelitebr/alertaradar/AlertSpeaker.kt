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
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

enum class VoiceStatus { LOADING, READY, MISSING }

/**
 * Toca o bipe e depois a fala, um aviso por vez, abaixando o som de outros apps.
 * O bipe não depende da síntese de voz. Use somente na thread principal.
 *
 * Tela e serviço dividem a mesma instância: cada um chama [acquire] uma vez e [release] ao terminar.
 */
class AlertSpeaker private constructor(private val context: Context) {
    private class Item(val text: String?, val urgent: Boolean) {
        val createdAt = SystemClock.elapsedRealtime()
    }

    private val handler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()
    private val normalBeep = Beep(listOf(880, 1175))
    private val arrivalBeep = Beep(listOf(1175))
    private val urgentBeep = Beep(listOf(1400, 0, 1400, 0, 1400))
    private val pulseBeeps = PULSES.map { Beep(listOf(it.first), toneMs = 70, volume = 0.6) }

    private val queue = ArrayDeque<Item>()
    private var current: Item? = null
    private var utterance = 0
    private var pending: Runnable? = null
    private var waitingVoice: Item? = null
    private var closed = false
    private var pulse: Int? = null
    private var pulseUpdatedAt = 0L
    private var nextPulse: Runnable? = null
    val voice = MutableStateFlow(VoiceStatus.LOADING)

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
            tts.setLanguage(Locale.forLanguageTag("pt-BR")) >= TextToSpeech.LANG_AVAILABLE
        if (available) {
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
        waitingVoice?.takeIf { it === current }?.let(::speak)
        waitingVoice = null
    }

    /** Com [text] null, toca só um bipe curto. */
    fun announce(text: String?, urgent: Boolean = false) {
        if (closed) return
        if (urgent) {
            queue.addFirst(Item(text, true))
            if (current?.urgent == false) {
                tts.stop()
                next()
            }
        } else {
            queue.addLast(Item(text, false))
        }
        if (current == null) next()
    }

    /**
     * Bipes repetidos na etapa [stage] (1 é a mais lenta), ou silêncio com null.
     * Precisa ser renovado a cada posição: sem notícia do GPS, os bipes param sozinhos.
     */
    fun setPulse(stage: Int?) {
        if (closed) return
        pulseUpdatedAt = SystemClock.elapsedRealtime()
        if (stage == pulse) return
        pulse = stage
        nextPulse?.let(handler::removeCallbacks)
        if (stage == null) {
            releaseFocusIfIdle()
        } else {
            audioManager.requestAudioFocus(focus)
            tickPulse()
        }
    }

    private fun tickPulse() {
        val stage = pulse ?: return
        if (SystemClock.elapsedRealtime() - pulseUpdatedAt > PULSE_TIMEOUT_MS) {
            setPulse(null)
            return
        }
        // A fala tem prioridade; os bipes voltam quando ela termina.
        if (current == null) pulseBeeps[stage - 1].play()
        nextPulse = Runnable(::tickPulse).also { handler.postDelayed(it, PULSES[stage - 1].second) }
    }

    private fun releaseFocusIfIdle() {
        if (current == null && pulse == null) audioManager.abandonAudioFocusRequest(focus)
    }

    private fun next() {
        pending?.let(handler::removeCallbacks)
        val now = SystemClock.elapsedRealtime()
        // Aviso velho diz uma distância que já não vale.
        while (queue.isNotEmpty() && now - queue.first().createdAt > MAX_WAIT_MS) queue.removeFirst()
        val item = queue.removeFirstOrNull()
        current = item
        utterance++
        if (item == null) {
            releaseFocusIfIdle()
            return
        }
        // Se o foco for negado (ligação em curso, por exemplo), ainda vale tentar tocar.
        audioManager.requestAudioFocus(focus)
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

    private fun speak(item: Item) {
        val id = utterance.toString()
        val started = item.text != null && voice.value == VoiceStatus.READY &&
            tts.speak(item.text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS
        if (item.text != null && voice.value == VoiceStatus.READY && !started && reconnect()) {
            waitingVoice = item
            schedule(RECONNECT_WAIT_MS, ::next)
            return
        }
        // A espera também protege a fila de um sintetizador que não responde.
        schedule(if (started) SPEECH_TIMEOUT_MS else 0, ::next)
    }

    private fun finished(id: String) {
        handler.post { if (!closed && id == utterance.toString()) next() }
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
        pulseBeeps.forEach { it.release() }
    }

    /** Sequência de tons gerada em memória; frequência 0 é silêncio. */
    private inner class Beep(frequencies: List<Int>, toneMs: Int = 110, volume: Double = 0.8) {
        val durationMs = frequencies.size * toneMs + 60L
        private val track: AudioTrack?

        init {
            val toneSamples = SAMPLE_RATE * toneMs / 1000
            val fade = SAMPLE_RATE / 200
            val pcm = ShortArray(toneSamples * frequencies.size) { i ->
                val n = i % toneSamples
                val envelope = min(1.0, min(n, toneSamples - n) / fade.toDouble())
                (sin(2 * PI * frequencies[i / toneSamples] * n / SAMPLE_RATE) * envelope * volume * Short.MAX_VALUE)
                    .toInt().toShort()
            }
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

        /** Frequência em Hz e intervalo em ms de cada etapa. */
        private val PULSES = listOf(700 to 1_400L, 900 to 850L, 1150 to 480L, 1450 to 230L)
        private const val MAX_WAIT_MS = 6_000L
        private const val RECONNECT_INTERVAL_MS = 30_000L
        private const val RECONNECT_WAIT_MS = 4_000L
        private const val SPEECH_TIMEOUT_MS = 8_000L
    }
}
