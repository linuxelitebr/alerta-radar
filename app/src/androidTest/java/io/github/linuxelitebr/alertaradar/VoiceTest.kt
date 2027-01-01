package io.github.linuxelitebr.alertaradar

import android.app.NotificationManager
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linuxelitebr.alertaradar.core.Proximity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A voz falha e o serviço cai no meio da viagem: o aviso tem de voltar, ou o motorista tem de saber. */
@RunWith(AndroidJUnit4::class)
class VoiceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val phone = Phone()
    private var previous = ""
    private var speaker: AlertSpeaker? = null

    @Before
    fun setUp() {
        phone.turnOn()
        previous = phone.shell("settings get secure tts_default_synth").trim()
        phone.shell("settings put secure tts_default_synth ${instrumentation.context.packageName}")
        mode("normal")
        phone.shell("logcat -c")
    }

    @After
    fun tearDown() {
        onMain { speaker?.release() }
        phone.shell("settings delete global ${FakeVoice.MODE}")
        phone.shell(
            if (previous == "null" || previous.isEmpty()) "settings delete secure tts_default_synth"
            else "settings put secure tts_default_synth $previous",
        )
        phone.turnOff()
    }

    private fun onMain(action: () -> Unit) = instrumentation.runOnMainSync(action)
    private fun mode(value: String) = phone.shell("settings put global ${FakeVoice.MODE} $value")
    private fun said(text: String) = text in phone.shell("logcat -d -s ${FakeVoice.TAG}:I")
    private fun announce(text: String) = onMain { speaker!!.announce(text) }

    private fun connect(expected: VoiceStatus) {
        onMain { speaker = AlertSpeaker.acquire(phone.context) }
        phone.waitFor("voz $expected") { speaker!!.voice.value == expected }
    }

    private fun waitToReconnect() = Thread.sleep(Voice.RECONNECT_INTERVAL_MS + 1_000)

    @Test
    fun vozQueFaltouNoInicioVoltaNaMesmaViagem() {
        mode("ausente")
        connect(VoiceStatus.MISSING)
        mode("normal")
        waitToReconnect()
        announce("Radar fixo à frente")
        phone.waitFor("fala") { said("Radar fixo à frente") }
        phone.waitFor("voz pronta") { speaker!!.voice.value == VoiceStatus.READY }
    }

    @Test
    fun vozTravadaReconectaERepeteAFala() {
        connect(VoiceStatus.READY)
        waitToReconnect()
        mode("travada")
        announce("Radar fixo à frente")
        Thread.sleep(2_000)
        mode("normal")
        announce("Lombada à frente")
        phone.waitFor("as duas falas") { said("Radar fixo à frente") && said("Lombada à frente") }
    }

    /** Chamar um app congelado prende quem chama: o GPS, os bipes e o painel paravam junto com a voz. */
    @Test
    fun vozCongeladaNaoParaOsAlertas() {
        phone.at(kmh = 70, latitude = -23.03)
        phone.startAlerts()
        connect(VoiceStatus.READY)
        mode("congelada")
        announce("Primeira")
        Thread.sleep(1_500)
        mode("normal")
        announce("Segunda")
        // Seis segundos de avisos e posições, com a voz parada: cada passo na thread principal tem de ser rápido.
        repeat(12) { step ->
            val begin = SystemClock.elapsedRealtime()
            phone.at(kmh = 70, latitude = -23.02 + step * 1e-4)
            onMain { speaker!!.announce("Aviso $step") }
            val spent = SystemClock.elapsedRealtime() - begin
            assertTrue("a thread principal ficou presa por $spent ms", spent < 1_500)
            Thread.sleep(500)
        }
        assertEquals(GpsStatus.OK, Monitor.state.value.gps)
        phone.waitFor("voz dada como ausente") { speaker!!.voice.value == VoiceStatus.MISSING }
        phone.waitFor("voz de volta") { speaker!!.voice.value == VoiceStatus.READY }
        announce("Radar fixo à frente")
        phone.waitFor("fala") { said("Radar fixo à frente") }
        assertFalse("aviso velho dito depois", said("Aviso 0"))
    }

    /** A fala da chuva passa por aqui. Se ela não fosse cortada, chegaria ao fim antes do aviso. */
    @Test
    fun falaQueNaoEDeRadarECortadaPorAvisoEPorBipe() {
        connect(VoiceStatus.READY)
        var ended = false
        fun rain() = speaker!!.announceIfFree("Chuva à frente") { ended = true }
        onMain {
            assertTrue(rain())
            speaker!!.announce("Radar fixo à frente")
            assertFalse("já havia um aviso", rain())
        }
        phone.waitFor("aviso") { said("Radar fixo à frente") }
        assertFalse("o aviso não cortou a chuva", ended)
        Thread.sleep(2_000)
        onMain {
            assertTrue(rain())
            speaker!!.setPulse(Proximity(1, alarm = false))
            assertFalse("já havia bipes", rain())
        }
        Thread.sleep(2_000)
        assertFalse("os bipes não cortaram a chuva", ended)
        onMain {
            speaker!!.setPulse(null)
            assertTrue(rain())
        }
        phone.waitFor("chuva até o fim") { ended }
    }

    /** A reconexão só se repete depois de um tempo: gasta com a chuva, faltaria ao radar. */
    @Test
    fun falaQueNaoEDeRadarNaoGastaAReconexao() {
        connect(VoiceStatus.READY)
        waitToReconnect()
        mode("travada")
        onMain { assertTrue(speaker!!.announceIfFree("Chuva à frente") {}) }
        Thread.sleep(5_000)
        assertEquals(VoiceStatus.READY, speaker!!.voice.value)
        announce("Radar fixo à frente")
        Thread.sleep(2_000)
        mode("normal")
        phone.waitFor("aviso") { said("Radar fixo à frente") }
    }

    @Test
    fun semSinalDeGpsAvisaPorVozEQuandoVoltaTambem() {
        phone.startAlerts()
        phone.waitFor("início") { said(text(R.string.spoken_started)) }
        phone.loseSignal()
        Thread.sleep(8_000)
        phone.waitFor("perda") { said(text(R.string.spoken_gps_lost)) }
        phone.restoreSignal()
        phone.waitFor("volta") { said(text(R.string.spoken_gps_back)) }
    }

    @Test
    fun gpsDesligadoNoMeioDaViagemAvisaPorVoz() {
        phone.startAlerts()
        phone.waitFor("início") { said(text(R.string.spoken_started)) }
        // Posições para um provedor desligado falhariam.
        phone.loseSignal()
        phone.enableGps(false)
        try {
            phone.waitFor("aviso") { said(text(R.string.spoken_gps_lost)) }
            phone.waitFor("estado") { Monitor.state.value.gps == GpsStatus.DISABLED }
        } finally {
            phone.enableGps(true)
            phone.restoreSignal()
        }
        phone.waitFor("volta") { said(text(R.string.spoken_gps_back)) }
    }

    /** O Android recria o serviço encerrado com um pedido vazio. */
    @Test
    fun servicoEncerradoPeloAndroidAvisaTambemPorVoz() {
        phone.context.startService(Intent(phone.context, MonitorService::class.java))
        phone.waitFor("fala") { said(text(R.string.spoken_interrupted)) }
        phone.waitFor("notificação") { notified(R.string.notification_interrupted) }
        phone.startAlerts()
        phone.waitFor("notificação sumir") { !notified(R.string.notification_interrupted) }
    }

    @Test
    fun avisaQuandoOVolumeEstaEmZero() {
        val audio = phone.context.getSystemService(AudioManager::class.java)
        val volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        phone.startAlerts()
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            phone.waitFor("volume zero") { MonitorService.isMuted(phone.context) }
            phone.device.pressHome()
            phone.waitFor("janelinha aberta") { phone.isMini() }
            phone.waitFor("notificação") { notified(R.string.notification_muted) }
        } finally {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume.coerceAtLeast(5), 0)
        }
        phone.waitFor("notificação sumir") { !notified(R.string.notification_muted) }
    }

    private fun text(id: Int) = phone.context.getString(id)

    private fun notified(title: Int) = phone.context.getSystemService(NotificationManager::class.java)
        .activeNotifications.any { it.notification.extras.getString("android.title") == text(title) }
}
