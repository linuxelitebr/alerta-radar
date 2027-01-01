package io.github.linuxelitebr.alertaradar.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** Som composto: notas em sequência, cada uma com uma ou mais frequências (Hz) ao mesmo tempo. Nota vazia é silêncio. */
class Sound(val notes: List<List<Int>>, val noteMs: Int, val volume: Double, val rich: Boolean = false) {
    val durationMs get() = notes.size * noteMs

    /** Amostras em PCM de 16 bits, mono. O pico fica sempre em [volume], sem distorcer. */
    fun render(sampleRate: Int): ShortArray {
        val noteSamples = sampleRate * noteMs / 1000
        val fade = sampleRate / 200
        // Os harmônicos espalham o som por frequências que o ruído do veículo não cobre.
        val harmonics = if (rich) RICH else PURE
        val raw = DoubleArray(noteSamples * notes.size) { i ->
            val n = i % noteSamples
            val envelope = min(1.0, min(n, noteSamples - n) / fade.toDouble())
            envelope * notes[i / noteSamples].sumOf { frequency ->
                harmonics.withIndex().sumOf { (h, gain) -> gain * sin(2 * PI * frequency * (h + 1) * n / sampleRate) }
            }
        }
        val peak = raw.maxOfOrNull(::abs)?.takeIf { it > 0 } ?: 1.0
        return ShortArray(raw.size) { (raw[it] / peak * volume * Short.MAX_VALUE).toInt().toShort() }
    }

    private companion object {
        val PURE = listOf(1.0)
        val RICH = listOf(1.0, 0.6, 0.35, 0.2)
    }
}

object Tones {
    private val SIREN = listOf(listOf(1480, 1865), listOf(1976, 2489))
    val NORMAL = Sound(listOf(listOf(880), listOf(1175)), 110, 0.8)
    val ARRIVAL = Sound(listOf(listOf(1175)), 110, 0.8)
    val URGENT =
        Sound(listOf(listOf(1400, 1760), listOf(), listOf(1400, 1760), listOf(), listOf(1400, 1760)), 110, 0.95, rich = true)

    /** Confirmam o toque no "+". Descem, ou ficam no grave, para não lembrar um aviso de radar. */
    val MARKED = Sound(listOf(listOf(1568), listOf(1047)), 80, 0.8)
    val NOT_MARKED = Sound(listOf(listOf(330), listOf(), listOf(330)), 120, 0.9, rich = true)

    class Pulse(val sound: Sound, val intervalMs: Long)

    /** Dentro do limite: o ritmo diz que o radar está perto, sem alarmar. */
    val CALM = listOf(1_400L, 1_100L, 850L, 650L).map { Pulse(Sound(listOf(listOf(784, 988)), 90, 0.45), it) }

    /** Sem limite na base: o ritmo de [CALM], mas forte, para se ouvir na moto. */
    val CHECK = CALM.map { Pulse(Sound(listOf(listOf(784, 988)), 90, 0.85, rich = true), it.intervalMs) }

    /** Acima do limite, uma por etapa de [AlertEngine.PROXIMITY_STAGES]: da nota isolada à sirene de dois tons. */
    val ALARM = listOf(
        Pulse(Sound(listOf(listOf(784, 988)), 100, 0.6), 1_300),
        Pulse(Sound(listOf(listOf(880, 1109), listOf(1047, 1319)), 90, 0.7, rich = true), 800),
        Pulse(Sound(listOf(listOf(988, 1245), listOf(1245, 1568), listOf(1568, 1976)), 75, 0.85, rich = true), 480),
        Pulse(Sound(SIREN + SIREN, 65, 0.95, rich = true), 300),
    )
}
