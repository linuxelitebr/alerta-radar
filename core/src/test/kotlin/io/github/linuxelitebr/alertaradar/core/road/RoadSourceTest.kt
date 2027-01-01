package io.github.linuxelitebr.alertaradar.core.road

import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.map.MapFile
import io.github.linuxelitebr.alertaradar.core.map.MapSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Os mapas fictícios têm uma rodovia de leste a oeste na latitude -23,0 e ruas paralelas em volta de -46,0. */
class RoadSourceTest {
    private fun maps(vararg names: String) =
        MapSet(names.map { MapFile.open(File(javaClass.getResource("/$it")!!.toURI())) })

    @Test
    fun `le as vias em volta e segue a rodovia por varias celulas`() = maps("br.mapa", "sp.mapa").use {
        val roads = RoadSource(it).load(-23.0, -46.2)
        val ahead = RoadAhead.of(roads, -23.0, -46.205, 90.0)!!
        assertTrue(ahead.follows(AlertPoint(-23.0, -46.195, AlertType.FIXED_CAMERA, 80), 1.0..1100.0))
        assertFalse(ahead.follows(AlertPoint(-23.001, -46.195, AlertType.FIXED_CAMERA, 80), 1.0..1100.0))
    }

    @Test
    fun `descarta o que fica fora da janela`() = maps("br.mapa", "sp.mapa").use {
        assertNotNull(RoadAhead.of(RoadSource(it).load(-23.0, -46.0), -23.02, -46.0, 0.0))
        assertNull(RoadAhead.of(RoadSource(it).load(-23.0, -46.2), -23.02, -46.0, 0.0))
    }

    @Test
    fun `rele so depois de andar`() = maps("br.mapa").use {
        val source = RoadSource(it)
        assertTrue(source.needsReload(-23.0, -46.0))
        source.load(-23.0, -46.0)
        assertFalse(source.needsReload(-23.0, -46.01))
        assertTrue(source.needsReload(-23.0, -46.05))
    }

    @Test
    fun `sem mapa nao ha o que ler`() = assertEquals(false, RoadSource(MapSet(emptyList())).needsReload(-23.0, -46.0))
}
