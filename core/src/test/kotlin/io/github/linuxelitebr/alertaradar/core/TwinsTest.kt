package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pontos fictícios, numa reta para o norte. */
class TwinsTest {
    private val lat = -23.0
    private val lon = -46.0

    private fun at(forward: Double, limit: Int? = 60, type: AlertType = AlertType.FIXED_CAMERA, right: Double = 0.0) =
        move(lat, lon, 0.0, forward, right).let { AlertPoint(it.first, it.second, type, limit) }

    private fun pairs(a: List<AlertPoint>, b: List<AlertPoint>) = Twins.merge(a, b).twins.size / 2

    private fun drive(a: List<AlertPoint>, b: List<AlertPoint>, kmh: Double = 60.0) =
        AlertEngine(AlertIndex(Twins.merge(a, b)), AlertConfig(arrivalBeep = false)).drive(lat, lon, 0.0, kmh)

    @Test
    fun `o mesmo radar nas duas bases gera uma fala, na distancia do primeiro`() {
        val a = listOf(at(0.0))
        val b = listOf(at(-45.0, right = 8.0))
        val alone = AlertEngine(AlertIndex(b), AlertConfig(arrivalBeep = false)).drive(lat, lon, 0.0, 60.0).single()
        for ((first, second) in listOf(a to b, b to a)) {
            val event = drive(first, second).single()
            assertEquals(alone.point, event.point)
            assertEquals(alone.distance, event.distance, 0.1)
        }
    }

    @Test
    fun `nenhum ponto some`() {
        val a = List(5) { at(it * 40.0) }
        val b = List(5) { at(it * 40.0 + 10) }
        assertEquals(10, Twins.merge(a, b).points.size)
        assertEquals(5, pairs(a, b))
    }

    @Test
    fun `radares da mesma base nunca formam par`() {
        assertEquals(0, pairs(listOf(at(0.0), at(20.0)), emptyList()))
        assertEquals(1, pairs(listOf(at(0.0), at(20.0)), listOf(at(5.0))))
    }

    @Test
    fun `sequencia so numa base continua com todos os avisos`() {
        val queue = List(6) { at(it * 300.0) }
        val other = listOf(at(10.0), at(1510.0))
        val events = AlertEngine(AlertIndex(Twins.merge(queue, other)), AlertConfig(arrivalBeep = false))
            .drive(lat, lon, 0.0, 50.0, to = 2000.0)
        assertEquals(6, events.size)
    }

    @Test
    fun `distancia, tipo e limite decidem o par`() {
        assertEquals(1, pairs(listOf(at(0.0)), listOf(at(49.0))))
        assertEquals(0, pairs(listOf(at(0.0)), listOf(at(51.0))))
        assertEquals(1, pairs(listOf(at(0.0)), listOf(at(49.0, limit = null))))
        assertEquals(1, pairs(listOf(at(0.0)), listOf(at(49.0, type = AlertType.TRAFFIC_LIGHT_SPEED))))
        assertEquals(0, pairs(listOf(at(0.0)), listOf(at(20.0, limit = 40))))
        assertEquals(0, pairs(listOf(at(0.0)), listOf(at(1.0, type = AlertType.MOBILE_CAMERA))))
        assertEquals(0, pairs(listOf(at(0.0)), listOf(at(1.0, type = AlertType.SPEED_BUMP))))
        val bump = AlertType.SPEED_BUMP
        assertEquals(1, pairs(listOf(at(0.0, null, bump)), listOf(at(29.0, null, bump))))
        assertEquals(0, pairs(listOf(at(0.0, null, bump)), listOf(at(31.0, null, bump))))
    }

    @Test
    fun `com limites diferentes no mesmo lugar vale o menor`() {
        val a = listOf(at(0.0, limit = 60))
        val b = listOf(at(10.0, limit = 40))
        for ((first, second) in listOf(a to b, b to a)) {
            val events = drive(first, second, kmh = 55.0)
            assertEquals(40, events.first().point.speedLimit)
            assertEquals(1, events.count { it is AlertEvent.Approaching })
            assertEquals(1, events.count { it is AlertEvent.SlowDown })
        }
    }

    @Test
    fun `ponto identico nas duas bases vira um so`() {
        val merged = Twins.merge(listOf(at(0.0)), listOf(at(0.0)))
        assertEquals(1, merged.points.size)
        assertTrue(merged.twins.isEmpty())
    }

    @Test
    fun `bases do app viram uma, sem repetir o radar e com o menor limite`() {
        val main = listOf(at(0.0, limit = null), at(500.0), at(900.0, limit = 80))
        val extra = listOf(at(30.0, limit = 60), at(500.0), at(905.0, limit = 50), at(940.0, limit = 50), at(2000.0))
        val union = Twins.union(main, extra)
        assertEquals(listOf(at(0.0), at(500.0), at(900.0, limit = 50), at(940.0, limit = 50), at(2000.0)), union)
        assertEquals(main, Twins.union(main, emptyList()))
        assertEquals(extra, Twins.union(emptyList(), extra))
    }

    @Test
    fun `contagem nao repete os pares`() {
        val index = AlertIndex(Twins.merge(listOf(at(0.0), at(500.0)), listOf(at(10.0), at(900.0))))
        assertEquals(mapOf(AlertType.FIXED_CAMERA to 3), index.countByType())
    }

    @Test
    fun `busca rapida acha os mesmos pontos que comparar com a base inteira`() {
        val random = kotlin.random.Random(2)
        val points = List(5_000) {
            AlertPoint(random.nextDouble(-23.05, -22.95), random.nextDouble(-43.05, -42.95), AlertType.FIXED_CAMERA, null)
        }
        val index = AlertIndex(points)
        repeat(200) {
            val latitude = random.nextDouble(-23.05, -22.95)
            val longitude = random.nextDouble(-43.05, -42.95)
            val radius = random.nextDouble(20.0, 3_000.0)
            val expected = points.filter { Geo.distance(latitude, longitude, it.latitude, it.longitude) <= radius }
            assertEquals(expected.toSet(), index.near(latitude, longitude, radius).toSet())
        }
    }

    /** O ponto do OpenStreetMap pode ser o da outra pista: o par não herda o sentido. */
    @Test
    fun `par com radar oficial avisa dos dois lados`() {
        val official = at(10.0, right = 5.0).copy(heading = 180)
        assertEquals(listOf(null), Twins.union(listOf(at(0.0)), listOf(official)).map { it.heading })
        assertEquals(listOf(180), Twins.union(emptyList(), listOf(official)).map { it.heading })
        assertEquals(1, drive(listOf(at(0.0)), listOf(official)).size)
    }
}
