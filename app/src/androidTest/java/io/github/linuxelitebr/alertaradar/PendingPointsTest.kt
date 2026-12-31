package io.github.linuxelitebr.alertaradar

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.linuxelitebr.alertaradar.core.PendingPoint
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** O motorista não volta ao lugar: um toque confirmado não pode se perder. */
@RunWith(AndroidJUnit4::class)
class PendingPointsTest {
    private lateinit var root: File
    private lateinit var context: Context

    private val first = PendingPoint(-22.1, -43.1, 90.0, 1_000_000)
    private val second = PendingPoint(-22.2, -43.1, null, 2_000_000)

    @Before
    fun setUp() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        root = File(app.cacheDir, "teste-${System.nanoTime()}").apply { mkdirs() }
        context = object : ContextWrapper(app) {
            override fun getFilesDir() = root
        }
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    /** Uma instância nova lê do disco, como depois de fechar o app. */
    private suspend fun reopen() = PendingPoints(context).also { it.load() }

    @Test
    fun sobreviveAoFechamento() = runBlocking {
        // Sem carregar antes: o toque pode vir primeiro.
        assertTrue(PendingPoints(context).add(first))
        assertTrue(PendingPoints(context).add(second))
        assertEquals(listOf(first, second), reopen().points.value)
        reopen().remove(first)
        assertEquals(listOf(second), reopen().points.value)
    }

    @Test
    fun toqueRepetidoContaComoGuardado() = runBlocking {
        val pending = reopen()
        pending.add(first)
        assertTrue(pending.add(first.copy(markedAt = first.markedAt + 1_000)))
        assertEquals(listOf(first), pending.points.value)
    }

    @Test
    fun gravaMesmoSeATelaFecharNoMeio() = runBlocking {
        val pending = reopen()
        launch(start = CoroutineStart.UNDISPATCHED) { pending.add(first) }.cancelAndJoin()
        assertEquals(listOf(first), reopen().points.value)
    }

    @Test
    fun falhaAoGravarAvisaENaoApagaOsOutros() = runBlocking {
        val pending = reopen()
        pending.add(first)
        File(root, "pontos-pendentes.tmp").mkdirs()
        assertFalse(pending.add(second))
        assertEquals(listOf(first), pending.points.value)
        assertEquals(listOf(first), reopen().points.value)
    }

    @Test
    fun toquesSimultaneosNaoSePerdem() = runBlocking {
        val pending = reopen()
        val points = List(20) { PendingPoint(-22.0 - it, -43.0, null, 1_000L * it) }
        points.map { async(Dispatchers.IO) { pending.add(it) } }.awaitAll()
        assertEquals(points.toSet(), reopen().points.value.toSet())
    }
}
