package io.github.linuxelitebr.alertaradar

import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import io.github.linuxelitebr.alertaradar.core.Marking
import io.github.linuxelitebr.alertaradar.core.PendingFormat
import io.github.linuxelitebr.alertaradar.core.PendingPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Pontos marcados em movimento, ainda sem tipo. Gravados na hora: o app pode fechar antes de o carro parar. */
class PendingPoints @VisibleForTesting internal constructor(private val context: Context) {
    private val file = File(context.filesDir, "pontos-pendentes.csv")
    private val mutex = Mutex()
    private val state = MutableStateFlow(emptyList<PendingPoint>())
    private var loaded = false

    /** Do mais antigo ao mais novo. Vazia até [load]. */
    val points: StateFlow<List<PendingPoint>> = state.asStateFlow()

    suspend fun load() {
        change { it }
    }

    /** Devolve false só se não gravou. Um toque repetido já está guardado. */
    suspend fun add(point: PendingPoint) = change { if (Marking.isRepeat(point, it)) it else it + point }

    suspend fun remove(point: PendingPoint) = change { it - point }

    /** Termina mesmo se a tela fechar no meio. Troca o arquivo de uma vez, para uma falha não apagar os outros. */
    private suspend fun change(edit: (List<PendingPoint>) -> List<PendingPoint>): Boolean =
        withContext(NonCancellable + Dispatchers.IO) {
            mutex.withLock {
                try {
                    if (!loaded) {
                        state.value = if (file.isFile) PendingFormat.parse(file.readText()) else emptyList()
                        loaded = true
                    }
                    val old = state.value
                    val new = edit(old)
                    if (new == old) return@withLock true
                    val temporary = File(context.filesDir, "pontos-pendentes.tmp")
                    temporary.writeText(PendingFormat.format(new))
                    if (!temporary.renameTo(file)) return@withLock false
                    state.value = new
                    true
                } catch (e: IOException) {
                    Log.w("AlertaRadar", "Não gravou os pontos pendentes", e)
                    false
                }
            }
        }

    companion object {
        @Volatile private var instance: PendingPoints? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: PendingPoints(context.applicationContext).also { instance = it }
        }
    }
}
