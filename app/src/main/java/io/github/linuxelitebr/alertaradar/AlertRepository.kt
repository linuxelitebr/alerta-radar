package io.github.linuxelitebr.alertaradar

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.VisibleForTesting
import io.github.linuxelitebr.alertaradar.core.AlertIndex
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.CsvParser
import io.github.linuxelitebr.alertaradar.core.Merged
import io.github.linuxelitebr.alertaradar.core.Twins
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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

/**
 * [base] é a importada ou a que veio num APK pessoal; [importedAt] é null nesse segundo caso.
 * [open] soma o OpenStreetMap e os radares de órgãos oficiais, e vem em todo APK. Importar não a substitui.
 * [official] são os pontos de [open] que vieram de órgãos oficiais.
 * [community] vem do repositório, em dados/comunidade.csv, e [personal] foi marcada pelo usuário.
 */
class AlertData private constructor(
    val base: List<AlertPoint>,
    val importedAt: Long?,
    val open: List<AlertPoint>,
    val community: List<AlertPoint>,
    val personal: List<AlertPoint>,
    val official: Set<AlertPoint>,
    private val merged: Merged,
) {
    constructor(
        base: List<AlertPoint>,
        importedAt: Long?,
        open: List<AlertPoint>,
        community: List<AlertPoint>,
        personal: List<AlertPoint>,
        official: Set<AlertPoint> = emptySet(),
    ) : this(base, importedAt, open, community, personal, official, Twins.merge(base, open))

    /** Um ponto pessoal enviado ao repositório volta na base da comunidade; distinct() tira a repetição. */
    val index = AlertIndex(Merged((merged.points + community + personal).distinct(), merged.twins))
    val countByType: Map<AlertType, Int> = index.countByType()

    /** De onde veio um ponto do mapa. Um radar que está nas duas bases vem das duas. */
    fun sources(point: AlertPoint): List<Int> {
        val same = listOfNotNull(point, index.twinOf(point))
        return buildList {
            if (same.any(base::contains)) add(R.string.source_base)
            if (same.any { it in open && it !in official }) add(R.string.source_open)
            if (same.any(official::contains)) add(R.string.source_official)
            if (same.any(community::contains)) add(R.string.source_community)
            if (same.any(personal::contains)) add(R.string.source_mine)
        }
    }

    fun withBase(points: List<AlertPoint>, importedAt: Long?) = AlertData(points, importedAt, open, community, personal, official)

    /** Procurar os pares custa mais que o resto, e marcar um ponto não os muda. */
    fun withPersonal(points: List<AlertPoint>) = AlertData(base, importedAt, open, community, points, official, merged)
}

sealed interface ImportResult {
    data class Success(val points: Int, val skipped: Int, val missing: List<AlertType>) : ImportResult

    /** Nada mudou: o arquivo tem bem menos pontos que a base atual e pode estar incompleto. */
    data class Smaller(val points: Int, val current: Int) : ImportResult
    data object NoValidPoints : ImportResult
    data object TooLarge : ImportResult
    data object Unreadable : ImportResult
}

enum class AddResult { SAVED, DUPLICATE, FAILED }

/** Reúne as quatro origens de pontos. Importar uma base nova não mexe nos pontos do usuário. */
class AlertRepository @VisibleForTesting internal constructor(private val context: Context) {
    private val file = File(context.filesDir, "alertas.csv")
    private val personalFile = File(context.filesDir, "meus-pontos.csv")
    private val mutex = Mutex()
    private val state = MutableStateFlow<AlertData?>(null)

    /** null enquanto a base ainda não foi carregada. */
    val data: StateFlow<AlertData?> = state.asStateFlow()

    suspend fun load() = mutex.withLock {
        if (state.value == null) state.value = withContext(Dispatchers.IO) { readStored() }
    }

    /** Sem [allowSmaller], um arquivo bem menor que a base atual não entra, para a pessoa confirmar antes. */
    suspend fun import(uri: Uri, allowSmaller: Boolean = false): ImportResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val temporary = File(context.cacheDir, "importando.csv")
            try {
                val input = context.contentResolver.openInputStream(uri) ?: return@withContext ImportResult.Unreadable
                if (!input.use { copyLimited(it, temporary) }) return@withContext ImportResult.TooLarge
                val result = temporary.reader().use(CsvParser::parse)
                if (result.points.isEmpty()) return@withContext ImportResult.NoValidPoints
                val current = state.value ?: readStored()
                if (!allowSmaller && result.points.size < current.base.size * SMALLER_SHARE) {
                    return@withContext ImportResult.Smaller(result.points.size, current.base.size)
                }
                if (!temporary.renameTo(file)) return@withContext ImportResult.Unreadable
                state.value = current.withBase(result.points, importDate())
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

    suspend fun addPersonal(point: AlertPoint): AddResult {
        var duplicate = false
        val saved = changePersonal { data ->
            duplicate = data.index.hasSame(point)
            if (duplicate) null else data.personal + point
        }
        return when {
            saved -> AddResult.SAVED
            duplicate -> AddResult.DUPLICATE
            else -> AddResult.FAILED
        }
    }

    suspend fun removePersonal(point: AlertPoint): Boolean = changePersonal { it.personal - point }

    /** Soma os pontos do arquivo aos que já existem. Devolve quantos entraram, ou null se o arquivo não serve. */
    suspend fun importPersonal(uri: Uri): Int? {
        val points = withContext(Dispatchers.IO) {
            val temporary = File(context.cacheDir, "importando-pontos.csv")
            try {
                val input = context.contentResolver.openInputStream(uri) ?: return@withContext null
                if (input.use { copyLimited(it, temporary) }) temporary.reader().use(CsvParser::parse).points else null
            } catch (e: IOException) {
                Log.w(TAG, "Pontos ilegíveis", e)
                null
            } catch (e: RuntimeException) {
                Log.w(TAG, "Pontos ilegíveis", e)
                null
            } finally {
                temporary.delete()
            }
        }
        // Uma base inteira aqui seria engano, e exportá-la depois poderia violar a licença dela.
        if (points.isNullOrEmpty() || points.size > MAX_PERSONAL) return null
        var added = 0
        val saved = changePersonal { data ->
            // distinct(): um arquivo montado à mão pode repetir linhas.
            val new = points.distinct().filterNot(data.index::hasSame)
            added = new.size
            data.personal + new
        }
        return if (saved) added else null
    }

    suspend fun exportPersonal(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val points = state.value?.personal.orEmpty()
        try {
            val output = context.contentResolver.openOutputStream(uri, "wt") ?: return@withContext false
            output.use { it.write(CsvParser.format(points).toByteArray()) }
            true
        } catch (e: IOException) {
            Log.w(TAG, "Exportação falhou", e)
            false
        } catch (e: RuntimeException) {
            Log.w(TAG, "Exportação falhou", e)
            false
        }
    }

    /** Grava num arquivo temporário e troca: uma falha no meio não pode apagar os pontos do usuário. */
    private suspend fun changePersonal(change: (AlertData) -> List<AlertPoint>?): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val current = state.value ?: readStored()
            val personal = change(current) ?: return@withContext false
            try {
                val temporary = File(context.filesDir, "meus-pontos.tmp")
                temporary.writeText(CsvParser.format(personal))
                if (!temporary.renameTo(personalFile)) return@withContext false
            } catch (e: IOException) {
                Log.w(TAG, "Não gravou os pontos", e)
                return@withContext false
            }
            state.value = current.withPersonal(personal)
            true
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
    private suspend fun readStored(): AlertData = coroutineScope {
        // As duas bases são grandes: lê uma em cada núcleo.
        val official = parse { context.assets.open(OFFICIAL_NAME) }
        val open = async(Dispatchers.Default) { Twins.union(parse { context.assets.open(OPEN_NAME) }, official) }
        val community = parse { context.assets.open(COMMUNITY_NAME) }
        val personal = if (personalFile.isFile) parse { personalFile.inputStream() } else emptyList()
        // Ilegível: guarda uma cópia, porque o próximo ponto marcado regravaria o arquivo.
        if (personal.isEmpty() && personalFile.length() > 0) {
            try {
                personalFile.copyTo(File(context.filesDir, "meus-pontos.bak"), overwrite = true)
            } catch (e: IOException) {
                Log.w(TAG, "Cópia dos pontos falhou", e)
            }
        }
        if (file.isFile) {
            val points = parse { file.inputStream() }
            if (points.isNotEmpty()) {
                return@coroutineScope AlertData(points, importDate(), open.await(), community, personal, official.toHashSet())
            }
        }
        val bundled = BUNDLED_NAMES.firstNotNullOfOrNull { name -> parse { context.assets.open(name) }.ifEmpty { null } }
        AlertData(bundled.orEmpty(), null, open.await(), community, personal, official.toHashSet())
    }

    private fun parse(open: () -> InputStream): List<AlertPoint> = try {
        open().reader().use(CsvParser::parse).points
    } catch (_: FileNotFoundException) {
        emptyList() // O APK público não traz a base do MapaRadar.
    } catch (e: IOException) {
        Log.w(TAG, "Base ilegível", e)
        emptyList()
    }

    companion object {
        private const val TAG = "AlertaRadar"

        /** De um mês para o outro a base muda pouco. Perder mais que isto indica download cortado ou tipos desmarcados. */
        private const val SMALLER_SHARE = 0.8

        /** Nomes aceitos em dados-locais/, num build pessoal. O segundo é o do arquivo baixado do MapaRadar. */
        private val BUNDLED_NAMES = listOf("alertas.csv", "maparadar.csv.xls", "maparadar.csv")
        private const val OPEN_NAME = "openstreetmap.csv"
        private const val OFFICIAL_NAME = "oficiais.csv"
        private const val COMMUNITY_NAME = "comunidade.csv"
        private const val MAX_PERSONAL = 5_000
        private const val MAX_IMPORT_BYTES = 20L * 1024 * 1024

        @Volatile private var instance: AlertRepository? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: AlertRepository(context.applicationContext).also { instance = it }
        }
    }
}
