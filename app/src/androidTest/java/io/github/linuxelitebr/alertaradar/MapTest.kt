package io.github.linuxelitebr.alertaradar

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.map.MapStore
import io.github.linuxelitebr.alertaradar.map.MapDownloads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch

/** Usa os mapas fictícios dos testes do core. Nada aqui acessa a rede: o servidor é simulado. */
@RunWith(AndroidJUnit4::class)
class MapTest {
    private val phone = Phone()
    private val folder = File(phone.context.cacheDir, "mapas-de-teste")
    private val scope = CoroutineScope(Job() + Dispatchers.IO)
    private val requests = CopyOnWriteArrayList<String>()

    @Volatile private var connected = true
    private var gate = CountDownLatch(0)
    private val camera = AlertPoint(-23.0, -46.0, AlertType.FIXED_CAMERA, 60)
    private val bump = AlertPoint(-23.0, -46.0, AlertType.SPEED_BUMP, null)

    @Before
    fun setUp() {
        folder.deleteRecursively()
        phone.turnOn()
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description)
    }

    @After
    fun tearDown() {
        gate.countDown()
        scope.cancel()
        phone.turnOff()
        folder.deleteRecursively()
    }

    @Test
    fun oMapaDizQueORadarVeioDeOrgaoOficial() {
        open(listOf(camera), official = setOf(camera))
        phone.waitForButton(R.string.map_title).click()
        phone.waitForText(text(R.string.map_sources, text(R.string.source_official)))
    }

    @Test
    fun oToqueNoRadarMostraOQueEle() {
        open(listOf(camera))
        phone.waitForButton(R.string.map_title).click()
        phone.waitForText("Radar fixo")
        phone.waitForText(text(R.string.limit, 60))
        phone.waitForText(text(R.string.map_sources, "OpenStreetMap"))
        phone.device.pressBack()
        phone.waitFor("cartão fechado") { !phone.shows("Radar fixo") }
        phone.waitForText(text(R.string.map_page))
    }

    @Test
    fun oFiltroEscondeELigaOsTipos() {
        open(listOf(bump))
        phone.waitForButton(R.string.map_title).click()
        Thread.sleep(1_000)
        assertFalse(phone.shows("Lombada"))
        phone.waitForText(text(R.string.map_bumps)).click()
        // Sem mapa, a página abre de longe, e as lombadas só aparecem de perto.
        phone.waitForText(text(R.string.map_bumps_far))
        repeat(4) { phone.waitForButton(R.string.map_closer).click() }
        phone.waitFor("aviso das lombadas some") { !phone.shows(text(R.string.map_bumps_far)) }
        phone.waitForButton(R.string.map_title).click()
        phone.waitForText("Lombada")
    }

    @Test
    fun baixaEApagaUmMapa() {
        val maps = open(listOf(camera))
        phone.waitForText(text(R.string.maps_button)).click()
        phone.waitForText(text(R.string.maps_list))
        assertEquals("usou a internet sem a pessoa pedir", emptyList<String>(), requests)
        phone.waitForText(text(R.string.maps_list)).click()
        phone.waitForText("Brasil")
        assertEquals(listOf("mapas.csv"), requests)
        phone.waitForText(text(R.string.maps_download)).click()
        phone.waitFor("mapa baixado") { maps.state.value.installed.map { it.code } == listOf("BR") }

        phone.device.pressBack()
        phone.waitForButton(R.string.map_title)
        phone.waitFor("aviso de mapa faltando some") { !phone.shows(text(R.string.map_get)) }

        phone.waitForText(text(R.string.maps_button)).click()
        phone.waitForText(text(R.string.maps_remove)).click()
        phone.waitForText(text(R.string.maps_remove_confirm, "Brasil"))
        // O da lista, atrás do diálogo, tem o mesmo texto e fica mais acima.
        phone.device.findObjects(By.text(text(R.string.maps_remove))).maxBy { it.visibleCenter.y }.click()
        phone.waitFor("mapa apagado") { maps.state.value.installed.isEmpty() }
        assertTrue(folder.list().orEmpty().isEmpty())
    }

    @Test
    fun osPostosComecamDesligadosEOToqueDizQualE() {
        // Longe do posto, para o toque não pegar o radar.
        val maps = open(listOf(camera.copy(latitude = -23.02)))
        phone.waitForText(text(R.string.map_get)).click()
        phone.waitForText("Brasil")
        phone.device.findObjects(By.text(text(R.string.maps_download))).minBy { it.visibleCenter.y }.click()
        phone.waitFor("mapa baixado") { maps.state.value.installed.map { it.code } == listOf("BR") }
        phone.device.pressBack()

        // Sem mapa, a página abriu de longe.
        repeat(5) { phone.waitForButton(R.string.map_closer).click() }
        phone.waitForButton(R.string.map_title).click()
        Thread.sleep(1_000)
        assertFalse(phone.shows(text(R.string.map_station)))
        showChip(R.string.map_stations).click()
        val on = By.checked(true).hasDescendant(By.text(text(R.string.map_stations)))
        phone.waitFor("filtro ligado") { phone.device.hasObject(on) }
        // Num emulador lento, os postos demoram a ser lidos, e antes disso o toque não acha nada.
        phone.waitFor("cartão do posto") {
            phone.waitForButton(R.string.map_title).click()
            phone.device.wait(Until.hasObject(By.text(text(R.string.map_station))), 2_000)
        }
        phone.waitForText("Posto de Teste")
    }

    /** Em tela estreita, o último filtro fica para fora. */
    private fun showChip(label: Int): UiObject2 {
        val width = phone.device.displayWidth
        val first = phone.waitForText(text(R.string.map_radars)).visibleCenter
        phone.device.swipe(width * 3 / 4, first.y, width / 4, first.y, 20)
        return phone.waitForText(text(label))
    }

    @Test
    fun oSegundoDownloadEsperaNaFilaEPodeSerCancelado() {
        gate = CountDownLatch(1)
        val maps = open(listOf(camera))
        phone.waitForText(text(R.string.map_get)).click()
        phone.waitForText("São Paulo")
        phone.device.findObjects(By.text(text(R.string.maps_download))).forEach { it.click() }
        phone.waitForText(text(R.string.maps_progress, 0))
        phone.waitForText(text(R.string.maps_waiting))
        phone.device.findObjects(By.text(text(R.string.cancel))).maxBy { it.visibleCenter.y }.click()
        phone.waitFor("fora da fila") { !phone.shows(text(R.string.maps_waiting)) }
        gate.countDown()
        phone.waitFor("só o primeiro baixado") {
            maps.state.value.run { progress.isEmpty() && installed.map { it.code } == listOf("BR") }
        }
    }

    /** Com a rede parada, o cancelamento só termina quando a leitura falha. Essa falha não é novidade para quem cancelou. */
    @Test
    fun cancelarComARedeParadaNaoMostraErro() {
        gate = CountDownLatch(1)
        val maps = open(listOf(camera))
        phone.waitForText(text(R.string.map_get)).click()
        phone.waitForText("Brasil")
        phone.device.findObjects(By.text(text(R.string.maps_download))).minBy { it.visibleCenter.y }.click()
        phone.waitForText(text(R.string.maps_progress, 0))
        phone.waitForText(text(R.string.cancel)).click()
        connected = false
        gate.countDown()
        phone.waitFor("download encerrado") { maps.state.value.progress.isEmpty() }
        assertNull(maps.state.value.error)
        assertTrue(maps.state.value.installed.isEmpty())
    }

    @Test
    fun semInternetAvisaEContinuaNaPagina() {
        connected = false
        open(listOf(camera))
        // O botão do aviso já pede a lista.
        phone.waitForText(text(R.string.map_get)).click()
        phone.waitForText(text(R.string.maps_offline))
        phone.waitForText(text(R.string.ok)).click()
        phone.waitForText(text(R.string.maps_list))
    }

    private fun text(id: Int, vararg values: Any) = phone.context.getString(id, *values)

    /** Abre o mapa pelo menu, com a pessoa em cima dos [points]. */
    private fun open(points: List<AlertPoint>, official: Set<AlertPoint> = emptySet()): MapDownloads {
        val maps = MapDownloads(MapStore(folder, ::fetch), scope)
        val data = AlertData(emptyList(), null, points, emptyList(), emptyList(), official)
        phone.show {
            val files by maps.state.collectAsState()
            AppScreen(
                ScreenState(countByType = data.countByType, data = data, maps = files, me = Position(-23.0, -46.0)),
                ScreenActions(
                    openMaps = { maps.store.open() }, listMaps = maps::list, downloadMap = maps::download,
                    cancelMap = maps::cancel, removeMap = maps::remove, dismissMapError = maps::dismissError,
                ),
            )
        }
        phone.scrollToEnd()
        phone.waitForText(text(R.string.map_title)).click()
        phone.waitForText(text(R.string.map_page))
        return maps
    }

    private fun fetch(name: String): InputStream {
        requests += name
        if (!connected) throw IOException("sem rede")
        val map = InstrumentationRegistry.getInstrumentation().context.assets.open("br.mapa").readBytes()
        if (name == "mapas-teste/br-teste.mapa") {
            gate.await()
            if (!connected) throw IOException("a rede caiu")
            return map.inputStream()
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(map).joinToString("") { "%02x".format(it) }
        return listOf("BR;Brasil", "SP;São Paulo").joinToString("") {
            "$it;2026-12-28;${map.size};$hash;mapas-teste/br-teste.mapa\n"
        }.byteInputStream()
    }
}
