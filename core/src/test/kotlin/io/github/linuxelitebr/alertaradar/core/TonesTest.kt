package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TonesTest {
    private val all = Tones.PULSES.map { it.sound } + listOf(Tones.NORMAL, Tones.ARRIVAL, Tones.URGENT)

    @Test
    fun `o som usa o volume pedido sem estourar`() {
        for (sound in all) {
            val pcm = sound.render(44_100)
            assertEquals(sound.durationMs * 44.1, pcm.size.toDouble(), sound.notes.size.toDouble())
            assertEquals(sound.volume * Short.MAX_VALUE, pcm.maxOf { abs(it.toInt()) }.toDouble(), 2.0)
        }
    }

    @Test
    fun `cada etapa cabe no intervalo e apressa a anterior`() {
        assertEquals(AlertEngine.PROXIMITY_STAGES, Tones.PULSES.size)
        assertTrue(Tones.PULSES.all { it.sound.durationMs < it.intervalMs })
        assertTrue(Tones.PULSES.zipWithNext().all { (a, b) -> b.intervalMs < a.intervalMs && b.sound.volume > a.sound.volume })
    }
}
