package io.github.linuxelitebr.alertaradar

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A janelinha já sumiu uma vez sem ninguém notar. */
@RunWith(AndroidJUnit4::class)
class MiniWindowTest {
    private val phone = Phone()

    @Before fun setUp() = phone.turnOn()
    @After fun tearDown() = phone.turnOff()

    private fun assertMini() = phone.waitFor("janelinha aberta") { phone.isMini() }

    @Test
    fun abreAoIrParaOInicio() {
        phone.startAlerts()
        phone.device.pressHome()
        assertMini()
    }

    @Test
    fun abreAoVoltar() {
        phone.startAlerts()
        phone.device.pressBack()
        assertMini()
    }

    @Test
    fun abreQuandoOAppFoiAbertoPeloIcone() {
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description).click()
        phone.waitForButton(R.string.stop)
        phone.device.pressHome()
        assertMini()
    }

    @Test
    fun abreDeNovoDepoisDeVoltarAoPainel() {
        phone.startAlerts()
        phone.device.pressHome()
        assertMini()
        phone.openFromLauncher()
        phone.waitFor("painel inteiro") { !phone.isMini() }
        phone.waitForButton(R.string.stop)
        phone.device.pressHome()
        assertMini()
    }

    @Test
    fun naoAbreComOsAlertasParados() {
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description)
        phone.device.pressHome()
        Thread.sleep(3_000)
        assertFalse(phone.isMini())
    }

    @Test
    fun medicao() {
        phone.useGestures(true)
        val log = ArrayList<String>()
        repeat(12) { round ->
            if (round % 2 == 0) phone.startAlerts() else { phone.openFromLauncher(); phone.waitForButton(R.string.stop) }
            Thread.sleep(2_500)
            val d = phone.device
            phone.shell("input swipe ${d.displayWidth / 2} ${d.displayHeight - 3} ${d.displayWidth / 2} ${d.displayHeight / 2} 120")
            Thread.sleep(3_500)
            val home = d.hasObject(androidx.test.uiautomator.By.res(java.util.regex.Pattern.compile(".*:id/(hotseat|workspace)")))
            val overview = d.hasObject(androidx.test.uiautomator.By.res(java.util.regex.Pattern.compile(".*:id/(overview_actions_view|snapshot|task_view.*)")))
            log += "${if (phone.isMini()) "MINI" else "sem"}/${if (overview) "recentes" else if (home) "inicio" else d.currentPackageName.substringAfterLast('.')}"
            if (!phone.isMini()) d.pressHome()
            Thread.sleep(1_500)
        }
        phone.useGestures(false)
        org.junit.Assert.fail(log.joinToString(" "))
    }
}
