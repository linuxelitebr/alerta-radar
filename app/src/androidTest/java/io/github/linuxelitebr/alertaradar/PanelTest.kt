package io.github.linuxelitebr.alertaradar

import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.Geo
import io.github.linuxelitebr.alertaradar.core.Upcoming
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

    /** Abre a escolha do tipo com o veículo parado. */
    private fun addStopped(latitude: Double) {
        phone.at(kmh = 0, latitude = latitude)
        phone.startAlerts()
        phone.waitFor("posição para marcar") { Monitor.state.value.stoppedAt?.latitude == latitude }
        phone.waitForButton(R.string.add_point).click()
        phone.waitForText(text(R.string.add_help))
    }

    private fun savedText(what: String) = phone.context.getString(R.string.saved_notice, what)

    @Test
    fun paradoUmToqueSalvaEODesfazerSomeSozinho() {
        addStopped(-22.4)
        phone.waitForText(AlertType.SPEED_BUMP.label).click()
        phone.waitFor("ponto salvo") { points.any { it.type == AlertType.SPEED_BUMP && it.latitude == -22.4 } }
        phone.waitForText(savedText(AlertType.SPEED_BUMP.label))
        phone.waitForButton(R.string.stop)
        assertTrue("$pending", pending.isEmpty())
        phone.waitFor("desfazer sumir") { !phone.shows(text(R.string.undo)) }
        assertTrue(points.any { it.latitude == -22.4 })
    }

    @Test
    fun desfazerVoltaAEscolhaNoMesmoLugar() {
        addStopped(-22.491)
        phone.waitForText(AlertType.SPEED_BUMP.label).click()
        phone.waitForText(text(R.string.undo)).click()
        phone.waitFor("ponto de volta a pendente") {
            points.none { it.latitude == -22.491 } && pending.singleOrNull()?.latitude == -22.491
        }
        // O veículo já pode estar um pouco adiante: vale o lugar do primeiro toque.
        phone.at(kmh = 0, latitude = -22.4911)
        phone.waitForText(AlertType.POLICE.label).click()
        phone.waitFor("tipo trocado") { points.singleOrNull { it.latitude == -22.491 }?.type == AlertType.POLICE }
        phone.waitFor("nada pendente") { pending.isEmpty() }
    }

    @Test
    fun radarPedeOLimiteAntesDeSalvar() {
        addStopped(-22.492)
        phone.waitForText(AlertType.FIXED_CAMERA.label).click()
        val limit = phone.waitForText("60")
        assertTrue("salvou sem o limite", points.none { it.latitude == -22.492 })
        // A tela ignora os primeiros 400 ms, por causa do toque dobrado.
        Thread.sleep(600)
        limit.click()
        phone.waitFor("radar salvo") { points.any { it.latitude == -22.492 && it.speedLimit == 60 } }
        phone.waitForText(savedText("${AlertType.FIXED_CAMERA.label}, 60 km/h"))
    }

    /** Andando, o painel é só dos alertas. */
    @Test
    fun oDesfazerSaiDaTelaQuandoOVeiculoAnda() {
        addStopped(-22.493)
        phone.waitForText(AlertType.SPEED_BUMP.label).click()
        phone.waitForText(text(R.string.undo))
        phone.at(kmh = 40, latitude = -22.494)
        val start = System.currentTimeMillis()
        phone.waitFor("desfazer sumir") { !phone.shows(text(R.string.undo)) }
        assertTrue("só sumiu pelo prazo", System.currentTimeMillis() - start < 5_000)
        assertTrue(points.any { it.latitude == -22.493 })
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

    @Test
    fun avisaDoRadarSemVelocidadeNemRumoDoGps() {
        phone.at(kmh = null, latitude = -23.105, bearing = null)
        phone.startAlerts()
        val seen = phone.drive(from = -23.105, to = -23.1005, kmh = 70, informed = false)
        val (latitude, state) = seen.last()
        assertEquals("$state", 70.0, state.speedKmh.toDouble(), 15.0)
        assertTrue("sem aviso em $latitude: $state", state.ahead.first().announced)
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

    /** Com erro acima de 100 m não há alertas: dizer "nada à frente" seria falso. */
    @Test
    fun comGpsImprecisoDizQueNaoHaAlertas() {
        phone.at(kmh = 60, latitude = -23.01)
        phone.startAlerts()
        phone.waitFor("radar à frente") { Monitor.state.value.ahead.isNotEmpty() }
        phone.at(kmh = 60, accuracy = 120f, latitude = -23.009)
        phone.waitForText(text(R.string.gps_imprecise))
        assertFalse(phone.shows(text(R.string.nothing_ahead)))
        phone.at(kmh = 60, latitude = -23.008)
        phone.waitFor("radar de volta") { Monitor.state.value.ahead.isNotEmpty() }
    }

    @Test
    fun antesDeAndarNaoDizQueNaoHaNada() {
        phone.at(kmh = 0, latitude = -23.003, bearing = null)
        phone.startAlerts()
        phone.waitForText(text(R.string.waiting_to_move))
        phone.at(kmh = 40, latitude = -23.003)
        phone.waitFor("radar à frente") { Monitor.state.value.ahead.isNotEmpty() }
        // O estado muda um instante antes da tela.
        phone.waitFor("aviso sumir") { !phone.shows(text(R.string.waiting_to_move)) }
    }

    @Test
    fun sairDoAppNoMeioDaEscolhaNaoPerdeOPonto() {
        phone.at(kmh = 0, latitude = -22.47)
        phone.startAlerts()
        phone.waitFor("posição para marcar") { Monitor.state.value.stoppedAt?.latitude == -22.47 }
        phone.waitForButton(R.string.add_point).click()
        phone.waitForText(AlertType.SPEED_BUMP.label)
        phone.device.pressHome()
        phone.waitFor("janelinha aberta") { phone.isMini() }
        assertEquals(-22.47, pending.single().latitude, 0.0)
    }

    @Test
    fun cancelarAEscolhaNaoDeixaPontoPendente() {
        phone.at(kmh = 0, latitude = -22.48)
        phone.startAlerts()
        phone.waitFor("posição para marcar") { Monitor.state.value.stoppedAt?.latitude == -22.48 }
        phone.waitForButton(R.string.add_point).click()
        phone.waitForText(AlertType.SPEED_BUMP.label)
        phone.waitForButton(R.string.back).click()
        phone.waitForButton(R.string.stop)
        phone.waitFor("nada pendente") { pending.isEmpty() }
    }

    /** O limite é do radar depois da lombada, e a distância fica acima do aviso de volume. */
    @Test
    fun lombadaAntesDoRadarNaoDizDentroDoLimite() {
        phone.startAlerts()
        val bump = Upcoming(AlertPoint(-22.0, -46.0, AlertType.SPEED_BUMP, null), 90.0, announced = true)
        val camera = Upcoming(AlertPoint(-21.99, -46.0, AlertType.FIXED_CAMERA, 60), 300.0, announced = true)
        fun show(ahead: List<Upcoming>) = phone.show(
            ScreenState(MonitorState(running = true, gps = GpsStatus.OK, speedKmh = 55, ahead = ahead, volumeLow = true)),
            ScreenActions(),
        )
        show(listOf(bump, camera))
        phone.waitForText(text(R.string.near))
        assertFalse(phone.shows(text(R.string.within_limit)))
        val distance = phone.waitForText(phone.context.getString(R.string.meters, 90)).visibleBounds
        val volume = phone.waitForText(text(R.string.volume_low)).visibleBounds
        assertTrue("$distance $volume", distance.bottom <= volume.top)
        show(listOf(camera))
        phone.waitForText(text(R.string.within_limit))
    }

    /** O radar que o mapa mostra em outra via não vira excesso, mas a 100 km/h ninguém está dentro de um limite de 40. */
    @Test
    fun radarDeOutraViaNaoDizDentroDoLimite() {
        phone.startAlerts()
        val camera = Upcoming(AlertPoint(-22.0, -46.0, AlertType.FIXED_CAMERA, 40), 300.0, announced = true)
        fun show(kmh: Int) = phone.show(
            ScreenState(MonitorState(running = true, gps = GpsStatus.OK, speedKmh = kmh, ahead = listOf(camera))),
            ScreenActions(),
        )
        show(100)
        phone.waitForText(text(R.string.near))
        assertFalse(phone.shows(text(R.string.within_limit)))
        show(40)
        phone.waitForText(text(R.string.within_limit))
    }

    @Test
    fun acimaDoLimiteDizParaQuantoReduzir() {
        phone.startAlerts()
        val camera = AlertPoint(-21.99, -46.0, AlertType.FIXED_CAMERA, 60)
        val monitor = MonitorState(
            running = true, gps = GpsStatus.OK, speedKmh = 82,
            ahead = listOf(Upcoming(camera, 300.0, announced = true)), overLimit = camera,
        )
        phone.show(ScreenState(monitor), ScreenActions())
        phone.waitForText(phone.context.getString(R.string.reduce_to, 60))
    }

    /** "REDUZA PARA 60" ao lado da distância da lombada diria que o radar está mais perto do que está. */
    @Test
    fun reduzaMostraADistanciaDoRadarENaoADaLombada() {
        phone.startAlerts()
        val bump = Upcoming(AlertPoint(-22.0, -46.0, AlertType.SPEED_BUMP, null), 140.0, announced = true)
        val camera = Upcoming(AlertPoint(-21.99, -46.0, AlertType.FIXED_CAMERA, 60), 430.0, announced = true)
        val monitor = MonitorState(running = true, gps = GpsStatus.OK, speedKmh = 82, ahead = listOf(bump, camera))
        fun height(meters: Int) = phone.waitForText(phone.context.getString(R.string.meters, meters)).visibleBounds.height()
        phone.show(ScreenState(monitor.copy(overLimit = camera.point)), ScreenActions())
        phone.waitForText(phone.context.getString(R.string.reduce_to, 60))
        assertTrue(height(430) > height(140))
        phone.show(ScreenState(monitor.copy(speedKmh = 50)), ScreenActions())
        phone.waitForText(text(R.string.near))
        assertTrue(height(140) > height(430))
    }

    /** O limite do radar seguinte não pode passar por limite deste. */
    @Test
    fun radarSemLimiteNaBasePedeParaConferir() {
        phone.startAlerts()
        val unknown = Upcoming(AlertPoint(-22.0, -46.0, AlertType.FIXED_CAMERA, null), 200.0, announced = true)
        val camera = Upcoming(AlertPoint(-21.99, -46.0, AlertType.FIXED_CAMERA, 60), 500.0, announced = true)
        val monitor = MonitorState(running = true, gps = GpsStatus.OK, speedKmh = 55, ahead = listOf(unknown, camera))
        phone.show(ScreenState(monitor), ScreenActions())
        phone.waitForText(text(R.string.check_limit))
        phone.waitForButton(R.string.map_no_limit)
        assertFalse(phone.shows(text(R.string.within_limit)))
    }

    @Test
    fun comUmRadarParaCadaPistaMostraTodosOsLimites() {
        phone.startAlerts()
        val camera = AlertPoint(-22.0, -46.0, AlertType.FIXED_CAMERA, 60)
        val item = Upcoming(camera, 400.0, announced = true, lanes = listOf(90, 70, 60))
        phone.show {
            DrivingPanel(
                ScreenState(monitor = MonitorState(running = true, gps = GpsStatus.OK, speedKmh = 85, ahead = listOf(item))),
                ScreenActions(), onAdd = {},
            )
        }
        phone.waitForText("LIMITE 90, 70 OU 60")
        assertFalse(phone.shows(text(R.string.within_limit)))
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
