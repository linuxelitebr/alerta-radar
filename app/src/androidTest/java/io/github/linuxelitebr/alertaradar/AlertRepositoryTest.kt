package io.github.linuxelitebr.alertaradar

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.CsvParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Os pontos marcados pelo usuário não existem em nenhum outro lugar: perdê-los não tem conserto. */
@RunWith(AndroidJUnit4::class)
class AlertRepositoryTest {
    private lateinit var root: File
    private lateinit var context: Context
    private val stored get() = File(context.filesDir, "meus-pontos.csv")

    private val bump = AlertPoint(-22.1, -43.1, AlertType.SPEED_BUMP, null)
    private val camera = AlertPoint(-22.2, -43.2, AlertType.FIXED_CAMERA, 60)

    @Before
    fun setUp() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        root = File(app.cacheDir, "teste-${System.nanoTime()}")
        // Pastas próprias: o teste não encosta nos dados do app.
        context = object : ContextWrapper(app) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }

            override fun getCacheDir() = File(root, "cache").apply { mkdirs() }
        }
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    /** Uma instância nova lê do disco, como depois de fechar o app. */
    private suspend fun reopen() = AlertRepository(context).also { it.load() }

    private val AlertRepository.personal get() = data.value!!.personal

    private fun file(name: String, content: String): Uri =
        Uri.fromFile(File(context.cacheDir, name).apply { writeText(content) })

    @Test
    fun oPontoMarcadoSobreviveAoFechamento() = runBlocking {
        assertEquals(AddResult.SAVED, reopen().addPersonal(bump))
        assertEquals(AddResult.SAVED, reopen().addPersonal(camera))
        assertEquals(listOf(bump, camera), reopen().personal)
    }

    @Test
    fun naoRepeteOMesmoPonto() = runBlocking {
        val repository = reopen()
        repository.addPersonal(bump)
        assertEquals(AddResult.DUPLICATE, repository.addPersonal(bump.copy(latitude = -22.1001)))
        assertEquals(listOf(bump), reopen().personal)
    }

    @Test
    fun removerApagaSoOEscolhido() = runBlocking {
        val repository = reopen()
        repository.addPersonal(bump)
        repository.addPersonal(camera)
        repository.removePersonal(bump)
        assertEquals(listOf(camera), reopen().personal)
        repository.removePersonal(camera)
        assertEquals(emptyList<AlertPoint>(), reopen().personal)
    }

    @Test
    fun atualizarABaseNaoMexeNosPontosDoUsuario() = runBlocking {
        val repository = reopen()
        repository.addPersonal(bump)
        val result = repository.import(file("base.csv", "-46.0,-23.0,Radar Fixo - 60 kmh@60\n"))
        assertTrue("$result", result is ImportResult.Success)
        assertEquals(listOf(bump), repository.personal)
        assertEquals(listOf(bump), reopen().personal)
        assertEquals(1, reopen().data.value!!.base.size)
    }

    @Test
    fun importarSomaABaseAbertaEUneSoOMesmoRadar() = runBlocking {
        val repository = reopen()
        val open = repository.data.value!!
        assertTrue("${open.open.size}", open.open.size > 90_000)
        assertEquals(0, open.base.size)
        val known = open.open.first { it.type == AlertType.FIXED_CAMERA && it.speedLimit != null }
        val same = known.copy(latitude = known.latitude + 0.0001)
        val new = AlertPoint(-22.0, -35.0, AlertType.FIXED_CAMERA, 60)
        assertTrue(repository.import(file("base.csv", CsvParser.format(listOf(same, new)))) is ImportResult.Success)
        for (data in listOf(repository.data.value!!, reopen().data.value!!)) {
            assertEquals(2, data.base.size)
            assertEquals(open.index.points.size + 2, data.index.points.size)
            assertEquals(known, data.index.twinOf(data.index.points.first { it.latitude == same.latitude }))
            assertEquals(open.countByType.getValue(AlertType.FIXED_CAMERA) + 1, data.countByType[AlertType.FIXED_CAMERA])
        }
        // Marcar um ponto não desfaz os pares.
        repository.addPersonal(bump)
        assertEquals(1, repository.data.value!!.index.points.count { it == same })
        assertEquals(known, repository.data.value!!.index.twinOf(same))
    }

    @Test
    fun baseInvalidaNaoSubstituiAAtual() = runBlocking {
        val repository = reopen()
        repository.import(file("base.csv", "-46.0,-23.0,Radar Fixo - 60 kmh@60\n"))
        assertEquals(ImportResult.NoValidPoints, repository.import(file("ruim.csv", "isto não é uma base\n")))
        assertEquals(1, reopen().data.value!!.base.size)
    }

    /** Um download cortado do MapaRadar trocaria milhares de radares por uns poucos, sem ninguém notar. */
    @Test
    fun baseBemMenorSoEntraDepoisDeConfirmar() = runBlocking {
        fun base(points: Int) =
            file("base-$points.csv", (1..points).joinToString("") { "-46.${100 + it},-23.0,Radar Fixo - 60 kmh@60\n" })
        val repository = reopen()
        assertTrue(repository.import(base(100)) is ImportResult.Success)
        assertTrue(repository.import(base(85)) is ImportResult.Success)
        assertEquals(ImportResult.Smaller(7, 85), repository.import(base(7)))
        assertEquals(85, repository.data.value!!.base.size)
        assertEquals(85, reopen().data.value!!.base.size)
        assertTrue(repository.import(base(7), allowSmaller = true) is ImportResult.Success)
        assertEquals(7, reopen().data.value!!.base.size)
    }

    @Test
    fun exportarEImportarDevolveOsMesmosPontos() = runBlocking {
        val repository = reopen()
        repository.addPersonal(bump)
        repository.addPersonal(camera)
        val exported = file("exportado.csv", "")
        assertTrue(repository.exportPersonal(exported))
        repository.removePersonal(bump)
        // A câmera ainda está lá: só a lombada é nova.
        assertEquals(1, repository.importPersonal(exported))
        assertEquals(setOf(bump, camera), reopen().personal.toSet())
    }

    @Test
    fun importarIgnoraLinhasRepetidas() = runBlocking {
        val line = "-43.1,-22.1,Lombada - 0 kmh@0\n"
        assertEquals(1, reopen().importPersonal(file("repetido.csv", line + line)))
        assertEquals(listOf(bump), reopen().personal)
    }

    @Test
    fun recusaArquivoVazioOuGrandeDemais() = runBlocking {
        val repository = reopen()
        repository.addPersonal(bump)
        assertNull(repository.importPersonal(file("vazio.csv", "")))
        val huge = (0..5_000).joinToString("") { "-50.${10_000 + it},-10.0,Lombada - 0 kmh@0\n" }
        assertNull(repository.importPersonal(file("base-inteira.csv", huge)))
        assertEquals(listOf(bump), reopen().personal)
    }

    @Test
    fun falhaAoGravarNaoApagaOQueExiste() = runBlocking {
        val repository = reopen()
        repository.addPersonal(bump)
        // Uma pasta no lugar do arquivo temporário impede a gravação, como um disco cheio.
        File(context.filesDir, "meus-pontos.tmp").mkdirs()
        assertEquals(AddResult.FAILED, repository.addPersonal(camera))
        assertEquals(listOf(bump), repository.personal)
        assertEquals(listOf(bump), reopen().personal)
    }

    @Test
    fun arquivoIlegivelGanhaCopiaAntesDeSerRegravado() = runBlocking {
        stored.writeText("conteúdo danificado")
        assertEquals(AddResult.SAVED, reopen().addPersonal(bump))
        assertEquals("conteúdo danificado", File(context.filesDir, "meus-pontos.bak").readText())
        assertEquals(listOf(bump), reopen().personal)
    }

    @Test
    fun marcacoesSimultaneasNaoSePerdem() = runBlocking {
        val repository = reopen()
        val points = List(20) { AlertPoint(-22.0 - it, -43.0, AlertType.SPEED_BUMP, null) }
        val results = points.map { async(Dispatchers.IO) { repository.addPersonal(it) } }.awaitAll()
        assertEquals(List(20) { AddResult.SAVED }, results)
        assertEquals(points.toSet(), reopen().personal.toSet())
    }
}
