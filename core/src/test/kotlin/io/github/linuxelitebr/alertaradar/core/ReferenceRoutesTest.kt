package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.hypot

/**
 * Percorre trechos reais de rodovia com as bases do app. Com a pasta das bases anteriores, a automação mensal
 * também compara as duas; quem decide pelo resultado é scripts/osm/trechos.py.
 */
class ReferenceRoutesTest {
    private class Leg(val from: Fix, val to: Fix) {
        val meters = Geo.distance(from.latitude, from.longitude, to.latitude, to.longitude)

        /** Distância do ponto ao segmento, em metros. */
        fun distanceTo(point: AlertPoint): Double {
            val (x, y) = offset(point.latitude, point.longitude)
            val (dx, dy) = offset(to.latitude, to.longitude)
            val along = ((x * dx + y * dy) / (meters * meters)).coerceIn(0.0, 1.0)
            return hypot(x - along * dx, y - along * dy)
        }

        private fun offset(latitude: Double, longitude: Double): Pair<Double, Double> {
            val north = (latitude - from.latitude) * Geo.METERS_PER_DEGREE
            val east = Geo.distance(from.latitude, from.longitude, from.latitude, longitude)
            return (if (longitude < from.longitude) -east else east) to north
        }
    }

    private class Route(val name: String, val legs: List<Leg>)

    /** [onRoad] são os radares da pista percorrida; [spoken], os falados, e [aside], os falados fora dela. */
    private class Drive(val onRoad: Set<AlertPoint>, val spoken: List<AlertPoint>, val aside: Int) {
        fun missed(points: Set<AlertPoint>) = points.filter { point -> spoken.none { distance(it, point) <= REPRESENTED_METERS } }
    }

    private val routes = requireNotNull(javaClass.getResource("/trechos.csv")).readText().lines()
        .filter { it.isNotBlank() && !it.startsWith("#") }.map { line ->
            val (name, numbers) = line.split(';')
            val fixes = numbers.split(' ').map(String::toDouble).chunked(3).map { (y, x, kmh) -> Fix(y, x, kmh / 3.6, null) }
            Route(name, fixes.zipWithNext(::Leg).filter { it.meters > 0.5 })
        }

    @Test
    fun `nenhum radar da pista passa sem aviso`() {
        assertEquals(6, routes.size)
        val now = drive(bases(File(System.getProperty("baseAberta")), File(System.getProperty("baseOficial"))))
        for ((name, drive) in now) {
            println("$name: ${drive.onRoad.size} radares na pista, ${drive.spoken.size} falas, ${drive.aside} fora dela")
            assertEquals("$name: sem aviso", emptyList<AlertPoint>(), drive.missed(drive.onRoad))
        }
        assertTrue(now.values.sumOf { it.onRoad.size } > 100)

        val folder = System.getProperty("basesAnteriores").ifEmpty { return }
        val before = drive(bases(File(folder, "openstreetmap.csv"), File(folder, "oficiais.csv")))
        File(System.getProperty("relatorioTrechos")).printWriter().use { report ->
            for ((name, drive) in now) {
                val old = before.getValue(name)
                report.println("avisos;$name;${old.aside};${drive.aside}")
                for (point in drive.missed(old.onRoad)) report.println("perdido;$name;${point.latitude};${point.longitude}")
            }
        }
    }

    private fun bases(open: File, official: File): AlertIndex {
        val (main, extra) = listOf(open, official).map { it.reader().use(CsvParser::parse).points }
        return AlertIndex(Twins.union(main, extra))
    }

    private fun drive(index: AlertIndex) = routes.associate { it.name to drive(it, index) }

    private fun drive(route: Route, index: AlertIndex): Drive {
        val engine = AlertEngine(index, AlertConfig(progressiveBeeps = true))
        val onRoad = LinkedHashSet<AlertPoint>()
        val spoken = ArrayList<AlertPoint>()
        var next = 0.0
        var driven = 0.0
        for (leg in route.legs) {
            val (from, to) = leg.from to leg.to
            val heading = Geo.bearing(from.latitude, from.longitude, to.latitude, to.longitude)
            // No começo do trecho não há distância para avisar.
            if (driven > WARM_UP_METERS) {
                index.near(from.latitude, from.longitude, leg.meters + ROAD_METERS)
                    .filterTo(onRoad) { it.type.group == AlertGroup.ENFORCEMENT && leg.distanceTo(it) <= ROAD_METERS }
            }
            while (next < leg.meters) {
                val (y, x) = Geo.move(from.latitude, from.longitude, heading, next)
                for (event in engine.update(Fix(y, x, from.speedMps, heading, 5.0)).events) {
                    val warns = event is AlertEvent.Approaching || event is AlertEvent.Another
                    if (warns && event.point.type.group == AlertGroup.ENFORCEMENT) spoken += event.point
                }
                next += from.speedMps
            }
            next -= leg.meters
            driven += leg.meters
        }
        val aside = spoken.count { point -> route.legs.none { near(it, point) && it.distanceTo(point) <= ROAD_METERS } }
        return Drive(onRoad, spoken, aside)
    }

    private fun near(leg: Leg, point: AlertPoint) =
        Geo.distance(leg.from.latitude, leg.from.longitude, point.latitude, point.longitude) <= leg.meters + ROAD_METERS

    private companion object {
        const val WARM_UP_METERS = 1_000.0

        /** Mais longe que isso do traçado, em geral é outra pista ou outra via. */
        const val ROAD_METERS = 20.0

        /** O motor deixa um radar já falado representar os vizinhos até esta distância. */
        const val REPRESENTED_METERS = 80.0

        fun distance(a: AlertPoint, b: AlertPoint) = Geo.distance(a.latitude, a.longitude, b.latitude, b.longitude)
    }
}
