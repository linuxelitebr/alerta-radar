package io.github.linuxelitebr.alertaradar.core.map

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/** Um mapa publicado para baixar. [file] é a edição e o nome do arquivo no servidor. */
data class MapOffer(
    val code: String,
    val name: String,
    val date: String,
    val bytes: Long,
    val sha256: String,
    val file: String,
) {
    companion object {
        private val CODE = Regex("[A-Z]{2}")
        private val FILE = Regex("mapas-[a-z0-9-]+/[a-z0-9-]+\\.mapa")
        private val HASH = Regex("[0-9a-f]{64}")
        private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")
        private const val MAX_BYTES = 200_000_000L

        /** Uma linha por mapa: sigla;nome;data;bytes;sha256;arquivo. Linhas que não se encaixam são ignoradas. */
        fun parse(catalog: String): List<MapOffer> = catalog.lineSequence().mapNotNull { line ->
            val fields = line.trim().split(';')
            if (fields.size != 6) return@mapNotNull null
            val (code, name, date, bytes, hash) = fields
            val size = bytes.toLongOrNull() ?: return@mapNotNull null
            val valid = CODE.matches(code) && name.isNotBlank() && DATE.matches(date) && size in 1..MAX_BYTES &&
                HASH.matches(hash) && FILE.matches(fields[5])
            if (valid) MapOffer(code, name, date, size, hash, fields[5]) else null
        }.toList()
    }
}

data class InstalledMap(val code: String, val name: String, val date: String, val bytes: Long)

enum class InstallResult { DONE, CANCELLED, NO_CONNECTION, NO_SPACE, DAMAGED }

/** Os mapas guardados no aparelho. [fetch] abre um arquivo do servidor, e é a única parte que usa a internet. */
class MapStore(private val folder: File, private val fetch: (String) -> InputStream) {
    private fun fileOf(code: String) = File(folder, "${code.lowercase()}.mapa")

    fun installed(): List<InstalledMap> = openAll().map { (file, map) ->
        map.use { InstalledMap(it.code, it.name, it.date, file.length()) }
    }.sortedWith(compareBy({ it.code != COUNTRY_CODE }, { it.name }))

    /** Quem chama fecha. Um arquivo ilegível é pulado. */
    fun open(): MapSet = MapSet(openAll().map { it.second })

    private fun openAll(): List<Pair<File, MapFile>> = folder.listFiles { file -> file.name.endsWith(".mapa") }
        .orEmpty().sorted().mapNotNull { file ->
            try {
                file to MapFile.open(file)
            } catch (_: IOException) {
                null
            }
        }

    /** Falha com IOException sem conexão ou se a lista não traz nenhum mapa. */
    fun catalog(): List<MapOffer> {
        val text = fetch(CATALOG).use { input ->
            val bytes = ByteArray(MAX_CATALOG)
            var size = 0
            while (size < bytes.size) {
                val read = input.read(bytes, size, bytes.size - size)
                if (read < 0) break
                size += read
            }
            String(bytes, 0, size)
        }
        return MapOffer.parse(text).ifEmpty { throw IOException("Lista de mapas vazia") }
    }

    /** O mapa anterior só é trocado depois que o novo chegou inteiro e foi conferido. */
    fun install(offer: MapOffer, cancelled: () -> Boolean, progress: (Long) -> Unit): InstallResult {
        folder.mkdirs()
        val partial = File(folder, "${offer.code.lowercase()}.parte")
        try {
            if (folder.usableSpace < offer.bytes + SPARE_BYTES) return InstallResult.NO_SPACE
            val digest = MessageDigest.getInstance("SHA-256")
            val source = try {
                fetch(offer.file)
            } catch (_: IOException) {
                return InstallResult.NO_CONNECTION
            }
            val total = source.use { download(it, partial, offer.bytes, digest, cancelled, progress) }
            if (total < 0) return InstallResult.CANCELLED
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (total != offer.bytes || hash != offer.sha256) return InstallResult.DAMAGED
            MapFile.open(partial).use { if (it.code != offer.code) return InstallResult.DAMAGED }
            return if (partial.renameTo(fileOf(offer.code))) InstallResult.DONE else InstallResult.NO_SPACE
        } catch (_: ReadFailed) {
            return InstallResult.NO_CONNECTION
        } catch (_: IOException) {
            // A leitura da rede já foi tratada: aqui é a gravação, ou um arquivo que não abre como mapa.
            return if (partial.length() == offer.bytes) InstallResult.DAMAGED else InstallResult.NO_SPACE
        } finally {
            partial.delete()
        }
    }

    private class ReadFailed(cause: IOException) : IOException(cause)

    /** Devolve os bytes recebidos, ou -1 se foi cancelado. */
    private fun download(
        source: InputStream,
        target: File,
        expected: Long,
        digest: MessageDigest,
        cancelled: () -> Boolean,
        progress: (Long) -> Unit,
    ): Long = target.outputStream().use { output ->
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (total <= expected) {
            if (cancelled()) return@use -1
            val read = try {
                source.read(buffer)
            } catch (e: IOException) {
                throw ReadFailed(e)
            }
            if (read < 0) break
            output.write(buffer, 0, read)
            digest.update(buffer, 0, read)
            total += read
            progress(total)
        }
        total
    }

    fun remove(code: String): Boolean = fileOf(code).delete()

    companion object {
        const val COUNTRY_CODE = "BR"
        const val CATALOG = "mapas.csv"
        private const val MAX_CATALOG = 64 * 1024
        private const val SPARE_BYTES = 20_000_000L
    }
}
