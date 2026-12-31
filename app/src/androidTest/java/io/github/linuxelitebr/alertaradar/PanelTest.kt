package io.github.linuxelitebr.alertaradar

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linuxelitebr.alertaradar.core.AlertType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PanelTest {
    private val phone = Phone()
    private val points get() = AlertRepository.get(phone.context).data.value!!.personal

    @Before fun setUp() = phone.turnOn()

    @After fun tearDown() = phone.turnOff()

    @Test
    fun marcaUmaLombadaComOVeiculoParado() {
        phone.at(kmh = 0, latitude = -22.4)
        phone.startAlerts()
        phone.waitFor("posição para marcar") { Monitor.state.value.stoppedAt?.latitude == -22.4 }
        phone.waitForButton(R.string.add_point).click()
        phone.waitForText(AlertType.SPEED_BUMP.label).click()
        val save = phone.waitForText(phone.context.getString(R.string.save))
        assertTrue("salvou sem confirmar", points.none { it.type == AlertType.SPEED_BUMP })
        save.click()
        phone.waitFor("ponto salvo") { points.any { it.type == AlertType.SPEED_BUMP && it.latitude == -22.4 } }
    }

    @Test
    fun emMovimentoOBotaoDeMarcarContinuaLaMasNaoMarca() {
        phone.at(kmh = 40)
        phone.startAlerts()
        phone.waitFor("velocidade") { Monitor.state.value.speedKmh == 40 }
        val before = points.size
        phone.waitForButton(R.string.add_point).click()
        Thread.sleep(1_000)
        assertNull(Monitor.state.value.stoppedAt)
        assertEquals(before, points.size)
        phone.waitForButton(R.string.stop)
    }

    @Test
    fun oSegundoRadarDaSequenciaContinuaAtivo() {
        phone.at(kmh = 70, latitude = -23.105)
        phone.startAlerts()
        val seen = phone.drive(from = -23.104, to = -23.0985, kmh = 70)
        val between = seen.filter { (latitude, _) -> latitude in -23.0997..-23.0995 }
        assertTrue("$seen", between.isNotEmpty())
        for ((latitude, state) in between) {
            val next = state.ahead.first()
            assertEquals("em $latitude", -23.09946, next.point.latitude, 1e-9)
            assertTrue("sem aviso em $latitude", next.announced)
            assertEquals("sem alerta de excesso em $latitude", next.point, state.overLimit)
        }
        assertTrue(seen.last().second.ahead.isEmpty())
    }

    @Test
    fun avisaNaTelaEnquantoEstaSemGps() {
        val message = phone.context.getString(R.string.searching_gps)
        phone.startAlerts()
        phone.loseSignal()
        phone.waitForText(message)
        phone.restoreSignal()
        phone.waitFor("aviso sumir") { !phone.shows(message) }
    }

    @Test
    fun soParaComToqueLongo() {
        phone.startAlerts()
        val stop = phone.waitForButton(R.string.stop).visibleCenter
        phone.shell("input swipe ${stop.x} ${stop.y} ${stop.x} ${stop.y} 300")
        Thread.sleep(1_500)
        assertTrue(Monitor.state.value.running)
        phone.shell("input swipe ${stop.x} ${stop.y} ${stop.x} ${stop.y} 3000")
        phone.waitFor("alertas parados") { !Monitor.state.value.running }
    }

    @Test
    fun oBotaoRapidoLigaComUmToqueEDesligaComDois() {
        val tile = "${phone.context.packageName}/${StartTile::class.java.name}"
        phone.shell("cmd statusbar add-tile $tile")
        try {
            Thread.sleep(2_000)
            phone.shell("cmd statusbar click-tile $tile")
            phone.waitFor("alertas ligados") { Monitor.state.value.running }
            phone.waitForButton(R.string.stop)
            phone.shell("cmd statusbar expand-settings")
            Thread.sleep(2_000)
            phone.shell("cmd statusbar click-tile $tile")
            Thread.sleep(1_500)
            assertTrue("um toque só não pode desligar", Monitor.state.value.running)
            phone.shell("cmd statusbar click-tile $tile")
            phone.waitFor("alertas parados") { !Monitor.state.value.running }
        } finally {
            phone.shell("cmd statusbar remove-tile $tile")
            phone.shell("cmd statusbar collapse")
        }
    }
}
