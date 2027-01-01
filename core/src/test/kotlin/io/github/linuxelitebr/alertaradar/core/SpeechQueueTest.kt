package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechQueueTest {
    private val queue = SpeechQueue()

    private fun radar(at: Double, limit: Int?) =
        Geo.move(-22.7, -43.8, 0.0, at).let { AlertPoint(it.first, it.second, AlertType.FIXED_CAMERA, limit) }

    /** A 90 km/h, 500 m são 20 s. */
    private fun ahead(at: Double, limit: Int?) = Speech.of(AlertEvent.Approaching(radar(at, limit), 500.0, false), 25.0)
    private fun slowDown(at: Double, limit: Int?) = Speech.of(AlertEvent.SlowDown(radar(at, limit), 150.0), 25.0)

    @Test
    fun `fala um aviso por vez na ordem em que chegaram`() {
        assertTrue(queue.add(ahead(0.0, 60), 0))
        assertEquals("Radar fixo a 500 metros. Limite 60.", queue.next(0)?.text)
        assertFalse(queue.add(ahead(200.0, 80), 1_000))
        assertEquals("Radar fixo a 500 metros. Limite 80.", queue.next(4_500)?.text)
        assertNull(queue.next(9_000))
    }

    @Test
    fun `aviso que esperou demais sai sem a distancia`() {
        queue.add(ahead(0.0, 60), 0)
        assertEquals("Radar fixo à frente. Limite 60.", queue.next(7_000)?.text)
    }

    @Test
    fun `aviso de radar que ja passou nao sai`() {
        queue.add(ahead(0.0, 60), 0)
        assertNull(queue.next(18_500))
    }

    @Test
    fun `aviso em cima da hora sai sempre`() {
        queue.add(Speech.of(AlertEvent.Another(radar(0.0, 60), 30.0, false), 30.0), 0)
        assertEquals("Outro radar à frente.", queue.next(0)?.text)
    }

    @Test
    fun `perda do gps espera a fala do radar e nao se perde`() {
        queue.add(ahead(0.0, 60), 0)
        queue.next(0)
        queue.add(Speech.status("Sem sinal de GPS."), 500)
        assertEquals("Sem sinal de GPS.", queue.next(8_500)?.text)
    }

    @Test
    fun `perda do gps cortada por um reduza sai depois`() {
        queue.add(Speech.status("Sem sinal de GPS."), 0)
        queue.next(0)
        assertTrue(queue.add(slowDown(0.0, 60), 1_000))
        assertEquals("Reduza! Limite 60.", queue.next(1_000)?.text)
        assertEquals("Sem sinal de GPS.", queue.next(3_000)?.text)
    }

    @Test
    fun `fala sem radar velha nao sai`() {
        queue.add(Speech("Sinal de GPS recuperado"), 0)
        assertNull(queue.next(6_500))
    }

    @Test
    fun `reduza corta a fala do mesmo radar e ela nao volta`() {
        queue.add(ahead(0.0, 60), 0)
        queue.next(0)
        assertTrue(queue.add(slowDown(20.0, 60), 1_500))
        assertEquals("Reduza! Limite 60.", queue.next(1_500)?.text)
        assertNull(queue.next(4_000))
    }

    @Test
    fun `reduza dispensa a fala do mesmo radar que ainda esperava`() {
        queue.add(ahead(0.0, 60), 0)
        queue.next(0)
        queue.add(ahead(300.0, 40), 1_000)
        queue.add(slowDown(300.0, 40), 2_000)
        assertEquals("Reduza! Limite 40.", queue.next(2_000)?.text)
        assertEquals("Radar fixo à frente. Limite 60.", queue.next(4_500)?.text)
        assertNull(queue.next(8_000))
    }

    @Test
    fun `fala cortada pelo reduza de outro radar volta depois`() {
        queue.add(ahead(400.0, 80), 0)
        queue.next(0)
        assertTrue(queue.add(slowDown(0.0, 60), 1_000))
        assertEquals("Reduza! Limite 60.", queue.next(1_000)?.text)
        assertEquals("Radar fixo à frente. Limite 80.", queue.next(3_500)?.text)
    }

    @Test
    fun `fala cortada no fim nao se repete`() {
        queue.add(ahead(400.0, 80), 0)
        queue.next(0)
        assertTrue(queue.add(slowDown(0.0, 60), 4_500))
        queue.next(4_500)
        assertNull(queue.next(7_000))
    }

    @Test
    fun `qualquer aviso corta a fala de fundo e ela nao volta`() {
        for (warning in listOf(ahead(0.0, 60), slowDown(0.0, 60), Speech("Sem sinal de GPS"))) {
            assertTrue(queue.add(Speech("Chuva provável", background = true), 0))
            queue.next(0)
            assertTrue(queue.add(warning, 1_000))
            assertEquals(warning.text, queue.next(1_000)?.text)
            assertNull(queue.next(3_000))
        }
    }

    @Test
    fun `um reduza nao corta outro`() {
        queue.add(slowDown(0.0, 60), 0)
        queue.next(0)
        assertFalse(queue.add(slowDown(300.0, 40), 1_000))
        assertEquals("Reduza! Limite 40.", queue.next(2_500)?.text)
    }

    @Test
    fun `conferir o limite na placa nunca se perde`() {
        val late = "Radar fixo à frente. Confira o limite na placa."
        // Cortada no fim da frase, por um radar colado ou distante.
        for (at in listOf(50.0, 400.0)) {
            queue.clear()
            queue.add(ahead(at, null), 0)
            queue.next(0)
            assertTrue(queue.add(slowDown(0.0, 60), 4_500))
            queue.next(4_500)
            assertEquals("$at", late, queue.next(7_000)?.text)
        }
        // Ainda na fila quando chega o "Reduza" do vizinho.
        queue.clear()
        queue.add(ahead(400.0, 80), 0)
        queue.next(0)
        queue.add(ahead(50.0, null), 1_000)
        queue.add(slowDown(0.0, 60), 5_000)
        queue.next(5_000)
        assertEquals(late, queue.next(7_500)?.text)
        val another = AlertEvent.Another(radar(0.0, null), 60.0, false)
        assertEquals("Outro radar à frente. Confira o limite na placa.", Phrases.of(another))
    }
}
