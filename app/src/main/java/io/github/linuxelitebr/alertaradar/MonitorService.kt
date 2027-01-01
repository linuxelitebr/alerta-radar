package io.github.linuxelitebr.alertaradar

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.linuxelitebr.alertaradar.core.AlertEngine
import io.github.linuxelitebr.alertaradar.core.AlertIndex
import io.github.linuxelitebr.alertaradar.core.Blind
import io.github.linuxelitebr.alertaradar.core.EngineResult
import io.github.linuxelitebr.alertaradar.core.Fix
import io.github.linuxelitebr.alertaradar.core.GpsLoss
import io.github.linuxelitebr.alertaradar.core.Marking
import io.github.linuxelitebr.alertaradar.core.Motion
import io.github.linuxelitebr.alertaradar.core.Speech
import io.github.linuxelitebr.alertaradar.map.MapDownloads
import io.github.linuxelitebr.alertaradar.map.NearbyRoads
import io.github.linuxelitebr.alertaradar.rain.RainWatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Serviço em primeiro plano que lê o GPS e dispara os avisos.
 *
 * Precisa ser iniciado com o app visível: é isso que dá acesso à localização
 * e, no Android 17, ao áudio com a tela apagada.
 */
class MonitorService : Service(), LocationListener {
    private lateinit var scope: CoroutineScope
    private lateinit var speaker: AlertSpeaker
    private lateinit var locationManager: LocationManager
    private lateinit var wakeLock: PowerManager.WakeLock
    private var engine: AlertEngine? = null
    private var roads: NearbyRoads? = null
    private var rain: RainWatch? = null
    private var motion = Motion()
    private var lastFixAt = 0L
    private var loss = GpsLoss(0)
    private var shownGps: GpsStatus? = null
    private var audibleAt = 0L
    private var mutedWarned = false
    private var confirmingStop = false
    private var stopping = false
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        when (intent?.action) {
            ACTION_START -> if (!Monitor.state.value.running) start()
            ACTION_STOP -> stop()
            ACTION_ASK_STOP -> if (Monitor.state.value.running) confirmStop() else stopSelf()
            ACTION_KEEP -> if (Monitor.state.value.running) showNotification() else stopSelf()
            // Recriado pelo sistema: sem o app visível, o Android não libera o GPS. Avisa em vez de falhar calado.
            null -> if (!Monitor.state.value.running) warnInterrupted()
        }
        return START_STICKY
    }

    /** Encerra a leitura na hora, mas espera a fala terminar para sair. */
    private fun stop() {
        if (!Monitor.state.value.running) {
            stopSelf()
            return
        }
        locationManager.removeUpdates(this)
        stopRain()
        scope.coroutineContext.cancelChildren()
        Monitor.state.value = MonitorState()
        Monitor.lastFix = null
        stopping = true
        speaker.setPulse(null)
        showNotification()
        val pending = PendingPoints.get(this).points.value.isNotEmpty()
        speaker.announce(getString(if (pending) R.string.spoken_stopped_pending else R.string.spoken_stopped))
        scope.launch {
            delay(if (pending) STOP_LONG_SPEECH_MS else STOP_SPEECH_MS)
            // Com o número, o Android não descarta um pedido de iniciar que chegou neste instante.
            stopSelf(lastStartId)
        }
    }

    private fun confirmStop() {
        confirmingStop = true
        updateNotification()
        scope.launch {
            delay(CONFIRM_STOP_MS)
            if (confirmingStop) showNotification()
        }
    }

    private fun showNotification() {
        confirmingStop = false
        updateNotification()
    }

    private fun start() {
        // Reinício enquanto a fala de encerramento ainda tocava.
        release()
        stopping = false
        confirmingStop = false
        createChannels()
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, notification(GpsStatus.SEARCHING), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } catch (_: RuntimeException) {
            // SecurityException ou ForegroundServiceStartNotAllowedException, conforme a versão.
            Monitor.state.value = MonitorState(startFailed = true)
            stopSelf()
            return
        }
        BluetoothReminder.cancel(this)
        cancelProblem(NOTIFICATION_INTERRUPTED_ID)
        acquire()
        @Suppress("WakelockTimeout") // Vale enquanto o usuário mantiver os alertas ligados; onDestroy libera.
        wakeLock.acquire()

        engine = null
        motion = Motion()
        shownGps = null
        lastFixAt = SystemClock.elapsedRealtime()
        loss = GpsLoss(lastFixAt)
        audibleAt = lastFixAt
        mutedWarned = false
        Monitor.state.value = MonitorState(running = true, volumeLow = isVolumeLow(this))
        val settings = Settings.get(this)
        val repository = AlertRepository.get(this)
        scope.launch { repository.load() }
        scope.launch { PendingPoints.get(this@MonitorService).load() }
        scope.launch {
            repository.data.filterNotNull().collect { engine = newEngine(it.index) }
        }
        val nearby = NearbyRoads(MapDownloads.get(this).store).also { roads = it }
        scope.launch { nearby.load { loaded -> engine?.roads = loaded } }
        scope.launch { settings.current.collect { engine?.config = it.alerts } }
        scope.launch {
            settings.current.map { it.rainChance }.distinctUntilChanged().collect { on ->
                stopRain()
                if (on) rain = RainWatch(applicationContext, scope, speaker)
            }
        }
        scope.launch { watch() }
        requestLocation()
    }

    /** O que [release] devolve. */
    private fun acquire() {
        scope = MainScope()
        speaker = AlertSpeaker.acquire(this)
        locationManager = applicationContext.getSystemService(LocationManager::class.java)
        wakeLock = applicationContext.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "alertaradar:monitor")
    }

    @SuppressLint("MissingPermission") // Verificada em hasPreciseLocation, que o lint não reconhece.
    private fun requestLocation() {
        if (!hasPreciseLocation(this)) {
            Monitor.state.value = MonitorState(startFailed = true)
            stopSelf()
            return
        }
        if (LocationManager.GPS_PROVIDER !in locationManager.allProviders) {
            setGps(GpsStatus.DISABLED)
            return
        }
        locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, this, Looper.getMainLooper())
        if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) setGps(GpsStatus.DISABLED)
    }

    override fun onLocationChanged(location: Location) {
        lastFixAt = SystemClock.elapsedRealtime()
        val fix = motion.fix(
            latitude = location.latitude,
            longitude = location.longitude,
            speedMps = if (location.hasSpeed()) location.speed.toDouble() else null,
            bearing = if (location.hasBearing()) location.bearing.toDouble() else null,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy.toDouble() else 0.0,
            at = location.elapsedRealtimeNanos / 1_000_000,
        )
        Monitor.lastFix = Monitor.LastFix(fix, lastFixAt)
        val result = evaluate(fix)
        if (result == null) {
            // Base ainda carregando, ou erro nas regras: sem avaliar, dizer "nada à frente" seria falso.
            if (lastFixAt - loss.lastUsableAt > GPS_TIMEOUT_MS) setGps(GpsStatus.SEARCHING)
            return
        }
        if (result.blind == Blind.IMPRECISE) {
            setGps(GpsStatus.IMPRECISE)
            return
        }
        // Um aviso de radar já na primeira posição vale como confirmação e não pode esperar.
        if (loss.isFirstFix && !loss.isSpoken && result.events.isEmpty()) speaker.announce(getString(R.string.spoken_started))
        loss.onUsable(lastFixAt)
        val precise = Marking.isPrecise(fix)
        result.events.forEach { speaker.announce(Speech.of(it, fix.speedMps)) }
        speaker.setPulse(result.proximity)
        Monitor.state.update {
            it.copy(
                waitingToMove = result.blind == Blind.NO_HEADING,
                speedKmh = fix.speedKmh.roundToInt(),
                ahead = result.ahead,
                overLimit = result.overLimit,
                stoppedAt = Position(fix.latitude, fix.longitude).takeIf {
                    fix.speedKmh <= STOPPED_KMH && precise
                },
                canMark = precise,
            )
        }
        setGps(GpsStatus.OK)
        // Por último: nada da chuva pode passar na frente de um radar.
        rain?.onFix(
            fix,
            calm = result.events.isEmpty() && result.proximity == null && result.ahead.none { it.announced },
        )
    }

    private fun stopRain() {
        rain?.stop()
        rain = null
    }

    private fun newEngine(index: AlertIndex) =
        AlertEngine(index, Settings.get(this).current.value.alerts).also { it.roads = roads?.current }

    /** Um erro nas regras não pode encerrar o app em movimento: recomeça do zero na próxima posição. */
    private fun evaluate(fix: Fix): EngineResult? = try {
        roads?.moved(fix)
        engine?.update(fix)
    } catch (e: RuntimeException) {
        Log.e("AlertaRadar", "Falha ao avaliar a posição", e)
        // Se o erro veio das vias do mapa, ele se repetiria a cada posição.
        roads?.disable()
        AlertRepository.get(this).data.value?.let { engine = newEngine(it.index) }
        null
    }

    override fun onProviderEnabled(provider: String) = setGps(GpsStatus.SEARCHING)
    override fun onProviderDisabled(provider: String) {
        setGps(GpsStatus.DISABLED)
        speakGpsLoss(certain = true)
    }

    @Deprecated("Chamado apenas até o Android 9; sem implementação padrão nessas versões")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    private suspend fun watch() {
        while (currentCoroutineContext().isActive) {
            delay(1_000)
            val now = SystemClock.elapsedRealtime()
            val receiving = Monitor.state.value.gps.let { it == GpsStatus.OK || it == GpsStatus.IMPRECISE }
            if (receiving && now - lastFixAt > GPS_TIMEOUT_MS) setGps(GpsStatus.SEARCHING)
            speakGpsLoss()
            Monitor.state.update { it.copy(volumeLow = isVolumeLow(this@MonitorService)) }
            checkMuted(now)
        }
    }

    /** Com outro app na tela, só uma notificação mostra que não sai som nenhum. Trocar de saída de áudio zera por instantes. */
    private fun checkMuted(now: Long) {
        if (!isMuted(this)) {
            audibleAt = now
            if (mutedWarned) cancelProblem(NOTIFICATION_MUTED_ID)
            mutedWarned = false
        } else if (!mutedWarned && now - audibleAt > MUTED_MS) {
            mutedWarned = true
            notifyProblem(NOTIFICATION_MUTED_ID, R.string.notification_muted, R.string.notification_muted_detail)
        }
    }

    private fun speakGpsLoss(certain: Boolean = false) {
        if (!Settings.get(this).current.value.gpsLossWarning) return
        if (!loss.isDue(SystemClock.elapsedRealtime(), certain)) return
        val text = when {
            Monitor.state.value.gps == GpsStatus.IMPRECISE -> R.string.spoken_gps_imprecise
            mayBeSavingBattery() -> R.string.spoken_gps_saving
            else -> R.string.spoken_gps_lost
        }
        speaker.announce(Speech.status(getString(text)))
    }

    /** Com a economia de bateria e a tela apagada, o Android costuma desligar o GPS. */
    private fun mayBeSavingBattery(): Boolean {
        val power = getSystemService(PowerManager::class.java)
        return power.isPowerSaveMode && !power.isInteractive
    }

    private fun setGps(status: GpsStatus) {
        Monitor.state.update {
            if (status == GpsStatus.OK) it.copy(gps = status)
            else it.copy(
                gps = status, waitingToMove = false, speedKmh = 0,
                ahead = emptyList(), overLimit = null, stoppedAt = null, canMark = false,
            )
        }
        if (status != GpsStatus.OK) speaker.setPulse(null)
        if (status == GpsStatus.OK && loss.recovered()) {
            speaker.announce(Speech.status(getString(R.string.spoken_gps_back)))
        }
        if (shownGps != status) {
            shownGps = status
            updateNotification()
        }
    }

    private fun release() {
        if (!::scope.isInitialized || !scope.isActive) return
        stopRain()
        scope.cancel()
        roads = null
        cancelProblem(NOTIFICATION_MUTED_ID)
        locationManager.removeUpdates(this)
        speaker.setPulse(null)
        speaker.release()
        if (wakeLock.isHeld) wakeLock.release()
    }

    override fun onDestroy() {
        if (::scope.isInitialized) {
            release()
            Monitor.state.update { MonitorState(startFailed = it.startFailed) }
            Monitor.lastFix = null
        }
        super.onDestroy()
    }

    private fun updateNotification() = getSystemService(NotificationManager::class.java)
        .notify(NOTIFICATION_ID, notification(Monitor.state.value.gps))

    private fun createChannels() {
        getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_PROBLEM, getString(R.string.channel_problem), NotificationManager.IMPORTANCE_HIGH),
            ),
        )
    }

    private fun openApp() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun notification(gps: GpsStatus) = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(getString(R.string.app_name))
        .setContentText(
            getString(
                when {
                    stopping -> R.string.spoken_stopped
                    confirmingStop -> R.string.notification_confirm_stop
                    gps == GpsStatus.OK -> R.string.notification_running
                    gps == GpsStatus.IMPRECISE -> R.string.gps_imprecise
                    gps == GpsStatus.SEARCHING -> R.string.notification_searching
                    else -> R.string.gps_off
                },
            ),
        )
        .setContentIntent(openApp())
        .setOngoing(true)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .apply {
            if (stopping) return@apply
            if (confirmingStop) {
                addAction(action(R.string.stop_confirm, ACTION_STOP))
                addAction(action(R.string.keep_running, ACTION_KEEP))
            } else {
                addAction(action(R.string.stop, ACTION_ASK_STOP))
            }
        }
        .build()

    private fun action(label: Int, action: String) = NotificationCompat.Action(
        0, getString(label), PendingIntent.getService(this, 1, intent(this, action), PendingIntent.FLAG_IMMUTABLE),
    )

    /** A notificação passa despercebida com o celular guardado ou com outro app na tela. Por isso, também por voz. */
    private fun warnInterrupted() {
        createChannels()
        notifyProblem(NOTIFICATION_INTERRUPTED_ID, R.string.notification_interrupted, R.string.notification_interrupted_detail)
        release()
        acquire()
        wakeLock.acquire(INTERRUPTED_SPEECH_MS)
        speaker.announce(Speech.status(getString(R.string.spoken_interrupted)))
        scope.launch {
            delay(INTERRUPTED_SPEECH_MS)
            stopSelf(lastStartId)
        }
    }

    private fun cancelProblem(id: Int) = getSystemService(NotificationManager::class.java).cancel(id)

    private fun notifyProblem(id: Int, title: Int, detail: Int) {
        val notification = NotificationCompat.Builder(this, CHANNEL_PROBLEM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(title))
            .setContentText(getString(detail))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(id, notification)
    }

    companion object {
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        private const val ACTION_ASK_STOP = "ask_stop"
        private const val ACTION_KEEP = "keep"
        private const val CHANNEL = "monitor"
        private const val CHANNEL_PROBLEM = "problem"
        private const val NOTIFICATION_ID = 1
        private const val NOTIFICATION_INTERRUPTED_ID = 2
        private const val NOTIFICATION_MUTED_ID = 4

        /** Só na tela. Distância e velocidade paradas enganam, mas uma ou duas posições perdidas são comuns. */
        private const val GPS_TIMEOUT_MS = 4_000L
        private const val STOP_SPEECH_MS = 3_500L
        private const val STOP_LONG_SPEECH_MS = 6_500L
        private const val MUTED_MS = 5_000L

        /** Inclui o tempo de conectar ao sintetizador, que também pode ter sido encerrado. */
        private const val INTERRUPTED_SPEECH_MS = 15_000L
        private const val CONFIRM_STOP_MS = 8_000L
        private const val LOW_VOLUME = 0.25
        const val STOPPED_KMH = 5

        /** Os avisos usam o volume de mídia; abaixo disso dificilmente se ouvem com o veículo andando. */
        fun isVolumeLow(context: Context): Boolean {
            val audio = context.getSystemService(AudioManager::class.java)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            return audio.getStreamVolume(AudioManager.STREAM_MUSIC) < max * LOW_VOLUME
        }

        /** Também no Não perturbe com silêncio total, em que o Android zera a mídia. */
        fun isMuted(context: Context) =
            context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC) == 0

        fun raiseVolume(context: Context) {
            val audio = context.getSystemService(AudioManager::class.java)
            val target = (audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 0.7).roundToInt()
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            } catch (e: SecurityException) {
                Log.w("AlertaRadar", "O modo Não perturbe impede mudar o volume", e)
            }
        }

        fun intent(context: Context, action: String): Intent =
            Intent(context, MonitorService::class.java).setAction(action)

        fun start(context: Context) = try {
            ContextCompat.startForegroundService(context, intent(context, ACTION_START))
        } catch (e: IllegalStateException) {
            // Pedido feito com o app já fora da tela.
            Log.w("AlertaRadar", "O Android recusou o serviço", e)
            Monitor.state.value = MonitorState(startFailed = true)
        }

        fun hasPreciseLocation(context: Context) = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }
}
