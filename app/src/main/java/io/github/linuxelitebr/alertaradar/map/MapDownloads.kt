package io.github.linuxelitebr.alertaradar.map

import android.content.Context
import android.util.Log
import io.github.linuxelitebr.alertaradar.R
import io.github.linuxelitebr.alertaradar.core.map.InstallResult
import io.github.linuxelitebr.alertaradar.core.map.InstalledMap
import io.github.linuxelitebr.alertaradar.core.map.MapOffer
import io.github.linuxelitebr.alertaradar.core.map.MapStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

data class MapsState(
    val installed: List<InstalledMap> = emptyList(),
    /** null até a pessoa pedir a lista. */
    val offers: List<MapOffer>? = null,
    val listing: Boolean = false,
    /** Sigla do mapa e quanto já baixou, de 0 a 100, ou [WAITING] se outro está na frente. */
    val progress: Map<String, Int> = emptyMap(),
    /** Texto do último problema. */
    val error: Int? = null,
) {
    companion object {
        const val WAITING = -1
    }
}

/** Baixa um mapa por vez, só quando a pessoa pede. Continua se ela sair da página, e para se o app fechar. */
class MapDownloads(val store: MapStore, private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(MapsState())
    val state: StateFlow<MapsState> = mutable.asStateFlow()

    private val oneAtATime = Mutex()
    private val waiting = ConcurrentHashMap<String, Job>()
    private val cancelled = ConcurrentHashMap.newKeySet<String>()

    init {
        scope.launch { refresh() }
    }

    private fun refresh() {
        val installed = store.installed()
        mutable.update { it.copy(installed = installed) }
    }

    fun list() {
        if (state.value.listing) return
        mutable.update { it.copy(listing = true, error = null) }
        scope.launch {
            val offers = try {
                store.catalog()
            } catch (e: IOException) {
                Log.w(TAG, "Lista de mapas", e)
                null
            }
            val error = if (offers == null) R.string.maps_offline else null
            mutable.update { it.copy(listing = false, offers = offers ?: it.offers, error = error) }
        }
    }

    fun download(offer: MapOffer) {
        if (offer.code in state.value.progress) return
        cancelled -= offer.code
        mutable.update { it.copy(progress = it.progress + (offer.code to MapsState.WAITING), error = null) }
        waiting[offer.code] = scope.launch {
            val result = oneAtATime.withLock {
                mutable.update { it.copy(progress = it.progress + (offer.code to 0)) }
                store.install(offer, { offer.code in cancelled }) { bytes ->
                    val percent = (100 * bytes / offer.bytes).toInt().coerceAtMost(100)
                    if (state.value.progress[offer.code] != percent) {
                        mutable.update { it.copy(progress = it.progress + (offer.code to percent)) }
                    }
                }
            }
            // Cancelado com a rede parada, o download termina em erro. Quem desistiu não precisa saber dele.
            val error = if (offer.code in cancelled) null else when (result) {
                InstallResult.DONE, InstallResult.CANCELLED -> null
                InstallResult.NO_CONNECTION -> R.string.maps_offline
                InstallResult.NO_SPACE -> R.string.maps_no_space
                InstallResult.DAMAGED -> R.string.maps_damaged
            }
            refresh()
            mutable.update { it.copy(progress = it.progress - offer.code, error = error ?: it.error) }
        }
    }

    fun dismissError() = mutable.update { it.copy(error = null) }

    fun cancel(code: String) {
        cancelled += code
        // Na fila não há o que interromper: sai dela já, sem esperar a vez.
        if (state.value.progress[code] != MapsState.WAITING) return
        waiting[code]?.cancel()
        mutable.update { it.copy(progress = it.progress - code) }
    }

    fun remove(code: String) {
        scope.launch {
            store.remove(code)
            refresh()
        }
    }

    companion object {
        private const val TAG = "AlertaRadar"

        @Volatile private var instance: MapDownloads? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: run {
                val list = context.getString(R.string.url_maps_list)
                val files = context.getString(R.string.url_maps)
                MapDownloads(
                    MapStore(File(context.applicationContext.filesDir, "mapas")) {
                        fetch((if (it == MapStore.CATALOG) list else files) + it)
                    },
                    CoroutineScope(SupervisorJob() + Dispatchers.IO),
                ).also { instance = it }
            }
        }
    }
}

/** O GitHub desvia para o servidor de arquivos dele, e o HttpURLConnection segue o desvio. */
private fun fetch(address: String): InputStream {
    val connection = URL(address).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        // O padrão do Android informaria o modelo do aparelho.
        connection.setRequestProperty("User-Agent", "AlertaRadar")
        if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
        return object : FilterInputStream(connection.inputStream) {
            // Fechar só o fluxo esperaria o resto do arquivo num download cancelado.
            override fun close() = connection.disconnect()
        }
    } catch (e: IOException) {
        connection.disconnect()
        throw e
    }
}

private const val TIMEOUT_MS = 20_000
