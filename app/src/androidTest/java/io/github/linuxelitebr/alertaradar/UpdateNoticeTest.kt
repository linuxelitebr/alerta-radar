package io.github.linuxelitebr.alertaradar

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linuxelitebr.alertaradar.core.AlertType
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Os prazos são testados em core. Aqui, o que aparece na tela e o que cada toque faz. */
@RunWith(AndroidJUnit4::class)
class UpdateNoticeTest {
    private val phone = Phone()
    private val notice = phone.context.getString(R.string.update_notice)
    private var opened = false
    private var dismissed = false

    @Before
    fun setUp() {
        phone.turnOn()
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description)
    }

    @After fun tearDown() = phone.turnOff()

    @Test
    fun recemInstaladoNaoLembra() = assertFalse(phone.shows(notice))

    @Test
    fun oToqueNoAvisoAbreAPaginaDeVersoes() {
        showHome(updateDue = true)
        phone.waitForText(notice).click()
        phone.waitFor("página aberta") { opened }
        assertFalse(dismissed)
    }

    @Test
    fun oXSoDispensa() {
        showHome(updateDue = true)
        phone.waitForButton(R.string.dismiss).click()
        phone.waitFor("aviso dispensado") { dismissed }
        assertFalse(opened)
    }

    @Test
    fun ocupaOLugarDoAvisoDeImportar() {
        val missing = phone.context.getString(R.string.base_missing)
        showHome(updateDue = true)
        phone.waitForText(notice)
        assertFalse(phone.shows(missing))
        showHome(updateDue = false)
        phone.waitForText(missing)
        assertFalse(phone.shows(notice))
    }

    private fun showHome(updateDue: Boolean) = phone.show(
        ScreenState(countByType = mapOf(AlertType.FIXED_CAMERA to 10), updateDue = updateDue),
        ScreenActions(openReleases = { opened = true }, dismissUpdate = { dismissed = true }),
    )
}
