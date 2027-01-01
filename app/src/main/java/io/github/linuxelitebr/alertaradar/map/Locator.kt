package io.github.linuxelitebr.alertaradar.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import io.github.linuxelitebr.alertaradar.Position

/** Descobre onde a pessoa está, uma vez, a pedido dela. A posição fica só na memória. */
class Locator(
    private val context: Context,
    private val onFound: (Position) -> Unit,
    private val onFailure: () -> Unit,
    private val onSearching: (Boolean) -> Unit,
) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var searching: CancellationSignal? = null

    /** Quem chama já conferiu a permissão. Sem [asked], uma falha passa em silêncio. */
    @SuppressLint("MissingPermission")
    fun find(asked: Boolean) {
        val providers = manager.getProviders(true)
        val recent = providers.mapNotNull(manager::getLastKnownLocation)
            .maxByOrNull(Location::getElapsedRealtimeNanos)
            ?.takeIf { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < RECENT_NANOS }
        if (recent != null) {
            onFound(Position(recent.latitude, recent.longitude))
            return
        }
        val provider = PREFERRED.firstOrNull(providers::contains)
        if (provider == null) {
            if (asked) onFailure()
            return
        }
        stop()
        onSearching(true)
        val signal = CancellationSignal().also { searching = it }
        LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) { location ->
            if (searching !== signal) return@getCurrentLocation
            stop()
            if (location == null) {
                if (asked) onFailure()
            } else onFound(Position(location.latitude, location.longitude))
        }
    }

    /** Sem isto, o GPS continuaria ligado com o app fora da tela. */
    fun stop() {
        searching?.cancel()
        searching = null
        onSearching(false)
    }

    companion object {
        val PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

        /** Para o mapa, a aproximada serve. */
        fun isAllowed(context: Context) = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

        private const val RECENT_NANOS = 2 * 60 * 1_000_000_000L
        private val PREFERRED = listOf("fused", LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    }
}
