package io.github.linuxelitebr.alertaradar.core.map

import io.github.linuxelitebr.alertaradar.core.AlertGroup
import io.github.linuxelitebr.alertaradar.core.AlertIndex
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.Twins
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapPointsTest {
    private val radar = AlertPoint(-22.90, -43.20, AlertType.FIXED_CAMERA, 60)
    private val bump = AlertPoint(-22.9001, -43.2, AlertType.SPEED_BUMP, null)
    private val distant = AlertPoint(-10.0, -60.0, AlertType.FIXED_CAMERA, 80)
    private val all = AlertGroup.entries.toSet()
    private val frame = MapFrame(MapCamera.at(-22.9, -43.2, 14.0), 1000f, 1000f, 2f)

    private fun visible(points: MapPoints, frame: MapFrame, groups: Set<AlertGroup>) =
        buildList { points.forEachVisible(frame, groups, 0f) { point, _, _ -> add(point) } }

    @Test
    fun `so os pontos na tela e dos tipos escolhidos`() {
        val points = MapPoints(AlertIndex(listOf(radar, bump, distant)))
        assertEquals(setOf(radar, bump), visible(points, frame, all).toSet())
        assertEquals(listOf(radar), visible(points, frame, setOf(AlertGroup.ENFORCEMENT)))
        val country = MapFrame(MapCamera.BRAZIL, 1000f, 2000f, 2f)
        assertEquals(3, visible(points, country, all).size)
    }

    @Test
    fun `o ponto aparece no lugar certo`() {
        MapPoints(AlertIndex(listOf(radar))).forEachVisible(frame, all, 0f) { _, x, y ->
            assertEquals(500f, x, 0.5f)
            assertEquals(500f, y, 0.5f)
        }
    }

    @Test
    fun `o mesmo radar nas duas bases aparece uma vez`() {
        val twin = radar.copy(latitude = -22.90005)
        assertEquals(1, MapPoints(AlertIndex(Twins.merge(listOf(radar), listOf(twin)))).size)
    }

    @Test
    fun `o toque escolhe o mais perto`() {
        val other = radar.copy(longitude = -43.201)
        val points = MapPoints(AlertIndex(listOf(radar, other)))
        assertEquals(radar, points.nearest(frame, all, 505f, 500f, 60f))
        val x = frame.screenX(Mercator.x(-43.201))
        assertEquals(other, points.nearest(frame, all, x, 500f, 60f))
        assertNull(points.nearest(frame, all, 500f, 700f, 60f))
    }

    @Test
    fun `sem pontos nao quebra`() = assertEquals(0, MapPoints(AlertIndex(emptyList())).size)
}
