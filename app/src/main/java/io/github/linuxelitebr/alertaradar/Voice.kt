package io.github.linuxelitebr.alertaradar

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings.Secure
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale
import android.speech.tts.Voice as InstalledVoice

enum class VoiceStatus { LOADING, READY, MISSING }

/**
 * Conversa com o sintetizador, que é outro app e pode cair, travar ou congelar.
 *
 * As chamadas a ele ficam presas enquanto ele estiver congelado. Por isso saem de uma thread só delas:
 * o GPS, os bipes e o painel seguem na principal. Use esta classe somente na thread principal.
 */
class Voice(private val context: Context, private val attributes: AudioAttributes, private val listener: Listener) {
    /** Chamado na thread principal. O número é o que foi passado a [speak]. */
    interface Listener {
        /** A conexão terminou, com voz ou sem. */
        fun onConnected()
        fun onStarted(id: Int)
        fun onDone(id: Int)
        fun onFailed(id: Int)
    }

    val status = MutableStateFlow(VoiceStatus.LOADING)

    /** Vozes em português do Brasil já instaladas, que funcionam sem internet. */
    val installed = MutableStateFlow(emptyList<String>())

    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("voz").apply { start() }
    private val worker = Handler(thread.looper)

    /** Chamadas ainda sem resposta, e a hora da última que respondeu. */
    private var calls = 0
    private var progressAt = 0L
    private var frozen = false
    private var connecting = true
    private var lastConnection = 0L

    /** A fala que ainda interessa. Uma presa por muito tempo não pode sair depois, com a distância errada. */
    @Volatile private var wanted = NONE

    @Volatile private var closed = false

    // Só na thread da voz.
    private lateinit var tts: TextToSpeech
    private var appliedVoice: String? = null

    init {
        connect()
    }

    /** O sintetizador não responde há tempo demais. Pedir mais coisas só as acumularia. */
    private val stuck get() = calls > 0 && SystemClock.elapsedRealtime() - progressAt >= WAIT_MS

    /** Vale esperar: a conexão acabou de começar. */
    val isStarting get() = connecting && SystemClock.elapsedRealtime() - lastConnection < WAIT_MS

    /** Devolve false se não há como falar agora. */
    fun speak(id: Int, text: String): Boolean {
        if (connecting || status.value != VoiceStatus.READY || stuck) return false
        wanted = id
        call {
            if (wanted != id) return@call
            applyStyle()
            val accepted = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id.toString()) == TextToSpeech.SUCCESS
            if (wanted != id) tts.stop()
            if (!accepted) main.post { listener.onFailed(id) }
        }
        return true
    }

    fun stop() {
        wanted = NONE
        if (!connecting && !stuck) call { tts.stop() }
    }

    /** Depois de uma falha. Devolve true se começou uma conexão nova, que termina em [Listener.onConnected]. */
    fun recover(): Boolean {
        if (stuck) {
            frozen = true
            status.value = VoiceStatus.MISSING
            return false
        }
        if (connecting) {
            if (!isStarting) status.value = VoiceStatus.MISSING
            return false
        }
        if (SystemClock.elapsedRealtime() - lastConnection < RECONNECT_INTERVAL_MS) return false
        // Sem voz, o aviso na tela fica até ela voltar.
        if (status.value == VoiceStatus.READY) status.value = VoiceStatus.LOADING
        connecting = true
        call { tts.shutdown() }
        connect()
        return true
    }

    fun close() {
        closed = true
        wanted = NONE
        // Encerrar antes da resposta deixaria a conexão presa na memória; aí quem encerra é configure().
        if (!connecting) worker.post(::shutdown)
    }

    private fun call(action: () -> Unit) {
        if (calls++ == 0) progressAt = SystemClock.elapsedRealtime()
        worker.post {
            action()
            main.post {
                calls--
                progressAt = SystemClock.elapsedRealtime()
                if (frozen && calls == 0) {
                    frozen = false
                    status.value = VoiceStatus.READY
                }
            }
        }
    }

    private fun connect() {
        lastConnection = SystemClock.elapsedRealtime()
        call { tts = TextToSpeech(context) { result -> main.post { call { configure(result) } } } }
    }

    private fun shutdown() {
        tts.shutdown()
        thread.quitSafely()
    }

    private fun configure(result: Int) {
        if (closed) {
            shutdown()
            return
        }
        val available = result == TextToSpeech.SUCCESS && tts.setLanguage(BRAZILIAN) >= TextToSpeech.LANG_AVAILABLE
        val names = if (available) installedVoices().map { it.name } else null
        if (available) {
            appliedVoice = null
            tts.setAudioAttributes(attributes)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) = tell(id, listener::onStarted)
                override fun onDone(id: String) = tell(id, listener::onDone)

                @Suppress("OVERRIDE_DEPRECATION")
                override fun onError(id: String) = tell(id, listener::onFailed)
                override fun onError(id: String, errorCode: Int) = tell(id, listener::onFailed)
            })
        }
        main.post {
            connecting = false
            if (closed) {
                worker.post(::shutdown)
                return@post
            }
            if (names != null) installed.value = names
            status.value = if (available) VoiceStatus.READY else VoiceStatus.MISSING
            listener.onConnected()
        }
    }

    private fun tell(id: String, event: (Int) -> Unit) {
        main.post { if (!closed) event(id.toInt()) }
    }

    private fun installedVoices(): List<InstalledVoice> = try {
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
        tts.setSpeechRate(systemSpeech(Secure.TTS_DEFAULT_RATE) * settings.speechStyle.rate)
        tts.setPitch(systemSpeech(Secure.TTS_DEFAULT_PITCH) * settings.speechStyle.pitch)
        if (settings.voice == appliedVoice) return
        appliedVoice = settings.voice
        val chosen = settings.voice?.let { name -> installedVoices().find { it.name == name } }
        // Voz removida do aparelho: volta à padrão.
        if (chosen == null || tts.setVoice(chosen) != TextToSpeech.SUCCESS) tts.setLanguage(BRAZILIAN)
    }

    /** Ajuste feito nas configurações de fala do Android, em que 100 é o normal. */
    private fun systemSpeech(name: String) = Secure.getInt(context.contentResolver, name, 100) / 100f

    companion object {
        internal const val RECONNECT_INTERVAL_MS = 30_000L

        /** Quanto esperar por uma resposta. Dá folga para carregar a voz na primeira fala. */
        const val WAIT_MS = 4_000L
        private const val NONE = -1
        private val BRAZILIAN = Locale.forLanguageTag("pt-BR")

        // Há sintetizadores que usam códigos de duas letras e outros, de três.
        private val PORTUGUESE = setOf("pt", "por")
        private val BRAZIL = setOf("BR", "BRA")
    }
}
