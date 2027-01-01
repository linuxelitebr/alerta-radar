package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsLossTest {
    private val loss = GpsLoss(0)

    private fun spoken(seconds: IntRange) = seconds.filter { loss.isDue(it * 1_000L) }

    @Test
    fun `fala depois de 15 s e repete a cada 5 min`() {
        loss.onUsable(0)
        assertEquals(listOf(16, 316, 616), spoken(1..900))
    }

    @Test
    fun `o primeiro sinal tem um minuto`() = assertEquals(listOf(61, 361), spoken(1..400))

    @Test
    fun `tunel curto nao fala nada`() {
        loss.onUsable(0)
        assertEquals(emptyList<Int>(), spoken(1..14))
        loss.onUsable(14_500)
        assertFalse(loss.recovered())
        assertEquals(emptyList<Int>(), spoken(15..29))
    }

    @Test
    fun `gps desligado fala na hora uma vez so`() {
        loss.onUsable(0)
        assertTrue(loss.isDue(1_000, certain = true))
        assertFalse(loss.isDue(1_500, certain = true))
        assertFalse(loss.isDue(20_000))
    }

    @Test
    fun `a volta e dita uma vez e a perda seguinte conta do zero`() {
        loss.onUsable(0)
        spoken(1..20)
        loss.onUsable(30_000)
        assertTrue(loss.recovered())
        assertFalse(loss.recovered())
        assertEquals(listOf(46), spoken(31..60))
    }
}
