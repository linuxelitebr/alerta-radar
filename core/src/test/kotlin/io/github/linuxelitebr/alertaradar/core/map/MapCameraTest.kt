package io.github.linuxelitebr.alertaradar.core.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapCameraTest {
    private val density = 2f
    private val rio = MapCamera.at(-22.9, -43.2, 12.0)

    @Test
    fun `a projecao vai e volta`() {
        for (latitude in listOf(-33.7, -22.9, 0.0, 5.2)) {
            assertEquals(latitude, Mercator.latitude(Mercator.y(latitude)), 1e-9)
        }
        assertEquals(-43.2, Mercator.longitude(Mercator.x(-43.2)), 1e-9)
    }

    @Test
    fun `o ponto sob os dedos fica parado ao ampliar`() {
        val before = MapFrame(rio, 1080f, 2000f, density)
        val x = before.west + 300 / before.scale
        val y = before.north + 1500 / before.scale
        val after = MapFrame(rio.zoomBy(1.7, 300f - 540, 1500f - 1000, density), 1080f, 2000f, density)
        assertEquals(300f, after.screenX(x), 0.1f)
        assertEquals(1500f, after.screenY(y), 0.1f)
    }

    @Test
    fun `arrastar leva o mapa junto com o dedo`() {
        val before = MapFrame(rio, 1080f, 2000f, density)
        val after = MapFrame(rio.pan(50f, -20f, density), 1080f, 2000f, density)
        assertEquals(540f + 50, after.screenX(rio.x), 0.1f)
        assertEquals(1000f - 20, after.screenY(rio.y), 0.1f)
        assertEquals(before.scale, after.scale, 0.0)
    }

    @Test
    fun `nao sai do Brasil nem passa dos limites de ampliacao`() {
        val far = rio.pan(1e9f, 1e9f, density)
        assertEquals(-76.0, Mercator.longitude(far.x), 1e-6)
        assertEquals(7.0, Mercator.latitude(far.y), 1e-6)
        assertTrue(MapCamera.covers(-22.9, -43.2))
        assertFalse(MapCamera.covers(38.7, -9.1))
        assertEquals(MapCamera.MAX_ZOOM, rio.zoomBy(50.0, 0f, 0f, density).zoom, 0.0)
        assertEquals(MapCamera.MIN_ZOOM, rio.zoomBy(-50.0, 0f, 0f, density).zoom, 0.0)
    }

    @Test
    fun `as celulas cobrem a tela, a do centro primeiro`() {
        val frame = MapFrame(MapCamera.at(-22.95, -43.25, 12.0), 1080f, 2000f, density)
        val cells = frame.cells(0.1)
        assertEquals(-433 to -230, cells.first())
        val west = Mercator.longitude(frame.west)
        assertTrue(cells.any { (column, _) -> column * 0.1 <= west })
        assertEquals(cells.size, cells.toSet().size)
    }
}
