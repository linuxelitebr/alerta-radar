package io.github.linuxelitebr.alertaradar

import android.util.Log
import io.github.linuxelitebr.alertaradar.core.Releases
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

sealed interface UpdateStatus {
    data object Checking : UpdateStatus
    data object Current : UpdateStatus
    data class Available(val version: String) : UpdateStatus
    data object Failed : UpdateStatus
}

/** Verifica se há versão nova, só quando o usuário pede. [latest] devolve a última publicada, ou null se não deu. */
class UpdateCheck(
    private val scope: CoroutineScope,
    private val installed: String,
    private val latest: suspend () -> String?,
    private val onChecked: () -> Unit,
) {
    private val state = MutableStateFlow<UpdateStatus?>(null)
    private var job: Job? = null

    /** null quando não há nada a mostrar. */
    val status: StateFlow<UpdateStatus?> = state.asStateFlow()

    fun start() {
        if (job?.isActive == true) return
        state.value = UpdateStatus.Checking
        job = scope.launch {
            val version = latest()
            if (version != null) onChecked()
            state.value = when {
                version == null -> UpdateStatus.Failed
                Releases.isNewer(version, installed) -> UpdateStatus.Available(version)
                else -> UpdateStatus.Current
            }
        }
    }

    fun close() {
        job?.cancel()
        state.value = null
    }
}

/**
 * O endereço da última versão desvia para o dela, com o número no fim. Ler só o desvio dispensa a API do GitHub,
 * que limita as consultas por IP, e nas redes móveis muita gente divide o mesmo.
 */
suspend fun latestRelease(address: String): String? = withContext(Dispatchers.IO) {
    try {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "HEAD"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            // O padrão do Android informaria o modelo do aparelho.
            connection.setRequestProperty("User-Agent", "AlertaRadar")
            Releases.versionFrom(connection.getHeaderField("Location"))
        } finally {
            connection.disconnect()
        }
    } catch (e: IOException) {
        Log.w("AlertaRadar", "Não verificou a versão", e)
        null
    }
}

private const val TIMEOUT_MS = 10_000
