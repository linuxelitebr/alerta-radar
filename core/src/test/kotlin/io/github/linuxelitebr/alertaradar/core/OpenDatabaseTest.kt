package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** A base do OpenStreetMap que vai no APK, em dados/openstreetmap.csv. */
class OpenDatabaseTest {
    private val file = File(System.getProperty("baseAberta"))
    private val points = file.reader().use(CsvParser::parse)

    @Test
    fun `base completa, com credito e licenca`() {
        val header = file.useLines { lines -> lines.takeWhile { it.startsWith("#") }.joinToString() }
        assertTrue(header, "OpenStreetMap" in header && "ODbL" in header)
        assertEquals(0, points.skippedLines)
        val count = points.points.groupingBy { it.type }.eachCount()
        assertEquals(setOf(AlertType.FIXED_CAMERA, AlertType.SPEED_BUMP, AlertType.TOLL), count.keys)
        assertTrue("$count", count.getValue(AlertType.FIXED_CAMERA) > 9_000 && count.getValue(AlertType.SPEED_BUMP) > 80_000)
        assertTrue(points.points.all { it.latitude in -34.0..5.5 && it.longitude in -74.0..-28.0 })
    }

    @Test
    fun `radares oficiais somam sem calar nenhum`() {
        val file = File(System.getProperty("baseOficial"))
        val header = file.useLines { lines -> lines.takeWhile { it.startsWith("#") }.joinToString() }
        assertTrue(header, listOf("ANTT", "DER-SP", "Mogi", "Pardal", "OpenStreetMap", "ODbL").all { it in header })
        val official = file.reader().use(CsvParser::parse)
        assertEquals(0, official.skippedLines)
        assertTrue("${official.points.size}", official.points.size > 4_000)
        assertTrue(official.points.all { it.type.group == AlertType.FIXED_CAMERA.group })

        val union = Twins.union(points.points, official.points)
        assertTrue(union.size in points.points.size + 1_000..points.points.size + official.points.size)
        val index = AlertIndex(union)
        for (point in official.points + points.points.filter { it.type == AlertType.FIXED_CAMERA }) {
            val near = index.near(point.latitude, point.longitude, 50.0).filter { it.type.group == point.type.group }
            val limit = point.speedLimit
            assertTrue("$point", near.any { limit == null || (it.speedLimit ?: limit + 1) <= limit })
        }
    }

    /** A segunda base é a própria aberta deslocada, com falhas: simula o arquivo importado sem usar dados de terceiros. */
    @Test
    fun `somar outra base nao cala nem atrasa nenhum radar`() {
        val random = Random(1)
        val cameras = points.points.filter { it.type == AlertType.FIXED_CAMERA }
        val other = cameras.filter { random.nextInt(3) > 0 }.map {
            val (y, x) = move(it.latitude, it.longitude, random.nextDouble(360.0), random.nextDouble(45.0))
            AlertPoint(y, x, it.type, it.speedLimit)
        }
        val merged = Twins.merge(other, points.points)
        assertTrue("Pares: ${merged.twins.size / 2}", merged.twins.size / 2 > other.size * 0.6)
        assertTrue(merged.points.size >= other.size + points.points.size - 5)

        val index = AlertIndex(merged)
        val config = AlertConfig(progressiveBeeps = true)
        for (point in cameras.shuffled(random).take(1_500)) {
            val heading = random.nextDouble(360.0)
            val step = listOf(40.0, 60.0, 80.0, 110.0).random(random) / 3.6
            fun warnings(index: AlertIndex): Pair<Double?, Boolean> {
                val engine = AlertEngine(index, config)
                var spokenAt: Double? = null
                var beeping = false
                var meters = -1_500.0
                while (meters < -1) {
                    val (y, x) = move(point.latitude, point.longitude, heading, meters)
                    val result = engine.update(Fix(y, x, step, heading))
                    val spoken = result.events.any {
                        it is AlertEvent.Approaching && it.point.type.group == point.type.group &&
                            Geo.distance(it.point.latitude, it.point.longitude, point.latitude, point.longitude) <= 80
                    }
                    if (spoken && spokenAt == null) spokenAt = meters
                    beeping = result.proximity != null
                    meters += step
                }
                return spokenAt to beeping
            }
            val alone = requireNotNull(warnings(AlertIndex(listOf(point))).first)
            val (spokenAt, beeping) = warnings(index)
            assertTrue("Atrasado ou perdido: $point, $alone, $spokenAt", spokenAt != null && spokenAt <= alone + 2 * step)
            assertTrue("Mudo na passagem: $point", beeping)
        }
    }
}
