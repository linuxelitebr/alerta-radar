package io.github.linuxelitebr.alertaradar.core.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

class MapStoreTest {
    @get:Rule val temporary = TemporaryFolder()

    private val server = HashMap<String, () -> InputStream>()
    private lateinit var folder: File
    private lateinit var store: MapStore

    private fun bytes(name: String) = checkNotNull(javaClass.getResourceAsStream("/$name")).readBytes()

    private fun offer(name: String, code: String): MapOffer {
        val data = bytes(name)
        server["novo-$name"] = { data.inputStream() }
        val hash = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        return MapOffer(code, "Qualquer", "2026-12-28", data.size.toLong(), hash, "novo-$name")
    }

    private fun install(offer: MapOffer) = store.install(offer, { false }, {})

    @Before
    fun setUp() {
        folder = File(temporary.root, "mapas")
        store = MapStore(folder) { server[it]?.invoke() ?: throw IOException("404") }
    }

    @Test
    fun `baixa, lista, abre e apaga`() {
        val progress = ArrayList<Long>()
        val state = offer("sp.mapa", "SP")
        assertEquals(InstallResult.DONE, store.install(state, { false }, progress::add))
        assertEquals(state.bytes, progress.last())
        assertEquals(InstallResult.DONE, install(offer("br.mapa", "BR")))
        assertEquals(listOf("BR" to "Brasil", "SP" to "São Paulo"), store.installed().map { it.code to it.name })
        store.open().use { assertTrue(it.hasCountry) }
        assertTrue(store.remove("BR"))
        store.open().use { assertFalse(it.hasCountry) }
        assertEquals(listOf("sp.mapa"), folder.list()?.toList())
    }

    @Test
    fun `um arquivo adulterado nao substitui o que funciona`() {
        install(offer("sp.mapa", "SP"))
        val good = File(folder, "sp.mapa").readBytes()
        val changed = offer("sp.mapa", "SP")
        server[changed.file] = { good.clone().also { it[it.size - 1]++ }.inputStream() }
        assertEquals(InstallResult.DAMAGED, install(changed))
        server[changed.file] = { good.copyOf(good.size / 2).inputStream() }
        assertEquals(InstallResult.DAMAGED, install(changed))
        server[changed.file] = { (good + good).inputStream() }
        assertEquals(InstallResult.DAMAGED, install(changed))
        assertEquals("o mapa de outro estado", InstallResult.DAMAGED, install(offer("br.mapa", "SP")))
        assertTrue(good.contentEquals(File(folder, "sp.mapa").readBytes()))
        assertEquals(1, folder.list()?.size)
    }

    @Test
    fun `sem conexao, no comeco ou no meio`() {
        val state = offer("sp.mapa", "SP")
        val data = bytes("sp.mapa")
        server[state.file] = {
            object : InputStream() {
                var sent = 0
                override fun read(): Int = if (sent < 50) data[sent++].toInt() and 255 else throw IOException("caiu")
                override fun read(bytes: ByteArray, start: Int, length: Int): Int {
                    bytes[start] = read().toByte()
                    return 1
                }
            }
        }
        assertEquals(InstallResult.NO_CONNECTION, install(state))
        server.clear()
        assertEquals(InstallResult.NO_CONNECTION, install(state))
        assertEquals(0, folder.list()?.size)
    }

    @Test
    fun `cancelar nao deixa sobras`() {
        assertEquals(InstallResult.CANCELLED, store.install(offer("sp.mapa", "SP"), { true }, {}))
        assertEquals(0, folder.list()?.size)
    }

    @Test
    fun `a lista ignora linhas invalidas e nao aceita caminho no nome do arquivo`() {
        val hash = "ab".repeat(32)
        val good = "SP;São Paulo;2026-12-28;100;$hash;mapas-2026-12-28-7/sp-2026-12-28.mapa"
        server[MapStore.CATALOG] = {
            listOf(
                good, "", "qualquer coisa", good.replace("/sp-2026", "/../sp-2026"), good.replace("mapas-2026", "../mapas-2026"),
                good.replace("mapas-2026-12-28-7/", ""), good.replace(";100;", ";-1;"),
                good.replace(hash, "abc"), good.replace("SP;", "../;"), good.replace(";100;", ";999999999999;"),
            ).joinToString("\r\n").byteInputStream()
        }
        assertEquals(listOf("mapas-2026-12-28-7/sp-2026-12-28.mapa"), store.catalog().map { it.file })
        server[MapStore.CATALOG] = { "<html>Entre na rede Wi-Fi</html>".byteInputStream() }
        assertThrows(IOException::class.java) { store.catalog() }
    }
}
