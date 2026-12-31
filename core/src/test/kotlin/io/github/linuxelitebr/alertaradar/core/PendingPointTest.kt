package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingPointTest {
    private val point = PendingPoint(-22.5, -46.0, 90.0, 1_000_000)

    /** O mesmo rumo, [meters] adiante e [ms] depois. */
    private fun later(ms: Long, meters: Int) = point.moved(meters).let { (latitude, longitude) ->
        PendingPoint(latitude, longitude, 90.0, point.markedAt + ms)
    }

    private fun fix(accuracy: Double) = Fix(-22.5, -46.0, 10.0, 90.0, accuracy)

    @Test
    fun `o ajuste anda pela linha do rumo, para trás e para a frente`() {
        for (bearing in listOf(0.0, 45.0, 90.0, 200.0, 359.0)) {
            val (latitude, longitude) = point.copy(bearing = bearing).moved(-50)
            assertEquals(50.0, Geo.distance(-22.5, -46.0, latitude, longitude), 0.01)
            // De lá até o toque, o rumo é o do carro.
            assertEquals(0.0, Geo.angleDifference(bearing, Geo.bearing(latitude, longitude, -22.5, -46.0)), 0.01)
        }
        val (_, ahead) = point.moved(30)
        assertTrue(ahead > -46.0)
        assertEquals(-22.5 to -46.0, point.moved(0))
    }

    @Test
    fun `sem rumo, o ajuste não desloca`() = assertEquals(-22.5 to -46.0, point.copy(bearing = null).moved(-50))

    @Test
    fun `só vale posição precisa e recente`() {
        assertTrue(Marking.isUsable(fix(5.0), ageMs = 900))
        assertTrue(Marking.isUsable(fix(30.0), ageMs = 3_000))
        assertFalse(Marking.isUsable(fix(31.0), ageMs = 0))
        assertFalse(Marking.isUsable(fix(5.0), ageMs = 3_001))
        assertFalse("sem informar a precisão", Marking.isUsable(fix(0.0), ageMs = 0))
    }

    @Test
    fun `toques seguidos são o mesmo ponto`() {
        assertTrue(Marking.isRepeat(later(ms = 1_000, meters = 28), listOf(point)))
        assertTrue(Marking.isRepeat(later(ms = 3_000, meters = 83), listOf(point)))
        assertTrue("parado no mesmo lugar", Marking.isRepeat(later(ms = 60_000, meters = 10), listOf(point)))
    }

    @Test
    fun `duas lombadas próximas são dois pontos`() {
        assertFalse(Marking.isRepeat(later(ms = 5_000, meters = 40), listOf(point)))
        assertFalse(Marking.isRepeat(point, emptyList()))
    }

    @Test
    fun `relógio atrasado ou salto do GPS não faz perder o ponto`() {
        assertFalse(Marking.isRepeat(later(ms = -5_000, meters = 40), listOf(point)))
        assertFalse(Marking.isRepeat(later(ms = 2_000, meters = 5_000), listOf(point)))
    }

    @Test
    fun `gravar e ler devolve os mesmos pontos`() {
        val points = listOf(point, point.copy(latitude = -22.123456789, bearing = null))
        assertEquals(points, PendingFormat.parse(PendingFormat.format(points)))
        assertEquals(emptyList<PendingPoint>(), PendingFormat.parse(""))
    }

    @Test
    fun `uma linha danificada não leva as outras`() {
        val text = "lixo\n1,2\n5,-46.0,-95.0,\n5,NaN,-22.0,\n" + PendingFormat.format(listOf(point)) + "17000,-46.0"
        assertEquals(listOf(point), PendingFormat.parse(text))
    }
}
