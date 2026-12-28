package io.github.linuxelitebr.alertaradar

import android.content.Context
import android.net.Uri
import io.github.linuxelitebr.alertaradar.core.AlertIndex
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.CsvParser
import io.github.linuxelitebr.alertaradar.core.ParseResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** [importedAt] é null quando a base veio no APK. */
class AlertData(val index: AlertIndex, val importedAt: Long?) {
    val countByType: Map<AlertType, Int> = index.points.groupingBy { it.type }.eachCount()
}

sealed interface ImportResult {
    data class Success(val points: Int, val skipped: Int) : ImportResult
    data object NoValidPoints : ImportResult
    data object Unreadable : ImportResult
}

/** Base em uso: o arquivo importado pelo usuário ou, na falta dele, o que veio no APK. */
class AlertRepository private constructor(private val context: Context) {
    private val file = File(context.filesDir, "alertas.csv")
    private val mutex = Mutex()
    private val state = MutableStateFlow<AlertData?>(null)

    /** null enquanto a base ainda não foi carregada. */
    val data: StateFlow<AlertData?> = state.asStateFlow()

    suspend fun load() = mutex.withLock {
        if (state.value == null) state.value = withContext(Dispatchers.IO) { AlertData(AlertIndex(readStored().points), importDate()) }
    }

    suspend fun import(uri: Uri): ImportResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val temporary = File(context.cacheDir, "importando.csv")
            try {
                val input = context.contentResolver.openInputStream(uri) ?: return@withContext ImportResult.Unreadable
                input.use { source -> temporary.outputStream().use { source.copyTo(it) } }
                val result = temporary.reader().use(CsvParser::parse)
                if (result.points.isEmpty()) return@withContext ImportResult.NoValidPoints
                if (!temporary.renameTo(file)) return@withContext ImportResult.Unreadable
                state.value = AlertData(AlertIndex(result.points), importDate())
                ImportResult.Success(result.points.size, result.skippedLines)
            } catch (_: IOException) {
                ImportResult.Unreadable
            } catch (_: SecurityException) {
                ImportResult.Unreadable
            } finally {
                temporary.delete()
            }
        }
    }

    private fun importDate(): Long? = if (file.isFile) file.lastModified() else null

    private fun readStored(): ParseResult = try {
        val stream = if (file.isFile) file.inputStream() else context.assets.open("alertas.csv")
        stream.reader().use(CsvParser::parse)
    } catch (_: FileNotFoundException) {
        ParseResult(emptyList(), 0)
    }

    companion object {
        @Volatile private var instance: AlertRepository? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: AlertRepository(context.applicationContext).also { instance = it }
        }
    }
}
