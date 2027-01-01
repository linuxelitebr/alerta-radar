package io.github.linuxelitebr.alertaradar

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linuxelitebr.alertaradar.core.rain.Place
import io.github.linuxelitebr.alertaradar.core.rain.RainAnswer
import io.github.linuxelitebr.alertaradar.core.rain.RainChance
import io.github.linuxelitebr.alertaradar.core.rain.RainHour
import io.github.linuxelitebr.alertaradar.core.rain.RainSeries
import io.github.linuxelitebr.alertaradar.core.rain.RainSource
import io.github.linuxelitebr.alertaradar.core.rain.RainTracker
import io.github.linuxelitebr.alertaradar.core.rain.RainView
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
            RainAnswer.Forecast(places.map { RainSeries(List(2) { RainHour(hour + it * HOUR_MS, listOf(20, 20, 20)) }) })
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
    fun comAConsultaPresaORadarAvisaDoMesmoJeito() = radarWarnsWith { awaitCancellation() }

    @Test
    fun comErroNaConsultaORadarAvisaDoMesmoJeito() = radarWarnsWith { error("falha de teste") }

    private fun radarWarnsWith(source: RainSource) {
        answerWith(source)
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
        val one = """{"hourly":{"time":[7200,10800],"precipitation_probability":[35,null]}}"""
        val series = OpenMeteo.parse(one).single()
        assertNull("o valor das 2h vale de 1h às 2h", series.at(0))
        assertEquals(35, series.at(HOUR_MS)?.percent)
        assertNull("valor ausente", series.at(2 * HOUR_MS))
        assertEquals(listOf(35, 35), OpenMeteo.parse("[$one,$one]").map { it.at(HOUR_MS)?.percent })
    }

    @Test
    fun semOsCentrosPedeAPrevisaoPadrao() {
        val places = listOf(Place(-22.0, -46.0))
        assertTrue("&models=ncep_gfs_seamless,dwd_icon_seamless,ecmwf_ifs" in OpenMeteo.path(places))
        assertFalse("models" in OpenMeteo.path(places, models = null))
    }

    /** Resposta do serviço em 1º de janeiro de 2027, consultada às 15h38 de Greenwich: só o centro americano previa chuva. */
    @Test
    fun leUmaRespostaRealDosTresCentros() {
        val first = 1_798_815_600L
        val json = """{"latitude":-22.902695,"longitude":-43.242188,"utc_offset_seconds":0,"timezone":"GMT",
            "hourly_units":{"time":"unixtime","precipitation_probability_ncep_gfs_seamless":"%"},
            "hourly":{"time":${List(12) { first + it * 3_600 }},
            "precipitation_probability_ncep_gfs_seamless":[0,25,60,87,98,100,100,94,85,77,74,73],
            "precipitation_probability_dwd_icon_seamless":[15,15,15,25,18,20,5,5,5,10,8,18],
            "precipitation_probability_ecmwf_ifs":[0,2,5,6,3,0,0,15,37,49,42,26]}}"""
        val asked = (first + 38 * 60) * 1_000
        val series = OpenMeteo.parse(json).single()
        assertEquals("a hora em curso termina às 16h", RainChance(15, votes = 0, of = 3), series.at(asked))
        assertEquals(RainChance(15, votes = 1, of = 3), series.at(asked + HOUR_MS))
        assertEquals(RainChance(49, votes = 1, of = 3), series.at(asked + 8 * HOUR_MS))
        assertNull(series.at(asked + 11 * HOUR_MS))

        val tracker = RainTracker()
        tracker.answered(RainAnswer.Forecast(listOf(series)), 0, asked)
        assertEquals(RainView(15, 15, askedAt = asked, votes = 1, of = 3), tracker.view(asked))
        assertNull("um centro só não fala", tracker.toSay(0))
    }

    /** Um centro fora do ar some da resposta ou vem sem valores. */
    @Test
    fun semUmDosCentrosUsaOsOutros() {
        val json = """{"hourly":{"time":[7200],"precipitation_probability_a":[80],
            "precipitation_probability_b":[null],"precipitation_probability_c":[30]}}"""
        assertEquals(RainChance(30, votes = 1, of = 2), OpenMeteo.parse(json).single().at(HOUR_MS))
    }

    private companion object {
        const val HOUR_MS = 3_600_000L
    }
}
