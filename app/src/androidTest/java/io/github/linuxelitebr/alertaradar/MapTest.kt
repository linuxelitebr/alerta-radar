package io.github.linuxelitebr.alertaradar

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList

/** Usa os mapas fictícios dos testes do core. Nada aqui acessa a rede: o servidor é simulado. */
@RunWith(AndroidJUnit4::class)
class MapTest {
    private val phone = Phone()
    private val folder = File(phone.context.cacheDir, "mapas-de-teste")
    private val scope = CoroutineScope(Job() + Dispatchers.IO)
    private val requests = CopyOnWriteArrayList<String>()
    private var connected = true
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
        scope.cancel()
        phone.turnOff()
        folder.deleteRecursively()
    }

    @Test
    fun oToqueNoRadarMostraOQueEle() {
        open(listOf(camera))
        phone.waitForButton(R.string.map_title).click()
        phone.waitForText("Radar fixo")
        phone.waitForText(text(R.string.limit, 60) + " · OpenStreetMap")
    }

    @Test
    fun oFiltroEscondeELigaOsTipos() {
        open(listOf(bump))
        phone.waitForButton(R.string.map_title).click()
        Thread.sleep(1_000)
        assertFalse(phone.shows("Lombada"))
        phone.waitForText(text(R.string.map_bumps)).click()
        phone.waitForButton(R.string.map_title).click()
        phone.waitForText("Lombada")
    }

    @Test
    fun baixaEApagaUmMapa() {
        val maps = open(listOf(camera))
        phone.waitForText(text(R.string.map_get)).click()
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
    fun semInternetAvisaEContinuaNaPagina() {
        connected = false
        open(listOf(camera))
        phone.waitForText(text(R.string.map_get)).click()
        phone.waitForText(text(R.string.maps_list)).click()
        phone.waitForText(text(R.string.maps_offline))
        phone.waitForText(text(R.string.maps_list))
    }

    private fun text(id: Int, vararg values: Any) = phone.context.getString(id, *values)

    /** Abre o mapa pelo menu, com a pessoa em cima dos [points]. */
    private fun open(points: List<AlertPoint>): MapDownloads {
        val maps = MapDownloads(MapStore(folder, ::fetch), scope)
        val data = AlertData(emptyList(), null, points, emptyList(), emptyList())
        phone.show {
            val files by maps.state.collectAsState()
            AppScreen(
                ScreenState(countByType = data.countByType, data = data, maps = files, me = Position(-23.0, -46.0)),
                ScreenActions(
                    openMaps = { maps.store.open() }, listMaps = maps::list, downloadMap = maps::download,
                    cancelMap = maps::cancel, removeMap = maps::remove,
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
        if (name == "br-teste.mapa") return map.inputStream()
        val hash = MessageDigest.getInstance("SHA-256").digest(map).joinToString("") { "%02x".format(it) }
        return "BR;Brasil;2026-12-28;${map.size};$hash;br-teste.mapa\n".byteInputStream()
    }
}
