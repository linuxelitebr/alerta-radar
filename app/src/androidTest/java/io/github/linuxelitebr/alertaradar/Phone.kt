package io.github.linuxelitebr.alertaradar

import android.Manifest
import android.content.Context
import android.content.Intent
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import io.github.linuxelitebr.alertaradar.core.Geo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import java.io.File
import java.util.regex.Pattern
import kotlin.concurrent.thread

/** O aparelho visto de fora: GPS simulado, toques e atalhos do sistema. */
class Phone {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context: Context = instrumentation.targetContext
    val device: UiDevice = UiDevice.getInstance(instrumentation)
    private val location = context.getSystemService(LocationManager::class.java)

    @Volatile private var fix = Location(LocationManager.GPS_PROVIDER)

    @Volatile private var driving = true

    @Volatile private var signal = true
    private val gps = thread(start = false, isDaemon = true) {
        while (driving) {
            if (signal) push()
            Thread.sleep(500)
        }
    }

    fun turnOn() {
        // Antes da primeira leitura: o repositório carrega a base uma vez por processo.
        File(context.filesDir, "meus-pontos.csv").writeText(
            "-46.000000,-23.000000,Radar fixo - 60 kmh@60\n" +
                // Dois em sequência, a uns 60 m um do outro.
                "-46.000000,-23.100000,Radar fixo - 60 kmh@60\n-46.000000,-23.099460,Radar fixo - 60 kmh@60\n",
        )
        val permissions = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissions.forEach { instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it) }
        shell("appops set ${context.packageName} android:mock_location allow")
        shell("settings put secure location_mode 3")
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        @Suppress("DEPRECATION")
        location.addTestProvider(
            LocationManager.GPS_PROVIDER, false, true, false, false, true, true, true,
            Criteria.POWER_LOW, Criteria.ACCURACY_FINE,
        )
        location.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
        at(kmh = 0)
        gps.start()
        // Sobras de um teste que falhou no meio.
        runBlocking {
            val pending = PendingPoints.get(context)
            pending.load()
            pending.points.value.forEach { pending.remove(it) }
        }
        instrumentation.runOnMainSync { Settings.get(context).update { UserSettings() } }
    }

    fun turnOff() {
        driving = false
        gps.join()
        location.removeTestProvider(LocationManager.GPS_PROVIDER)
        instrumentation.runOnMainSync {
            context.startService(MonitorService.intent(context, MonitorService.ACTION_STOP))
            activity()?.finishAndRemoveTask()
        }
        waitFor("serviço encerrado") { !Monitor.state.value.running }
        waitFor("app fechado") { !isOpen() }
        device.pressHome()
        // O serviço ainda fala "Alertas encerrados" antes de sair.
        Thread.sleep(4_000)
    }

    /** Longe de qualquer ponto, para nenhum aviso atrapalhar. Com [kmh] null, o GPS não informa a velocidade. */
    fun at(kmh: Int?, accuracy: Float = 5f, latitude: Double = -22.5, bearing: Float? = 0f, longitude: Double = -46.0) {
        fix = Location(LocationManager.GPS_PROVIDER).apply {
            this.latitude = latitude
            this.longitude = longitude
            altitude = 0.0
            this.accuracy = accuracy
            if (kmh != null) speed = kmh / 3.6f
            if (bearing != null) this.bearing = bearing
        }
    }

    /** O GPS continua ligado, mas para de mandar posições, como num túnel. */
    fun loseSignal() {
        signal = false
    }

    fun restoreSignal() {
        signal = true
    }

    /** A chave de localização do Android. */
    fun enableGps(on: Boolean) = location.setTestProviderEnabled(LocationManager.GPS_PROVIDER, on)

    fun restrictBattery(on: Boolean) = shell("cmd deviceidle whitelist ${if (on) "-" else "+"}${context.packageName}")

    /** Segue para o norte em tempo real e devolve o que o painel mostrou a cada meio segundo. */
    fun drive(from: Double, to: Double, kmh: Int, informed: Boolean = true): List<Pair<Double, MonitorState>> {
        val step = kmh / 3.6 / 2 / Geo.METERS_PER_DEGREE
        return generateSequence(from) { it + step }.takeWhile { it <= to }.map {
            if (informed) at(kmh, latitude = it) else at(kmh = null, latitude = it, bearing = null)
            Thread.sleep(500)
            it to Monitor.state.value
        }.toList()
    }

    private fun push() {
        val now = Location(fix).apply {
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
        location.setTestProviderLocation(LocationManager.GPS_PROVIDER, now)
    }

    /** O mesmo caminho do botão rápido e do lembrete. */
    fun startAlerts() {
        context.startActivity(MainActivity.startIntent(context))
        waitFor("alertas ligados") { Monitor.state.value.running && Monitor.state.value.gps == GpsStatus.OK }
        waitForButton(R.string.stop)
    }

    /** Como a notificação e o botão rápido fazem. */
    fun stopAlerts() {
        context.startService(MonitorService.intent(context, MonitorService.ACTION_STOP))
        waitFor("alertas parados") { !Monitor.state.value.running }
    }

    fun isOpen(): Boolean {
        var open = false
        instrumentation.runOnMainSync { open = activity()?.isFinishing == false }
        return open
    }

    fun openFromLauncher() = context.startActivity(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClass(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
    )

    /** Troca o conteúdo do app aberto por um estado escolhido, como um aviso que só viria em dois meses. */
    fun show(state: ScreenState, actions: ScreenActions) = show { AppScreen(state, actions) }

    fun show(content: @Composable () -> Unit) = instrumentation.runOnMainSync {
        (activity() as MainActivity).setContent { AlertaRadarTheme(content) }
    }

    fun scrollToEnd() {
        val x = device.displayWidth / 2
        shell("input swipe $x ${device.displayHeight * 3 / 4} $x ${device.displayHeight / 4} 300")
        Thread.sleep(1_000)
    }

    /** A linha mostra só data e hora, no formato do aparelho. O pacote evita o relógio da barra de status. */
    fun tapFirstPending() =
        find(By.pkg(context.packageName).text(Pattern.compile(".*\\d:\\d\\d.*")), "ponto pendente").click()

    /** O botão do diálogo repete o texto do que o abriu, e pode aparecer antes ou depois dele na busca. */
    fun confirmDialog(text: String) = device.findObjects(By.text(text)).maxBy { it.visibleCenter.x }.click()

    fun shows(text: String) = device.hasObject(By.text(text))

    fun waitForText(text: String): UiObject2 = find(By.text(text), text)
    fun waitForButton(id: Int): UiObject2 = find(By.desc(context.getString(id)), context.getString(id))

    private fun find(selector: androidx.test.uiautomator.BySelector, name: String): UiObject2 {
        val found = device.wait(Until.findObject(selector), TIMEOUT_MS)
        val situation = "janelinha: ${isMini()}, ligado: ${Monitor.state.value.running}, tela: ${screenTexts()}"
        assertNotNull("Não apareceu na tela: $name ($situation)", found)
        return found
    }

    /** Navegação por gestos, em que o caminho até o início é outro. Só vale do Android 10 em diante. */
    fun useGestures(on: Boolean) {
        val overlay = if (on) "gestural" else "threebutton"
        shell("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.$overlay")
        Thread.sleep(3_000)
        device.waitForIdle()
    }

    /** O emulador às vezes ignora o gesto; repete enquanto o app continuar na frente. */
    fun swipeHome() {
        val x = device.displayWidth / 2
        repeat(5) {
            shell("input swipe $x ${device.displayHeight - 3} $x ${device.displayHeight / 2} 120")
            Thread.sleep(3_000)
            if (isMini() || device.currentPackageName != context.packageName) return
        }
    }

    private fun screenTexts(): String {
        val xml = java.io.ByteArrayOutputStream().also(device::dumpWindowHierarchy).toString()
        return Regex("package=\"([^\"]*)\"").find(xml)?.groupValues?.get(1) + " " +
            Regex("(?:text|content-desc)=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.take(25).toList()
    }

    fun isMini(): Boolean {
        var mini = false
        instrumentation.runOnMainSync { mini = activity()?.isInPictureInPictureMode == true }
        return mini
    }

    private fun activity() = Stage.entries.filter { it != Stage.DESTROYED }
        .flatMap { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(it) }
        .firstOrNull { it is MainActivity }

    fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
        while (!condition() && SystemClock.uptimeMillis() < deadline) Thread.sleep(200)
        assertTrue("Não aconteceu: $what (${Monitor.state.value}, tela: ${screenTexts()})", condition())
    }

    fun shell(command: String): String = device.executeShellCommand(command)

    companion object {
        const val TIMEOUT_MS = 15_000L
    }
}
