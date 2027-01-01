package io.github.linuxelitebr.alertaradar

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.Geo
import io.github.linuxelitebr.alertaradar.map.MapDownloads
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/** Temporário: roteiro de verificação manual, com fotos. Sai antes do merge. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class VerificacaoTest {
    private val phone = Phone()
    private val repository get() = AlertRepository.get(phone.context)

    private fun text(id: Int, vararg values: Any) = phone.context.getString(id, *values)
    private fun log(message: String) = Log.i("VERIFICA", message)

    private var shots = 0
    private fun photo(name: String) {
        phone.device.waitForIdle(1_500)
        phone.shell("screencap -p /data/local/tmp/fotos/$name.png")
        shots++
    }

    @Before fun setUp() = phone.turnOn()

    @After fun tearDown() {
        phone.shell("settings put system font_scale 1.0")
        phone.device.setOrientationNatural()
        phone.turnOff()
    }

    private fun csv(points: Int): Uri {
        val resolver = phone.context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "base-$points-${System.nanoTime()}.csv")
            put(MediaStore.Downloads.MIME_TYPE, "text/csv")
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
        resolver.openOutputStream(uri)!!.use { out ->
            out.write((1..points).joinToString("") { "-46.${10_000 + it},-10.0,Radar Fixo - 60 kmh@60\n" }.toByteArray())
        }
        return uri
    }

    private fun openFile(uri: Uri) = phone.context.startActivity(
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, "text/csv").setClass(phone.context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
    )

    private val base get() = repository.data.value!!.base.size

    @Test
    fun a_baseIncompleta() {
        runBlocking { repository.load() }
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description)
        photo("10-inicio")
        openFile(csv(1_000))
        phone.waitForText(text(R.string.confirm_import_yes))
        photo("11-abrir-arquivo")
        phone.confirmDialog(text(R.string.confirm_import_yes))
        phone.waitFor("base de 1.000") { base == 1_000 }
        phone.waitForText(text(R.string.ok))
        photo("12-base-atualizada")
        phone.confirmDialog(text(R.string.ok))
        openFile(csv(7))
        phone.waitForText(text(R.string.confirm_import_yes))
        phone.confirmDialog(text(R.string.confirm_import_yes))
        phone.waitForText(text(R.string.import_smaller_yes))
        photo("13-base-incompleta")
        phone.confirmDialog(text(R.string.cancel))
        Thread.sleep(1_000)
        assertEquals("cancelar mantém", 1_000, base)
        photo("14-cancelado")
        openFile(csv(7))
        phone.waitForText(text(R.string.confirm_import_yes))
        phone.confirmDialog(text(R.string.confirm_import_yes))
        phone.waitForText(text(R.string.import_smaller_yes))
        phone.device.setOrientationLeft()
        Thread.sleep(3_000)
        photo("15-base-incompleta-deitado")
        log("girar a tela com a pergunta aberta: continua=${phone.shows(text(R.string.import_smaller_yes))} base=$base")
        phone.device.setOrientationNatural()
        Thread.sleep(3_000)
        if (phone.shows(text(R.string.import_smaller_yes))) {
            phone.confirmDialog(text(R.string.import_smaller_yes))
            phone.waitFor("trocou") { base == 7 }
            phone.waitForText(text(R.string.ok))
            photo("16-trocou-mesmo-assim")
            phone.confirmDialog(text(R.string.ok))
        }
    }

    private fun row(label: String) {
        repeat(6) {
            phone.device.findObject(By.text(label))?.let { return it.click() }
            phone.scrollToEnd()
        }
        error("sem a linha $label")
    }

    private fun tour(suffix: String) {
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description)
        photo("20-inicio-$suffix")
        phone.scrollToEnd()
        photo("21-inicio-fim-$suffix")
        val pages = listOf(R.string.types_title, R.string.how_title, R.string.quick_title, R.string.mine_title, R.string.about_row)
        for ((i, page) in pages.withIndex()) {
            row(text(page))
            Thread.sleep(1_200)
            photo("3$i-${phone.context.resources.getResourceEntryName(page)}-$suffix")
            phone.scrollToEnd()
            photo("3$i-${phone.context.resources.getResourceEntryName(page)}-fim-$suffix")
            phone.device.pressBack()
            phone.waitForButton(R.string.start_description)
        }
    }

    @Test
    fun b_telasNormais() = tour("normal")

    @Test
    fun c_telasComLetraGrande() {
        phone.shell("settings put system font_scale 1.8")
        Thread.sleep(2_000)
        tour("letra-grande")
    }

    @Test
    fun d_telasDeitadas() {
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description)
        phone.device.setOrientationLeft()
        Thread.sleep(3_000)
        tour("deitado")
    }

    private val lat = -22.35
    private fun add(meters: Int, type: AlertType, limit: Int?) = runBlocking {
        val point = AlertPoint(lat + meters / Geo.METERS_PER_DEGREE, -46.0, type, limit)
        repository.addPersonal(point)
        point
    }

    /** Confere a cada meio segundo se o painel concorda com o estado, e guarda uma foto de cada situação nova. */
    private fun watch(name: String, state: MonitorState, seen: MutableMap<String, Int>, wrong: MutableList<String>) {
        val over = state.overLimit?.speedLimit
        val nearest = state.ahead.firstOrNull { it.announced && it.point.type.enforcesSpeed }?.point?.speedLimit
        val reduce = over?.let { text(R.string.reduce_to, it) }
        val situation = when {
            reduce != null -> reduce
            phone.shows(text(R.string.within_limit)) -> text(R.string.within_limit)
            phone.shows(text(R.string.near)) -> text(R.string.near)
            else -> "outra"
        }
        // O estado pode ter mudado entre a leitura e a busca na tela: só vale se for o mesmo depois.
        val shown = reduce == null || phone.shows(reduce) || run {
            Thread.sleep(700)
            phone.shows(reduce)
        }
        if (Monitor.state.value.overLimit == state.overLimit && !shown) wrong += "sem $reduce em ${state.ahead.firstOrNull()}"
        if (situation == text(R.string.within_limit) && nearest != null && state.speedKmh > nearest + 2 &&
            Monitor.state.value.speedKmh == state.speedKmh && phone.shows(situation)
        ) wrong += "DENTRO a ${state.speedKmh} com limite $nearest"
        if (seen.merge(situation, 1, Int::plus) == 1) photo("$name-${situation.lowercase().replace(' ', '-')}")
    }

    @Test
    fun e_doisRadaresELombadas() {
        // 500 m à frente: 50 e, 100 m depois, 40. Depois, três lombadas antes de um radar de 60.
        add(700, AlertType.FIXED_CAMERA, 50)
        add(800, AlertType.FIXED_CAMERA, 40)
        listOf(1_560, 1_660, 1_760).forEach { add(it, AlertType.SPEED_BUMP, null) }
        add(1_850, AlertType.FIXED_CAMERA, 60)
        phone.at(kmh = 80, latitude = lat)
        phone.startAlerts()
        val seen = HashMap<String, Int>()
        val wrong = ArrayList<String>()
        var hidden = 0
        val step = 80 / 3.6 / 2
        var meters = 0.0
        while (meters < 2_000) {
            phone.at(kmh = 80, latitude = lat + meters / Geo.METERS_PER_DEGREE)
            Thread.sleep(500)
            val state = Monitor.state.value
            watch("40-painel", state, seen, wrong)
            if (meters in 1_400.0..1_500.0) {
                if (state.overLimit?.speedLimit == 60 && state.ahead.none { it.point.speedLimit == 60 }) hidden++
                if (meters < 1_400 + step) photo("41-radar-depois-de-3-lombadas")
            }
            if (meters in 620.0..(620 + step)) photo("42-entre-dois-radares")
            meters += step
        }
        log("painel: $seen; radar escondido=$hidden; erros=$wrong")
        assertTrue("$wrong", wrong.isEmpty())
        assertEquals(0, hidden)
    }

    @Test
    fun f_mapaDoBrasilEDutra() {
        val maps = MapDownloads.get(phone.context)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { maps.list() }
        Thread.sleep(8_000)
        log("lista: ${maps.state.value}")
        phone.waitFor("lista de mapas") { maps.state.value.offers.orEmpty().any { it.code.equals("br", ignoreCase = true) } }
        val offer = maps.state.value.offers.orEmpty().first { it.code.equals("br", ignoreCase = true) }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { maps.download(offer) }
        val end = System.currentTimeMillis() + 120_000
        while (System.currentTimeMillis() < end && maps.state.value.installed.none { it.code.equals("br", ignoreCase = true) }) Thread.sleep(500)
        log("mapa do Brasil: ${maps.state.value}")
        assertTrue(maps.state.value.installed.any { it.code.equals("br", ignoreCase = true) })

        val route = InstrumentationRegistry.getInstrumentation().context.assets.open("dutra.txt").reader().readText()
            .trim().split(' ').map(String::toDouble).chunked(3)
        phone.at(kmh = 0, latitude = route[0][0], longitude = route[0][1])
        phone.startAlerts()
        val seen = HashMap<String, Int>()
        val wrong = ArrayList<String>()
        val kmh = 100
        var ahead = 0.0
        val begin = System.currentTimeMillis()
        var spoken = 0
        for (i in 0 until route.size - 1) {
            val (a, b) = route[i] to route[i + 1]
            val length = Geo.distance(a[0], a[1], b[0], b[1])
            val bearing = Geo.bearing(a[0], a[1], b[0], b[1])
            while (ahead < length) {
                val k = ahead / length
                phone.at(
                    kmh = kmh, latitude = a[0] + k * (b[0] - a[0]), longitude = a[1] + k * (b[1] - a[1]),
                    bearing = bearing.toFloat(),
                )
                Thread.sleep(500)
                watch("50-dutra", Monitor.state.value, seen, wrong)
                if (++spoken % 120 == 0) photo("51-dutra-${spoken / 120}")
                ahead += kmh / 3.6 / 2
            }
            ahead -= length
            if (System.currentTimeMillis() - begin > 420_000) break
        }
        log("dutra: $seen; erros=$wrong")
        phone.device.setOrientationLeft()
        Thread.sleep(3_000)
        photo("52-dutra-deitado")
        phone.device.setOrientationNatural()
        phone.device.pressHome()
        phone.waitFor("janelinha") { phone.isMini() }
        photo("53-janelinha")
        phone.stopAlerts()
        assertTrue("$wrong", wrong.isEmpty())
    }

    @Test
    fun g_mapaNaTela() {
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description)
        row(text(R.string.map_title))
        Thread.sleep(6_000)
        photo("60-mapa")
        val closer = phone.waitForButton(R.string.map_closer)
        repeat(6) {
            closer.click()
            Thread.sleep(700)
        }
        Thread.sleep(2_000)
        photo("61-mapa-perto")
        phone.device.pressBack()
        phone.waitForButton(R.string.start_description)
    }
}
