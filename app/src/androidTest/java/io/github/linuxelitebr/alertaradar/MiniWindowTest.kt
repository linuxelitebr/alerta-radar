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
        // Reabrir no meio da animação de entrada é descartado pelo Android.
        Thread.sleep(2_000)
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

    /** Já falhou no gesto quando o botão funcionava. */
    @Test
    fun abreComOGestoDeInicio() {
        phone.useGestures(true)
        try {
            phone.startAlerts()
            phone.swipeHome()
            assertMini()
        } finally {
            phone.useGestures(false)
        }
    }

    @Test
    fun fechaQuandoOsAlertasParam() {
        phone.startAlerts()
        phone.device.pressHome()
        assertMini()
        Thread.sleep(2_000)
        phone.stopAlerts()
        phone.waitFor("app encerrado") { !phone.isOpen() }
    }
}
