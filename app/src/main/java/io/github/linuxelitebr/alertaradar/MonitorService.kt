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
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.linuxelitebr.alertaradar.core.AlertEngine
import io.github.linuxelitebr.alertaradar.core.AlertEvent
import io.github.linuxelitebr.alertaradar.core.Fix
import io.github.linuxelitebr.alertaradar.core.Phrases
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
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
    private var lastFixAt = 0L
    private var shownGps: GpsStatus? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> if (!Monitor.state.value.running) start()
            ACTION_STOP -> stopSelf()
            ACTION_TEST -> if (Monitor.state.value.running) {
                scope.launch {
                    delay(5_000)
                    speaker.announce(getString(R.string.test_phrase))
                }
            } else {
                stopSelf()
            }
            // Recriado pelo sistema: sem o app visível, o Android não libera o GPS. Avisa em vez de falhar calado.
            null -> {
                notifyInterrupted()
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun start() {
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
        scope = MainScope()
        speaker = AlertSpeaker(this)
        locationManager = getSystemService(LocationManager::class.java)
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "alertaradar:monitor")
        @Suppress("WakelockTimeout") // Vale enquanto o usuário mantiver os alertas ligados; onDestroy libera.
        wakeLock.acquire()

        Monitor.state.value = MonitorState(running = true)
        val settings = Settings.get(this)
        val repository = AlertRepository.get(this)
        scope.launch { repository.load() }
        scope.launch {
            repository.data.filterNotNull().collect { engine = AlertEngine(it.index, settings.config.value) }
        }
        scope.launch { settings.config.collect { engine?.config = it } }
        scope.launch { watchGps() }
        requestLocation()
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
        val fix = Fix(
            latitude = location.latitude,
            longitude = location.longitude,
            speedMps = if (location.hasSpeed()) location.speed.toDouble() else 0.0,
            bearing = if (location.hasBearing()) location.bearing.toDouble() else null,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy.toDouble() else 0.0,
        )
        val result = engine?.update(fix)
        result?.events?.forEach { speaker.announce(Phrases.of(it), urgent = it is AlertEvent.SlowDown) }
        Monitor.state.update {
            it.copy(
                speedKmh = fix.speedKmh.roundToInt(),
                ahead = result?.ahead.orEmpty(),
                overLimit = result?.overLimit,
            )
        }
        setGps(GpsStatus.OK)
    }

    override fun onProviderEnabled(provider: String) = setGps(GpsStatus.SEARCHING)
    override fun onProviderDisabled(provider: String) = setGps(GpsStatus.DISABLED)

    @Deprecated("Chamado apenas até o Android 9; sem implementação padrão nessas versões")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    private suspend fun watchGps() {
        while (scope.isActive) {
            delay(2_000)
            val lost = SystemClock.elapsedRealtime() - lastFixAt > GPS_TIMEOUT_MS
            if (lost && Monitor.state.value.gps == GpsStatus.OK) setGps(GpsStatus.SEARCHING)
        }
    }

    private fun setGps(status: GpsStatus) {
        Monitor.state.update {
            if (status == GpsStatus.OK) it.copy(gps = status)
            else it.copy(gps = status, speedKmh = 0, ahead = emptyList(), overLimit = null)
        }
        if (shownGps != status) {
            shownGps = status
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(status))
        }
    }

    override fun onDestroy() {
        if (::scope.isInitialized) {
            scope.cancel()
            locationManager.removeUpdates(this)
            speaker.close()
            if (wakeLock.isHeld) wakeLock.release()
            Monitor.state.update { MonitorState(startFailed = it.startFailed) }
        }
        super.onDestroy()
    }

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
                when (gps) {
                    GpsStatus.OK -> R.string.notification_running
                    GpsStatus.SEARCHING -> R.string.notification_searching
                    GpsStatus.DISABLED -> R.string.notification_gps_off
                },
            ),
        )
        .setContentIntent(openApp())
        .setOngoing(true)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .addAction(
            0, getString(R.string.stop),
            PendingIntent.getService(this, 1, intent(this, ACTION_STOP), PendingIntent.FLAG_IMMUTABLE),
        )
        .build()

    private fun notifyInterrupted() {
        createChannels()
        val notification = NotificationCompat.Builder(this, CHANNEL_PROBLEM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_interrupted))
            .setContentText(getString(R.string.notification_interrupted_detail))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_PROBLEM_ID, notification)
    }

    companion object {
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        const val ACTION_TEST = "test"
        private const val CHANNEL = "monitor"
        private const val CHANNEL_PROBLEM = "problem"
        private const val NOTIFICATION_ID = 1
        private const val NOTIFICATION_PROBLEM_ID = 2
        private const val GPS_TIMEOUT_MS = 8_000L

        fun intent(context: Context, action: String): Intent =
            Intent(context, MonitorService::class.java).setAction(action)

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, intent(context, ACTION_START))

        fun hasPreciseLocation(context: Context) = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }
}
