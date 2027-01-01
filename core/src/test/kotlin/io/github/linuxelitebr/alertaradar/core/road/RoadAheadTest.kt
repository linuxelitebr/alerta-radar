package io.github.linuxelitebr.alertaradar.core.road

import io.github.linuxelitebr.alertaradar.core.AlertConfig
import io.github.linuxelitebr.alertaradar.core.AlertEngine
import io.github.linuxelitebr.alertaradar.core.AlertEvent
import io.github.linuxelitebr.alertaradar.core.AlertIndex
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.AlertType
import io.github.linuxelitebr.alertaradar.core.EngineResult
import io.github.linuxelitebr.alertaradar.core.Fix
import io.github.linuxelitebr.alertaradar.core.Geo
import io.github.linuxelitebr.alertaradar.core.move
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Vias fictícias, em metros a partir de ([LAT], [LON]): x para o leste, y para o norte. */
class RoadAheadTest {
    private fun road(vararg xy: Pair<Number, Number>) =
        Road(FloatArray(xy.size) { xy[it].first.toFloat() }, FloatArray(xy.size) { xy[it].second.toFloat() })

    private fun roads(vararg all: Road) = Roads(LAT, LON, all.toList())

    private fun point(x: Number, y: Number, limit: Int? = 60, type: AlertType = AlertType.FIXED_CAMERA): AlertPoint {
        val (lat, lon) = move(LAT, LON, 0.0, y.toDouble(), x.toDouble())
        return AlertPoint(lat, lon, type, limit)
    }

    private fun ahead(roads: Roads, x: Number, y: Number, heading: Double) =
        move(LAT, LON, 0.0, y.toDouble(), x.toDouble()).let { (lat, lon) -> RoadAhead.of(roads, lat, lon, heading) }

    private val straight = road(0 to -2000, 0 to 2000)

    /** Reta para o norte e, em y = 0, curva fechada para o leste. */
    private val curve = road(
        *(listOf(0 to -2000) + (0..90 step 10).map { 150 - 150 * cos(it * PI / 180) to 150 * sin(it * PI / 180) } + (2000 to 150))
            .toTypedArray(),
    )

    /** Anda pela via a uma posição por segundo. */
    private fun drive(
        road: Road, kmh: Double, roads: Roads?, vararg points: AlertPoint,
    ): List<Pair<Double, EngineResult>> {
        val engine = AlertEngine(AlertIndex(points.toList()), AlertConfig(progressiveBeeps = true)).also { it.roads = roads }
        return generateSequence(0.0) { it + kmh / 3.6 }.takeWhile { it < road.length }.map { at ->
            val i = road.segmentAt(at)
            val t = (at - road.at[i]) / (road.at[i + 1] - road.at[i])
            val (lat, lon) = move(
                LAT, LON, 0.0, road.y[i] + (road.y[i + 1] - road.y[i]) * t, road.x[i] + (road.x[i + 1] - road.x[i]) * t,
            )
            at to engine.update(Fix(lat, lon, kmh / 3.6, road.course(i, true), 5.0))
        }.toList()
    }

    private fun List<Pair<Double, EngineResult>>.events() = flatMap { it.second.events }

    @Test
    fun `radar depois da curva e avisado com a antecedencia de uma reta`() {
        val radar = point(180, 155)
        fun warnedAt(roads: Roads?) = drive(curve, 72.0, roads, radar).first { it.second.events.isNotEmpty() }.first
        val reach = curve.snap(180.0, 155.0).position
        assertTrue("${reach - warnedAt(roads(curve))}", reach - warnedAt(roads(curve)) in 340.0..410.0)
        assertTrue(warnedAt(roads(curve)) < warnedAt(null) - 100)
    }

    @Test
    fun `curva fechada nao faz o radar que ainda vem contar como passado`() {
        val hairpin = road(0 to -1500, 0 to 0, 30 to 30, 60 to 0, 60 to -1500)
        val events = drive(hairpin, 72.0, roads(hairpin), point(65, -250, null)).events()
        assertEquals(1, events.count { it is AlertEvent.Approaching })
    }

    @Test
    fun `radar de outra via avisa, mas nao manda reduzir`() {
        val other = road(60 to -2000, 60 to 2000)
        val radar = point(60, 0)
        val with = drive(straight, 100.0, roads(straight, other), radar)
        val without = drive(straight, 100.0, null, radar)
        assertTrue(without.events().any { it is AlertEvent.SlowDown })
        assertTrue(without.any { it.second.proximity?.alarm == true })
        assertFalse(with.events().any { it is AlertEvent.SlowDown })
        assertFalse(with.any { it.second.proximity?.alarm == true || it.second.overLimit != null })
        fun firstWarning(results: List<Pair<Double, EngineResult>>) =
            results.first { (_, result) -> result.events.any { it is AlertEvent.Approaching } }.first
        assertEquals(firstWarning(without), firstWarning(with), 0.0)
        assertEquals(without.count { it.second.proximity != null }, with.count { it.second.proximity != null })
    }

    @Test
    fun `radar da via com a posicao errada na base continua mandando reduzir`() {
        val events = drive(straight, 100.0, roads(straight), point(40, 0)).events()
        assertTrue(events.any { it is AlertEvent.SlowDown })
    }

    @Test
    fun `radar da via mantem o reduza mesmo anunciado pelo vizinho de outra via`() {
        val other = road(50 to -2000, 50 to 2000)
        val results = drive(straight, 100.0, roads(straight, other), point(50, -30), point(5, 0))
        assertTrue(results.events().any { it is AlertEvent.SlowDown })
        assertTrue(results.any { it.second.proximity?.alarm == true })
    }

    @Test
    fun `radar de outra via nao cala a sirene do seguinte`() {
        val other = road(60 to -2000, 60 to 2000)
        val own = point(5, 0)
        val near = point(60, -150)
        fun alarms(roads: Roads?, vararg points: AlertPoint) =
            drive(straight, 100.0, roads, *points).filter { it.second.proximity?.alarm == true }.map { it.first }
        val alone = alarms(null, own)
        assertTrue(alone.isNotEmpty())
        assertTrue(alarms(roads(straight, other), near, own).containsAll(alone))
    }

    @Test
    fun `alca e bifurcacao contam como caminho possivel`() {
        val ramp = road(0 to 100, 80 to 250, 80 to 1000)
        val radar = point(85, 400)
        assertFalse(ahead(roads(straight, ramp), 0, 0, 0.0)!!.excludes(radar))
        // Sem ligação com a via do carro, é outra via.
        val apart = road(80 to 150, 80 to 1000)
        assertTrue(ahead(roads(straight, apart), 0, 0, 0.0)!!.excludes(radar))
    }

    @Test
    fun `na duvida sobre a via em que o carro esta, valem as duas`() {
        val other = road(35 to -2000, 35 to 2000)
        val radar = point(70, 300)
        val own = point(35, 300)
        assertFalse(ahead(roads(straight, other), 14, 0, 0.0)!!.excludes(own))
        assertTrue(ahead(roads(straight, other), 14, 0, 0.0)!!.excludes(point(90, 300)))
        assertFalse(ahead(roads(straight, other), 14, 0, 0.0)!!.excludes(radar))
    }

    @Test
    fun `mapa que acaba antes do radar nao tira o reduza`() {
        val short = road(0 to -2000, 0 to 200)
        assertFalse(ahead(roads(short), 0, 0, 0.0)!!.excludes(point(100, 300)))
    }

    @Test
    fun `fora das vias do mapa ou atravessado nelas nao opina`() {
        assertNull(ahead(roads(straight), 60, 0, 0.0))
        assertNull(ahead(roads(straight), 0, 0, 90.0))
        assertNull(ahead(roads(), 0, 0, 0.0))
    }

    @Test
    fun `segue a via partida em varios tracos e nos dois sentidos`() {
        val parts = roads(road(0 to 0, 0 to 300), road(0 to 600, 0 to 304), road(3 to 600, 40 to 900))
        assertTrue(ahead(parts, 0, 50, 0.0)!!.follows(point(30, 820), 1.0..1000.0))
        assertTrue(ahead(parts, 38, 880, 187.0)!!.follows(point(5, 20), 1.0..1000.0))
        assertFalse(ahead(parts, 0, 50, 0.0)!!.follows(point(0, 20), 1.0..1000.0))
        assertFalse(ahead(parts, 0, 50, 0.0)!!.follows(point(30, 820), 1.0..500.0))
    }

    @Test
    fun `via em circulo nao trava`() {
        val circle = road(*(0..360 step 15).map { 40 * sin(it * PI / 180) to 40 * cos(it * PI / 180) }.toTypedArray())
        val spokes = (0 until 360 step 45).map { it * PI / 180 }
            .map { road(40 * sin(it) to 40 * cos(it), 400 * sin(it) to 400 * cos(it)) }
        assertFalse(ahead(roads(circle, *spokes.toTypedArray()), 0, 40, 90.0)!!.excludes(point(200, 0)))
    }

    @Test
    fun `corta as vias na janela e mantem as coordenadas`() {
        val snap = roads(straight).near(10.0, 500.0, 25.0).single()
        assertEquals(10.0, snap.distance, 0.01)
        assertEquals(2500.0, snap.position, 0.01)
        assertEquals(0.0, hypot(roads().x(LON), roads().y(LAT)), 0.0)
        assertEquals(100.0, roads().y(LAT + 100 / Geo.METERS_PER_DEGREE), 0.01)
    }

    private companion object {
        const val LAT = -23.0
        const val LON = -46.0
    }
}
