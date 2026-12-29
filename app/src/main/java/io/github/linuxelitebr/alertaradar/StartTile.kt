package io.github.linuxelitebr.alertaradar

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Botão das Configurações rápidas. Liga os alertas abrindo o app, porque o Android só libera o GPS com ele visível.
 * Para desligar são dois toques: um esbarrão não pode deixar o motorista sem alertas.
 */
class StartTile : TileService() {
    private var scope: CoroutineScope? = null
    private var askedAt = 0L
    private var asking: Job? = null

    override fun onStartListening() {
        scope?.cancel()
        scope = MainScope().also { scope ->
            scope.launch { Monitor.state.map { it.running }.distinctUntilChanged().collect(::show) }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
    }

    override fun onDestroy() {
        scope?.cancel()
        super.onDestroy()
    }

    private fun show(running: Boolean) {
        askedAt = 0
        asking?.cancel()
        val tile = qsTile ?: return
        tile.label = getString(R.string.app_name)
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = getString(if (running) R.string.tile_on else R.string.tile_off)
        }
        tile.updateTile()
    }

    override fun onClick() {
        if (Monitor.state.value.running) {
            if (SystemClock.elapsedRealtime() - askedAt < CONFIRM_MS) {
                startService(MonitorService.intent(this, MonitorService.ACTION_STOP))
            } else {
                askToStop()
            }
            return
        }
        if (isLocked) unlockAndRun(::open) else open()
    }

    private fun askToStop() {
        askedAt = SystemClock.elapsedRealtime()
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_ask)
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = getString(R.string.tile_again)
        tile.updateTile()
        asking?.cancel()
        asking = scope?.launch {
            delay(CONFIRM_MS)
            show(Monitor.state.value.running)
        }
    }

    private companion object {
        const val CONFIRM_MS = 5_000L
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // Única opção até o Android 13.
    private fun open() {
        val intent = MainActivity.startIntent(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 2, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
