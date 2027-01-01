package io.github.linuxelitebr.alertaradar.core.map

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinePathTest {
    private fun path(vararg points: Float) = LinePath(MapLine(MapKind.STREET, "", "R. Um", points))

    private val straight = path(0f, 0f, 60f, 0f, 100f, 0f)

    @Test
    fun `mede e reparte a via`() {
        assertEquals(100f, straight.length, 0f)
        assertEquals(listOf(50f), straight.anchors(80f))
        assertEquals(listOf(50f), straight.anchors(500f))
        assertEquals(listOf(25f, 75f), straight.anchors(50f))
        assertEquals(80f to 0f, straight.pointAt(80f))
        assertEquals(0f to 0f, straight.pointAt(0f))
    }

    @Test
    fun `o trecho do nome passa pelos vertices do meio`() =
        assertArrayEquals(floatArrayOf(40f, 0f, 60f, 0f, 80f, 0f), straight.window(60f, 40f), 0.001f)

    @Test
    fun `uma via desenhada da direita para a esquerda e invertida`() {
        val path = path(100f, 0f, 80f, 0f, 40f, 1f, 20f, 5f)
        val window = path.window((20f + path.length) / 2, path.length - 20f)
        assertArrayEquals(floatArrayOf(20f, 5f, 40f, 1f, 80f, 0f), window, 0.01f)
    }

    @Test
    fun `sem espaco ou com curva fechada, sem nome`() {
        assertNull(straight.window(10f, 40f))
        assertNull(path(0f, 0f, 50f, 0f, 50f, 50f).window(50f, 40f))
    }

    @Test
    fun `pontos repetidos nao quebram`() {
        assertEquals(0f, path(3f, 3f, 3f, 3f).length, 0f)
        assertEquals(3f to 3f, path(3f, 3f, 3f, 3f).pointAt(0f))
    }
}
