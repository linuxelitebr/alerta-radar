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
    fun gestoAtalho1() = withGestures { phone.startAlerts(); phone.swipeHome(); assertGesture() }

    @Test
    fun gestoIcone1() = withGestures {
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description).click()
        phone.waitForButton(R.string.stop)
        phone.swipeHome()
        assertGesture()
    }

    @Test
    fun gestoAtalho2() = withGestures { phone.startAlerts(); phone.swipeHome(); assertGesture() }

    @Test
    fun gestoIcone2() = withGestures {
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description).click()
        phone.waitForButton(R.string.stop)
        phone.swipeHome()
        assertGesture()
    }

    @Test
    fun gestoAtalho3() = withGestures { phone.startAlerts(); phone.swipeHome(); assertGesture() }

    @Test
    fun gestoIcone3() = withGestures {
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description).click()
        phone.waitForButton(R.string.stop)
        phone.swipeHome()
        assertGesture()
    }

    private fun assertGesture() {
        val deadline = System.currentTimeMillis() + 10_000
        while (!phone.isMini() && System.currentTimeMillis() < deadline) Thread.sleep(200)
        org.junit.Assert.assertTrue("na frente: ${phone.device.currentPackageName}", phone.isMini())
    }

    private fun withGestures(block: () -> Unit) {
        phone.useGestures(true)
        try {
            block()
        } finally {
            phone.useGestures(false)
        }
    }
}
