package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class MotionTest {
    private val motion = Motion()

    private fun Motion.at(second: Int, meters: Double, speed: Double? = null, bearing: Double? = null, accuracy: Double = 5.0) =
        fix(-22.5 + meters / Geo.METERS_PER_DEGREE, -46.0, speed, bearing, accuracy, second * 1_000L)

    @Test
    fun `o que o GPS informa não muda`() {
        for (second in 0..30) {
            val fix = motion.at(second, second * 20.0, speed = 7.0, bearing = 123.0)
            assertEquals(Fix(-22.5 + second * 20.0 / Geo.METERS_PER_DEGREE, -46.0, 7.0, 123.0, 5.0), fix)
        }
        assertEquals(0.0, motion.at(31, 620.0, speed = 0.0).speedMps, 0.0)
        assertNull(motion.at(32, 640.0, speed = 0.0).bearing)
    }

    @Test
    fun `sem velocidade nem rumo, calcula pelo caminho`() {
        val fixes = (0..10).map { motion.at(it, it * 20.0) }
        assertEquals(0.0, fixes[2].speedMps, 0.0)
        for (fix in fixes.drop(3)) {
            assertEquals(20.0, fix.speedMps, 0.1)
            assertEquals(0.0, Geo.angleDifference(0.0, fix.bearing!!), 0.1)
        }
    }

    @Test
    fun `completa só o rumo quando a velocidade veio`() {
        val fix = (0..5).map { motion.at(it, it * 20.0, speed = 19.0) }.last()
        assertEquals(19.0, fix.speedMps, 0.0)
        assertEquals(0.0, Geo.angleDifference(0.0, fix.bearing!!), 0.1)
    }

    @Test
    fun `parado, o erro do GPS não vira movimento`() {
        val random = Random(7)
        repeat(3_600) { assertTrue(motion.at(it, random.nextGaussian() * 1.5).speedMps < 2.8) }
    }

    @Test
    fun `depois de parar, volta a zero em 10 segundos`() {
        for (second in 0..10) motion.at(second, second * 20.0)
        val fix = (11..21).map { motion.at(it, 200.0) }.last()
        assertEquals(0.0, fix.speedMps, 0.0)
        assertNull(fix.bearing)
    }

    @Test
    fun `salto da posição e hora que volta não viram velocidade`() {
        for (second in 0..5) motion.at(second, second * 20.0)
        for (second in 6..8) assertEquals(0.0, motion.at(second, 5_000.0 + second * 20).speedMps, 0.0)
        assertEquals(20.0, motion.at(9, 5_180.0).speedMps, 0.1)
        assertEquals(0.0, motion.at(3, 5_200.0).speedMps, 0.0)
    }

    /** O caso que emudecia o app: GPS que só manda a posição, também com precisão ruim. */
    @Test
    fun `avisa do radar sem velocidade nem rumo do GPS`() {
        val camera = AlertPoint(-22.5 + 2_000 / Geo.METERS_PER_DEGREE, -46.0, AlertType.FIXED_CAMERA, 60)
        val cases = listOf(30, 60, 80, 110).flatMap { listOf(it to 5.0, it to 50.0) }
        for ((kmh, accuracy) in cases) {
            fun events(informed: Boolean): List<AlertEvent> {
                val engine = AlertEngine(AlertIndex(listOf(camera)))
                val motion = Motion()
                val speed = kmh / 3.6
                return (0..(2_200 / speed).toInt()).flatMap {
                    val fix = motion.at(it, it * speed, speed.takeIf { informed }, 0.0.takeIf { informed }, accuracy)
                    engine.update(fix).events
                }
            }
            val expected = events(informed = true)
            val got = events(informed = false)
            assertTrue(expected.isNotEmpty())
            assertEquals("$kmh km/h", expected.map { it::class }, got.map { it::class })
            assertEquals("$kmh km/h", expected.first().distance, got.first().distance, kmh / 3.6 + 1)
        }
    }
}
