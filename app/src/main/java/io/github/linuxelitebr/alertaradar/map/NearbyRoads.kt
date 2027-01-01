package io.github.linuxelitebr.alertaradar.map

import android.util.Log
import io.github.linuxelitebr.alertaradar.core.Fix
import io.github.linuxelitebr.alertaradar.core.map.MapSet
import io.github.linuxelitebr.alertaradar.core.map.MapStore
import io.github.linuxelitebr.alertaradar.core.road.RoadSource
import io.github.linuxelitebr.alertaradar.core.road.Roads
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext

/**
 * Mantém na memória as vias em volta do carro, lidas em segundo plano do mapa baixado. Sem mapa, não faz nada.
 * Tudo fora da leitura roda na thread dos alertas.
 */
class NearbyRoads(private val store: MapStore) {
    /** null até a primeira leitura, sem mapa ou depois de uma falha. */
    var current: Roads? = null
        private set

    private val positions = Channel<Fix>(Channel.CONFLATED)

    fun moved(fix: Fix) {
        positions.trySend(fix)
    }

    /** Os alertas seguem sem o mapa. */
    fun disable() {
        current = null
        positions.close()
    }

    /** Roda enquanto os alertas estão ligados, e fecha os arquivos ao ser cancelado. */
    suspend fun load(loaded: (Roads) -> Unit) {
        var maps: MapSet? = null
        try {
            withContext(Dispatchers.IO) { maps = store.open() }
            val source = maps?.takeIf { it.hasCountry }?.let(::RoadSource) ?: return
            for (fix in positions) {
                if (!source.needsReload(fix.latitude, fix.longitude)) continue
                val roads = withContext(Dispatchers.IO) { source.load(fix.latitude, fix.longitude) }
                current = roads
                loaded(roads)
            }
        } catch (e: RuntimeException) {
            if (e is CancellationException) throw e
            Log.e("AlertaRadar", "Falha ao ler as vias do mapa", e)
            disable()
        } finally {
            maps?.close()
        }
    }
}
