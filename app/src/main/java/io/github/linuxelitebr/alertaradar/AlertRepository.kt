package io.github.linuxelitebr.alertaradar

import android.content.Context
import android.net.Uri
import android.util.Log
import io.github.linuxelitebr.alertaradar.core.AlertIndex
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.CsvParser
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
import java.io.InputStream

/** [importedAt] é null quando a base veio no APK. */
class AlertData(val index: AlertIndex, val importedAt: Long?) {
    val countByType: Map<AlertType, Int> = index.points.groupingBy { it.type }.eachCount()
}

sealed interface ImportResult {
    data class Success(val points: Int, val skipped: Int, val missing: List<AlertType>) : ImportResult
    data object NoValidPoints : ImportResult
    data object TooLarge : ImportResult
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
        if (state.value == null) state.value = withContext(Dispatchers.IO) { readStored() }
    }

    suspend fun import(uri: Uri): ImportResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val temporary = File(context.cacheDir, "importando.csv")
            try {
                val input = context.contentResolver.openInputStream(uri) ?: return@withContext ImportResult.Unreadable
                if (!input.use { copyLimited(it, temporary) }) return@withContext ImportResult.TooLarge
                val result = temporary.reader().use(CsvParser::parse)
                if (result.points.isEmpty()) return@withContext ImportResult.NoValidPoints
                if (!temporary.renameTo(file)) return@withContext ImportResult.Unreadable
                state.value = AlertData(AlertIndex(result.points), importDate())
                ImportResult.Success(result.points.size, result.skippedLines, missingTypes(result.points))
            } catch (_: IOException) {
                ImportResult.Unreadable
            } catch (e: RuntimeException) {
                // O arquivo vem de outro app, que pode falhar de qualquer jeito (SecurityException e outras).
                Log.w(TAG, "Importação falhou", e)
                ImportResult.Unreadable
            } finally {
                temporary.delete()
            }
        }
    }

    private fun missingTypes(points: List<AlertPoint>): List<AlertType> {
        val present = points.mapTo(HashSet()) { it.type }
        return AlertType.entries.filter { it != AlertType.OTHER && it !in present }
    }

    private fun importDate(): Long? = if (file.isFile) file.lastModified() else null

    /** Devolve false se o arquivo passa do limite, sem ler o resto. */
    private fun copyLimited(source: InputStream, target: File): Boolean = target.outputStream().use { output ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = source.read(buffer)
            if (count < 0) return@use true
            total += count
            if (total > MAX_IMPORT_BYTES) return@use false
            output.write(buffer, 0, count)
        }
        @Suppress("UNREACHABLE_CODE")
        true
    }

    /** Uma base importada ilegível ou sem pontos não pode esconder a que veio no APK. */
    private fun readStored(): AlertData {
        if (file.isFile) {
            val points = parse { file.inputStream() }
            if (points.isNotEmpty()) return AlertData(AlertIndex(points), importDate())
        }
        val bundled = BUNDLED_NAMES.firstNotNullOfOrNull { name -> parse { context.assets.open(name) }.ifEmpty { null } }
        return AlertData(AlertIndex(bundled.orEmpty()), null)
    }

    private fun parse(open: () -> InputStream): List<AlertPoint> = try {
        open().reader().use(CsvParser::parse).points
    } catch (_: FileNotFoundException) {
        emptyList() // O APK público não traz base.
    } catch (e: IOException) {
        Log.w(TAG, "Base ilegível", e)
        emptyList()
    }

    companion object {
        private const val TAG = "AlertaRadar"
        /** Nomes aceitos em dados-locais/, num build pessoal. O segundo é o do arquivo baixado do MapaRadar. */
        private val BUNDLED_NAMES = listOf("alertas.csv", "maparadar.csv.xls", "maparadar.csv")
        private const val MAX_IMPORT_BYTES = 20L * 1024 * 1024

        @Volatile private var instance: AlertRepository? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: AlertRepository(context.applicationContext).also { instance = it }
        }
    }
}
