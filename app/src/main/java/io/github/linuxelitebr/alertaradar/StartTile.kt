package io.github.linuxelitebr.alertaradar

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Botão das Configurações rápidas. Liga os alertas abrindo o app, porque o Android só libera o GPS com ele visível.
 * Com os alertas ligados, só abre o painel: parar continua exigindo o toque longo.
 */
class StartTile : TileService() {
    private var scope: CoroutineScope? = null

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
        val tile = qsTile ?: return
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = getString(if (running) R.string.tile_on else R.string.tile_off)
        }
        tile.updateTile()
    }

    override fun onClick() {
        if (isLocked) unlockAndRun(::open) else open()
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
