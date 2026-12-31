package io.github.linuxelitebr.alertaradar

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeTest {
    private val phone = Phone()

    @Before fun setUp() = phone.turnOn()

    @After fun tearDown() = phone.turnOff()

    @Test
    fun aPrevisaoAbreForaDoApp() {
        phone.openFromLauncher()
        phone.waitForButton(R.string.start_description)
        phone.scrollToEnd()
        phone.waitForText(phone.context.getString(R.string.weather)).click()
        phone.waitFor("outro app na frente") { phone.device.currentPackageName != phone.context.packageName }
    }

    @Test
    fun oAvisoDeBateriaSoApareceComRestricao() {
        val notice = phone.context.getString(R.string.battery_notice)
        try {
            phone.restrictBattery(true)
            phone.openFromLauncher()
            phone.waitForText(notice)
            phone.device.pressHome()
            phone.restrictBattery(false)
            phone.openFromLauncher()
            phone.waitForButton(R.string.start_description)
            phone.waitFor("aviso sumir") { !phone.shows(notice) }
            phone.scrollToEnd()
            phone.waitForText(phone.context.getString(R.string.battery))
        } finally {
            phone.restrictBattery(true)
        }
    }
}
