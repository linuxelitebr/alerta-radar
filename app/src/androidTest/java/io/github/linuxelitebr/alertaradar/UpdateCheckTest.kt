package io.github.linuxelitebr.alertaradar

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Sem acesso à rede: a resposta do GitHub é simulada. */
@RunWith(AndroidJUnit4::class)
class UpdateCheckTest {
    private val phone = Phone()
    private var seen = false
    private var opened = false
    private var closed = false

    @Before fun setUp() = phone.turnOn()

    @After fun tearDown() = phone.turnOff()

    private fun check(latest: suspend () -> String?) =
        UpdateCheck(CoroutineScope(Dispatchers.Unconfined), "0.10.0", latest) { seen = true }

    @Test
    fun dizSeHaVersaoNova() {
        assertEquals(UpdateStatus.Available("0.11.0"), check { "0.11.0" }.apply { start() }.status.value)
        assertEquals(UpdateStatus.Current, check { "0.10.0" }.apply { start() }.status.value)
        assertTrue(seen)
    }

    @Test
    fun semRespostaNaoContaComoVerificado() {
        assertEquals(UpdateStatus.Failed, check { null }.apply { start() }.status.value)
        assertFalse(seen)
    }

    @Test
    fun cancelarDescartaARespostaAtrasada() {
        val answer = CompletableDeferred<String>()
        val check = check { answer.await() }.apply { start() }
        assertEquals(UpdateStatus.Checking, check.status.value)
        check.close()
        answer.complete("0.11.0")
        assertNull(check.status.value)
        assertFalse(seen)
    }

    @Test
    fun avisaDaBaseEmbutidaAntesDeBaixar() {
        show(UpdateStatus.Available("0.11.0"), bundledBase = true)
        val text = phone.context.getString(R.string.update_available, "0.11.0", "0.10.0")
        phone.waitForText(text + "\n\n" + phone.context.getString(R.string.update_bundled))
        phone.waitForText(phone.context.getString(R.string.update_download)).click()
        phone.waitFor("página aberta") { opened && closed }
    }

    @Test
    fun semVersaoNovaNaoOfereceBaixar() {
        show(UpdateStatus.Current, bundledBase = false)
        phone.waitForText(phone.context.getString(R.string.update_current, "0.10.0"))
        assertFalse(phone.shows(phone.context.getString(R.string.update_download)))
        phone.waitForText(phone.context.getString(R.string.ok)).click()
        phone.waitFor("aviso fechado") { closed }
        assertFalse(opened)
    }

    private fun show(status: UpdateStatus, bundledBase: Boolean) {
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description)
        phone.show { UpdateDialog(status, "0.10.0", bundledBase, { opened = true }, { closed = true }) }
    }
}
