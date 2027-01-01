package io.github.linuxelitebr.alertaradar

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linuxelitebr.alertaradar.core.rain.Place
import io.github.linuxelitebr.alertaradar.core.rain.RainAnswer
import io.github.linuxelitebr.alertaradar.core.rain.RainHour
import io.github.linuxelitebr.alertaradar.core.rain.RainSeries
import io.github.linuxelitebr.alertaradar.core.rain.RainSource
import io.github.linuxelitebr.alertaradar.rain.OpenMeteo
import io.github.linuxelitebr.alertaradar.rain.RainWatch
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Sem rede: a previsão vem de uma fonte de mentira. */
@RunWith(AndroidJUnit4::class)
class RainTest {
    private val phone = Phone()

    @Volatile private var asked = 0

    @Before fun setUp() {
        phone.turnOn()
        answerWith { places ->
            val hour = System.currentTimeMillis() / HOUR_MS * HOUR_MS
            RainAnswer.Forecast(places.map { RainSeries(listOf(RainHour(hour, 20), RainHour(hour + HOUR_MS, 20))) })
        }
    }

    @After fun tearDown() {
        phone.turnOff()
        onMain { RainWatch.source = OpenMeteo() }
    }

    private fun onMain(action: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(action)

    private fun answerWith(source: RainSource) = onMain {
        RainWatch.source = RainSource {
            asked++
            source.ask(it)
        }
    }

    private fun turnRain(on: Boolean) =
        onMain { Settings.get(phone.context).update { it.copy(rainChance = on) } }

    @Test
    fun desligadaNaoConsultaNada() {
        phone.startAlerts()
        Thread.sleep(12_000)
        assertEquals(0, asked)
        assertNull(RainWatch.view.value)
    }

    @Test
    fun mostraAChanceNoPainelEParaAoDesligar() {
        turnRain(true)
        phone.startAlerts()
        phone.waitForText(phone.context.getString(R.string.rain_now_later, 20, 20))
        assertEquals(1, asked)
        turnRain(false)
        phone.waitFor("previsão sumir") { RainWatch.view.value == null }
    }

    @Test
    fun comAConsultaPresaORadarAvisaDoMesmoJeito() {
        answerWith { awaitCancellation() }
        turnRain(true)
        phone.at(kmh = 70, latitude = -23.009)
        phone.startAlerts()
        phone.waitFor("consulta") { asked == 1 }
        val seen = phone.drive(from = -23.008, to = -23.002, kmh = 70)
        assertTrue("$seen", seen.any { (_, state) -> state.ahead.firstOrNull()?.announced == true })
        phone.stopAlerts()
        assertNull(RainWatch.view.value)
    }

    @Test
    fun aChuvaSomePertoDeUmRadar() {
        turnRain(true)
        phone.at(kmh = 40, latitude = -23.009)
        phone.startAlerts()
        val text = phone.context.getString(R.string.rain_now_later, 20, 20)
        phone.waitForText(text)
        phone.at(kmh = 40, latitude = -23.001)
        phone.waitForText(phone.context.getString(R.string.within_limit))
        assertFalse(phone.shows(text))
    }

    @Test
    fun semRedeEUmaRespostaENaoUmaFalha() = runBlocking {
        assertEquals(RainAnswer.NoAnswer, OpenMeteo("https://localhost:1").ask(listOf(Place(-22.0, -46.0))))
    }

    @Test
    fun oPedidoLevaAPosicaoComDuasCasas() {
        val path = OpenMeteo.path(listOf(Place(-22.123456, -46.0), Place(-22.5, -46.987654)))
        assertTrue(path, "?latitude=-22.12,-22.50&longitude=-46.00,-46.99&" in path)
    }

    @Test
    fun leUmLugarOuVarios() {
        val one = """{"latitude":-22.0,"hourly":{"time":[7200,10800],"precipitation_probability":[35,null]}}"""
        val series = OpenMeteo.parse(one).single()
        assertNull("o valor das 2h vale de 1h às 2h", series.at(0))
        assertEquals(35, series.at(HOUR_MS))
        assertNull("valor ausente", series.at(2 * HOUR_MS))
        assertEquals(listOf(35, 35), OpenMeteo.parse("[$one,$one]").map { it.at(HOUR_MS) })
    }

    /** Resposta do serviço em 1º de janeiro de 2027, consultada às 15h26 de Greenwich. */
    @Test
    fun leUmaRespostaReal() {
        val first = 1_798_815_600L
        val percents = listOf(0, 2, 5, 6, 3, 0, 0, 15, 37, 49, 42, 26, 16)
        val json = """{"latitude":-22.952549,"longitude":-43.215027,"generationtime_ms":0.05424022674560547,
            "utc_offset_seconds":0,"timezone":"GMT","timezone_abbreviation":"GMT","elevation":5.0,
            "hourly_units":{"time":"unixtime","precipitation_probability":"%"},
            "hourly":{"time":${List(13) { first + it * 3_600 }},"precipitation_probability":$percents}}"""
        val asked = (first + 26 * 60) * 1_000
        val series = OpenMeteo.parse(json).single()
        assertEquals("a hora em curso termina às 16h", 2, series.at(asked))
        assertEquals(5, series.at(asked + HOUR_MS))
        assertEquals(49, series.at(asked + 8 * HOUR_MS))
        assertEquals("a última hora prevista", 16, series.at(asked + 11 * HOUR_MS))
        assertNull(series.at(asked + 12 * HOUR_MS))
    }

    private companion object {
        const val HOUR_MS = 3_600_000L
    }
}
