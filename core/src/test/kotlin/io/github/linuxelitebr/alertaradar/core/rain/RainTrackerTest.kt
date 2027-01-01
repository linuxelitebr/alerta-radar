package io.github.linuxelitebr.alertaradar.core.rain

import io.github.linuxelitebr.alertaradar.core.Geo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RainTrackerTest {
    private val tracker = RainTracker()

    /** O relógio do dia começa às 10h de um dia qualquer, e o outro, em zero. */
    private val morning = 1_800_000_000_000L / HOUR * HOUR
    private val start = Place(-22.0, -46.0)

    private fun time(now: Long) = morning + now

    /** Uma série com a mesma chance em todas as horas, ou uma chance para cada. */
    private fun series(vararg percents: Int) = RainSeries(
        List(12) { RainHour(morning + it * HOUR, percents.getOrElse(it) { percents.last() }) },
    )

    private fun answer(now: Long, vararg series: RainSeries) =
        tracker.answered(RainAnswer.Forecast(series.toList()), now, time(now))

    /** Anda para o norte de [from] a [to], em minutos, com uma posição por segundo. */
    private fun drive(from: Int, to: Int, kmh: Int) {
        for (now in from * MINUTE..to * MINUTE step 1_000) tracker.moved(north(now, kmh), now)
    }

    private fun north(now: Long, kmh: Int) =
        Geo.move(start.latitude, start.longitude, 0.0, kmh / 3.6 * now / 1_000).let { Place(it.first, it.second) }

    @Test
    fun `sem posicao nao consulta`() {
        assertNull(tracker.request(0))
        tracker.moved(start, 0)
        assertNull("posição velha", tracker.request(3 * MINUTE))
        assertEquals(listOf(start), tracker.request(1_000))
    }

    @Test
    fun `consulta a cada 15 minutos`() {
        drive(0, 1, 0)
        answer(MINUTE, series(10))
        drive(1, 6, 0)
        assertNotNull("ainda sem caminho, volta em 5 minutos uma vez", tracker.request(6 * MINUTE))
        answer(6 * MINUTE, series(10))
        drive(6, 20, 0)
        assertNull(tracker.request(20 * MINUTE))
        drive(20, 21, 0)
        assertNotNull(tracker.request(21 * MINUTE))
    }

    @Test
    fun `sem resposta tenta de novo cada vez mais devagar`() {
        var now = 0L
        for (wait in listOf(1, 2, 5, 5)) {
            tracker.moved(start, now)
            assertNotNull(tracker.request(now))
            tracker.answered(RainAnswer.NoAnswer, now, time(now))
            val next = now + wait * MINUTE
            tracker.moved(start, next - 1)
            assertNull(tracker.request(next - 1))
            now = next
        }
    }

    @Test
    fun `recusado espera o proximo periodo`() {
        tracker.moved(start, 0)
        tracker.answered(RainAnswer.Refused, 0, time(0))
        tracker.moved(start, 14 * MINUTE)
        assertNull(tracker.request(14 * MINUTE))
        tracker.moved(start, 15 * MINUTE)
        assertNotNull(tracker.request(15 * MINUTE))
    }

    @Test
    fun `na estrada consulta tambem onde o carro vai estar`() {
        drive(0, 8, 90)
        val now = 8 * MINUTE
        val places = tracker.request(now)!!
        assertEquals(3, places.size)
        for ((place, minutes) in places.zip(RainTracker.MINUTES)) {
            val expected = north(now + minutes * MINUTE, 90)
            assertTrue(Geo.distance(expected.latitude, expected.longitude, place.latitude, place.longitude) < 200)
        }
    }

    @Test
    fun `na cidade consulta um lugar so`() {
        drive(0, 8, 15)
        assertEquals(1, tracker.request(8 * MINUTE)!!.size)
    }

    @Test
    fun `depois de uma parada longa o caminho antigo nao vale`() {
        drive(0, 8, 90)
        val stopped = north(8 * MINUTE, 90)
        for (now in 8 * MINUTE..30 * MINUTE step 1_000) tracker.moved(stopped, now)
        assertEquals(1, tracker.request(30 * MINUTE)!!.size)
        // Um túnel comprido, sem posições.
        tracker.moved(stopped, 60 * MINUTE)
        assertEquals(1, tracker.request(60 * MINUTE)!!.size)
    }

    @Test
    fun `mostra a chance de agora e a maior da proxima hora`() {
        answer(0, series(20), series(70), series(50))
        assertEquals(RainView(20, 70, moving = true, askedAt = time(0)), tracker.view(time(0)))
    }

    @Test
    fun `parado usa as horas seguintes do mesmo lugar`() {
        answer(40 * MINUTE, series(20, 80))
        assertEquals(RainView(20, 80, moving = false, askedAt = time(40 * MINUTE)), tracker.view(time(40 * MINUTE)))
    }

    @Test
    fun `sem sinal mostra a previsao antiga com a hora dela`() {
        assertNull("nada antes da primeira resposta", tracker.view(time(0)))
        answer(0, series(20, 30, 40, 50))
        tracker.answered(RainAnswer.NoAnswer, 15 * MINUTE, time(15 * MINUTE))
        assertEquals(RainView(40, 50, askedAt = time(0)), tracker.view(time(150 * MINUTE)))
        assertEquals("acabaram as horas previstas", RainView(null), tracker.view(time(13 * HOUR)))
    }

    @Test
    fun `sem nenhuma previsao diz que esta tentando`() {
        tracker.answered(RainAnswer.NoAnswer, 0, time(0))
        assertEquals(RainView(null), tracker.view(time(0)))
    }

    @Test
    fun `ao reiniciar a previsao anterior so aparece se a consulta falhar`() {
        val again = RainTracker(RainForecast(listOf(series(35)), time(0)))
        assertNull(again.view(time(MINUTE)))
        again.answered(RainAnswer.NoAnswer, 0, time(MINUTE))
        assertEquals(RainView(35, 35, askedAt = time(0)), again.view(time(MINUTE)))
        assertNull("previsão antiga não fala", again.toSay(0))
    }

    @Test
    fun `resposta sem a hora atual conta como falha`() {
        tracker.moved(start, 0)
        answer(0, RainSeries(emptyList()))
        assertEquals(RainView(null), tracker.view(time(0)))
        assertNull(tracker.forecast)
    }

    @Test
    fun `avisa uma vez da chuva a frente`() {
        answer(0, series(20), series(70), series(90))
        assertEquals(RainWarning(30, moving = true), tracker.toSay(0))
        tracker.started(0)
        tracker.said()
        assertNull(tracker.toSay(MINUTE))
        answer(15 * MINUTE, series(70), series(90), series(90))
        assertNull("a mesma chuva", tracker.toSay(15 * MINUTE))
        answer(30 * MINUTE, series(50), series(50), series(50))
        answer(45 * MINUTE, series(70), series(70), series(70))
        assertNull("só oscilou", tracker.toSay(45 * MINUTE))
        answer(60 * MINUTE, series(10), series(20), series(30))
        answer(75 * MINUTE, series(10), series(20), series(80))
        assertEquals(RainWarning(60, moving = true), tracker.toSay(75 * MINUTE))
    }

    @Test
    fun `aviso cortado tenta de novo e depois desiste`() {
        answer(0, series(80))
        repeat(3) { attempt ->
            val now = attempt * 20_000L
            assertEquals(RainWarning(0, moving = false), tracker.toSay(now))
            tracker.started(now)
            assertNull("logo em seguida não", tracker.toSay(now + 1_000))
        }
        assertNull(tracker.toSay(MINUTE))
    }

    @Test
    fun `aviso que esperou demais nao sai`() {
        answer(0, series(80))
        assertNotNull(tracker.toSay(9 * MINUTE))
        assertNull(tracker.toSay(11 * MINUTE))
    }

    @Test
    fun `previsao nova sem chuva desfaz o aviso que esperava`() {
        answer(0, series(80))
        answer(5 * MINUTE, series(10))
        assertNull(tracker.toSay(5 * MINUTE))
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
    }
}
