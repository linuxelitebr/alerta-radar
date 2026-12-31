package io.github.linuxelitebr.alertaradar

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A ordem da previsão: app de clima, tela do Google, busca. */
@RunWith(AndroidJUnit4::class)
class WeatherTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val noApp = ActivityNotFoundException()

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun oAppDeClimaDeclaradoVemPrimeiro() {
        assertEquals(listOf(APP), attempts(emptyMap()))
    }

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun oAndroidEncontraUmAppDeClimaDeclarado() {
        val phone = Phone()
        phone.turnOn()
        try {
            phone.openFromLauncher()
            phone.waitForButton(R.string.start_description)
            phone.scrollToEnd()
            phone.waitForText(phone.context.getString(R.string.weather)).click()
            val weatherApp = instrumentation.context.packageName
            phone.waitFor("app de clima na frente") { phone.device.currentPackageName == weatherApp }
        } finally {
            phone.turnOff()
        }
    }

    @Test
    fun semAppDeClimaAbreATelaDoGoogle() {
        assertEquals(GOOGLE, attempts(mapOf(APP to noApp)).last())
    }

    @Test
    fun semATelaDoGoogleAbreABusca() {
        assertEquals(SEARCH, attempts(mapOf(APP to noApp, GOOGLE to noApp)).last())
    }

    @Test
    fun telaDoGoogleFechadaAbreABusca() {
        assertEquals(SEARCH, attempts(mapOf(APP to noApp, GOOGLE to SecurityException())).last())
    }

    @Test
    fun semNadaAvisaQueNaoAbriu() {
        var failed = false
        attempts(mapOf(APP to noApp, GOOGLE to noApp, SEARCH to noApp)) { failed = true }
        assertTrue(failed)
    }

    /** O que o toque em "Previsão de chuva" tentou abrir, na ordem. */
    private fun attempts(failures: Map<String, RuntimeException>, onFailure: () -> Unit = {}): List<String> {
        val tried = mutableListOf<String>()
        instrumentation.runOnMainSync {
            val activity = FakeActivity(instrumentation.targetContext) { intent ->
                val target = when {
                    intent.component != null -> GOOGLE
                    intent.selector != null -> APP
                    else -> SEARCH
                }
                tried += target
                failures[target]?.let { throw it }
            }
            var warned = false
            val screens = OtherScreens(activity) {
                warned = true
                onFailure()
            }
            screens.weather()
            assertEquals(!warned, screens.opening)
        }
        assertFalse(tried.isEmpty())
        return tried
    }

    private class FakeActivity(context: Context, private val onStart: (Intent) -> Unit) : Activity() {
        init {
            attachBaseContext(context)
        }

        override fun startActivity(intent: Intent) = onStart(intent)
    }

    private companion object {
        const val APP = "app de clima"
        const val GOOGLE = "tela do Google"
        const val SEARCH = "busca"
    }
}
