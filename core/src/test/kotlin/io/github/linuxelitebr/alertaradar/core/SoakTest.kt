package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SoakTest {
    /** 100 horas de trajeto errático numa área densa: o estado interno não pode crescer com o tempo. */
    @Test
    fun `memoria do motor nao cresce com o tempo de uso`() {
        val random = Random(7)
        val points = List(3_000) {
            AlertPoint(
                -23.0 + random.nextDouble(0.1), -46.0 + random.nextDouble(0.1),
                AlertType.entries.random(random), listOf(null, 40, 60, 80).random(random),
            )
        }
        val engine = AlertEngine(AlertIndex(points))
        var lat = -22.95
        var lon = -45.95
        var heading = 0.0
        var largest = 0
        repeat(360_000) {
            heading = (heading + random.nextDouble(-15.0, 15.0)).mod(360.0)
            if (lat !in -23.0..-22.9 || lon !in -46.0..-45.9) heading = Geo.bearing(lat, lon, -22.95, -45.95)
            val speed = random.nextDouble(0.0, 33.0)
            move(lat, lon, heading, speed).let { (y, x) ->
                lat = y
                lon = x
            }
            engine.update(Fix(lat, lon, speed, heading.takeIf { random.nextInt(20) > 0 }, random.nextDouble(120.0)))
            largest = maxOf(largest, engine.trackedCount)
        }
        println("Máximo de pontos acompanhados em 100 h: $largest")
        assertTrue("Acompanhados: $largest", largest < 200)
    }

    @Test
    fun `posicoes absurdas nao causam erro`() {
        val engine = AlertEngine(AlertIndex(listOf(AlertPoint(-23.0, -46.0, AlertType.FIXED_CAMERA, 60))))
        val odd = listOf(0.0, -0.0, 90.0, -90.0, 180.0, -180.0, 1e9, -1e9, Double.NaN, Double.POSITIVE_INFINITY)
        for (lat in odd) {
            for (lon in odd) {
                for (speed in odd) {
                    for (bearing in odd) {
                        engine.update(Fix(lat, lon, speed, bearing, 0.0))
                    }
                }
            }
        }
    }
}
