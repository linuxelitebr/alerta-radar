package io.github.linuxelitebr.alertaradar

import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.Geo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class PanelTest {
    private val phone = Phone()
    private val points get() = AlertRepository.get(phone.context).data.value!!.personal
    private val pending get() = PendingPoints.get(phone.context).points.value

    private fun text(id: Int) = phone.context.getString(id)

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
    fun emMovimentoMarcaSemSairDoPainelEClassificaParado() {
        phone.at(kmh = 40, latitude = -22.41)
        phone.startAlerts()
        phone.waitFor("velocidade") { Monitor.state.value.speedKmh == 40 }
        val before = points.size
        phone.waitForButton(R.string.add_point).click()
        phone.waitFor("ponto pendente") { pending.size == 1 }
        // O segundo toque, de quem ficou em dúvida, não cria outro.
        phone.waitForButton(R.string.add_point).click()
        Thread.sleep(1_000)
        assertEquals(1, pending.size)
        assertEquals("só avisa depois de classificado", before, points.size)
        phone.waitForButton(R.string.stop)
        assertFalse(phone.shows(text(R.string.pending_title)))

        phone.at(kmh = 0, latitude = -22.42)
        phone.waitForText(text(R.string.pending_title)).click()
        phone.waitForText(text(R.string.pending_help))
        phone.tapFirstPending()
        phone.waitForText(AlertType.SPEED_BUMP.label).click()
        val before10 = phone.context.getString(R.string.step_before, 10)
        repeat(2) { phone.waitForText(before10).click() }
        phone.waitForText(phone.context.getString(R.string.adjust_before, 20))
        phone.waitForText(text(R.string.save)).click()
        // Rumo norte: 20 m antes fica ao sul.
        val expected = -22.41 - 20 / Geo.METERS_PER_DEGREE
        phone.waitFor("ponto salvo") {
            points.any { it.type == AlertType.SPEED_BUMP && abs(it.latitude - expected) < 1e-5 }
        }
        phone.waitFor("nada pendente") { pending.isEmpty() }
        phone.waitForButton(R.string.stop)
    }

    @Test
    fun comGpsRuimNaoMarca() {
        phone.at(kmh = 40, accuracy = 60f, latitude = -22.43)
        phone.startAlerts()
        phone.waitFor("velocidade") { Monitor.state.value.speedKmh == 40 }
        phone.waitForButton(R.string.add_point).click()
        Thread.sleep(1_500)
        assertTrue("$pending", pending.isEmpty())
    }

    @Test
    fun seOCarroSaiAntesDaEscolhaOPontoFicaPendente() {
        phone.at(kmh = 0, latitude = -22.44)
        phone.startAlerts()
        phone.waitFor("posição para marcar") { Monitor.state.value.stoppedAt?.latitude == -22.44 }
        phone.waitForButton(R.string.add_point).click()
        phone.waitForText(AlertType.SPEED_BUMP.label)
        phone.at(kmh = 40, latitude = -22.45)
        phone.waitForButton(R.string.stop)
        phone.waitFor("ponto pendente") { pending.singleOrNull()?.latitude == -22.44 }
    }

    @Test
    fun aoEncerrarATelaInicialLembraEDaParaDescartar() {
        phone.at(kmh = 40, latitude = -22.46)
        phone.startAlerts()
        phone.waitFor("velocidade") { Monitor.state.value.speedKmh == 40 }
        phone.waitForButton(R.string.add_point).click()
        phone.waitFor("ponto pendente") { pending.size == 1 }
        phone.stopAlerts()
        phone.waitForText(text(R.string.pending_notice_detail)).click()
        phone.waitForText(text(R.string.pending_help))
        phone.tapFirstPending()
        phone.waitForText(AlertType.SPEED_BUMP.label)
        phone.scrollToEnd()
        phone.waitForText(text(R.string.discard)).click()
        phone.waitForText(text(R.string.discard_confirm))
        phone.confirmDialog(text(R.string.discard))
        phone.waitFor("nada pendente") { pending.isEmpty() }
        phone.waitForButton(R.string.start_description)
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

    /** A fala de encerramento segura o serviço por 3,5 s. O pedido de iniciar chega bem na hora em que ele ia sair. */
    @Test
    fun iniciarNoFimDoEncerramentoNaoSePerde() {
        phone.startAlerts()
        phone.stopAlerts()
        Thread.sleep(2_500)
        // Com a thread principal ocupada, o fim do serviço e o pedido ficam na fila, nesta ordem.
        Handler(Looper.getMainLooper()).post { Thread.sleep(2_500) }
        Thread.sleep(1_800)
        MonitorService.start(phone.context)
        phone.waitFor("alertas ligados de novo") { Monitor.state.value.running }
        Thread.sleep(1_000)
        assertTrue(Monitor.state.value.running)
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
