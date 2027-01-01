package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** Roda apenas quando existe uma base em `dados-locais/`. */
class LocalDatabaseTest {
    @Test
    fun `todo ponto sorteado e anunciado antes da passagem`() {
        val file = File(System.getProperty("baseLocal") ?: "")
        assumeTrue("Sem base local", file.isFile)
        val result = CsvParser.parse(file.reader())
        println("Pontos: ${result.points.size}; linhas ignoradas: ${result.skippedLines}")
        println(result.points.groupingBy { it.type.label }.eachCount())
        assertEquals("Tipos não reconhecidos", 0, result.points.count { it.type == AlertType.OTHER })

        fun bundled(name: String) = File(System.getProperty(name)).reader().use(CsvParser::parse).points
        val open = Twins.union(bundled("baseAberta"), bundled("baseOficial"))
        val index = AlertIndex(Twins.merge(result.points, open))
        println("Com a base aberta: ${index.points.size} pontos, ${index.points.count { index.twinOf(it) != null } / 2} pares")
        val random = Random(1)
        val sample = result.points.shuffled(random).take(5000)
        var updates = 0
        val start = System.nanoTime()
        val missed = sample.filter { p ->
            val kmh = listOf(30.0, 60.0, 80.0, 110.0).random(random)
            val events = AlertEngine(index).drive(p.latitude, p.longitude, random.nextDouble(360.0), kmh)
                .filterIsInstance<AlertEvent.Approaching>()
            updates += (2000 / (kmh / 3.6)).toInt()
            // Vale o próprio ponto ou outro do mesmo grupo a até 80 m que o representou.
            events.none {
                it.point.type.group == p.type.group &&
                    Geo.distance(it.point.latitude, it.point.longitude, p.latitude, p.longitude) <= 80
            }
        }
        val micros = (System.nanoTime() - start) / updates / 1000
        println("Simulados: ${sample.size}; perdidos: ${missed.size}; $micros µs por posição")
        assertTrue("Perdidos: ${missed.take(5)}", missed.isEmpty())
    }
}
