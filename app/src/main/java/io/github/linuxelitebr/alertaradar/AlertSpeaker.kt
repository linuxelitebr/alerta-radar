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
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

enum class VoiceStatus { LOADING, READY, MISSING }

/**
 * Toca o bipe e depois a fala, um aviso por vez, abaixando o som de outros apps.
 * O bipe não depende da síntese de voz. Use somente na thread principal.
 */
class AlertSpeaker(context: Context) {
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

    private val queue = ArrayDeque<Item>()
    private var current: Item? = null
    private var utterance = 0
    private var pending: Runnable? = null
    private var closed = false
    val voice = MutableStateFlow(VoiceStatus.LOADING)

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        handler.post { if (!closed) configureVoice(status) }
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

    private fun next() {
        pending?.let(handler::removeCallbacks)
        val now = SystemClock.elapsedRealtime()
        // Aviso velho diz uma distância que já não vale.
        while (queue.isNotEmpty() && now - queue.first().createdAt > MAX_WAIT_MS) queue.removeFirst()
        val item = queue.removeFirstOrNull()
        current = item
        utterance++
        if (item == null) {
            audioManager.abandonAudioFocusRequest(focus)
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
        // A espera também protege a fila de um sintetizador que não responde.
        schedule(if (started) SPEECH_TIMEOUT_MS else 0, ::next)
    }

    private fun finished(id: String) {
        handler.post { if (!closed && id == utterance.toString()) next() }
    }

    fun close() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        audioManager.abandonAudioFocusRequest(focus)
        tts.shutdown()
        normalBeep.release()
        arrivalBeep.release()
        urgentBeep.release()
    }

    /** Sequência de tons de 110 ms gerada em memória; frequência 0 é silêncio. */
    private inner class Beep(frequencies: List<Int>) {
        val durationMs = frequencies.size * TONE_MS + 60L
        private val track: AudioTrack

        init {
            val toneSamples = SAMPLE_RATE * TONE_MS / 1000
            val fade = SAMPLE_RATE / 200
            val pcm = ShortArray(toneSamples * frequencies.size) { i ->
                val n = i % toneSamples
                val envelope = min(1.0, min(n, toneSamples - n) / fade.toDouble())
                (sin(2 * PI * frequencies[i / toneSamples] * n / SAMPLE_RATE) * envelope * 0.8 * Short.MAX_VALUE)
                    .toInt().toShort()
            }
            track = AudioTrack.Builder()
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
        }

        fun play() {
            if (track.state != AudioTrack.STATE_INITIALIZED) return
            track.stop()
            track.reloadStaticData()
            track.play()
        }

        fun release() = track.release()
    }

    private companion object {
        const val SAMPLE_RATE = 44_100
        const val TONE_MS = 110
        const val MAX_WAIT_MS = 6_000L
        const val SPEECH_TIMEOUT_MS = 8_000L
    }
}
