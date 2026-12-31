package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.floor

/**
 * Quantos pontos o app examina a cada posição do GPS, nos lugares mais densos da base que vai no APK.
 * Ao contrário do tempo de CPU, o número é sempre o mesmo em qualquer máquina.
 */
class WorkloadTest {
    /** Conta também quem percorre a base inteira sem passar pela grade. */
    private class CountedList(private val list: List<AlertPoint>) : AbstractList<AlertPoint>() {
        var reads = 0L
        override val size get() = list.size
        override fun get(index: Int): AlertPoint {
            reads++
            return list[index]
        }
    }

    private val points = File(System.getProperty("baseAberta")).reader().use(CsvParser::parse).points

    @Test
    fun `trabalho por posicao do GPS fica dentro do limite`() {
        val counted = CountedList(points)
        val index = AlertIndex(counted)
        val densest = points.groupBy { floor(it.latitude * 100) to floor(it.longitude * 100) }.values
            .sortedByDescending { it.size }.take(PLACES).map { it.first() }
        counted.reads = 0

        val perPosition = ArrayList<Long>()
        for (place in densest) {
            for (heading in listOf(0.0, 90.0)) {
                val engine = AlertEngine(index, AlertConfig(progressiveBeeps = true))
                for (second in -120..120) {
                    val before = index.examined + counted.reads
                    val (lat, lon) = move(place.latitude, place.longitude, heading, second * SPEED_MPS)
                    engine.update(Fix(lat, lon, SPEED_MPS, heading))
                    perPosition += index.examined + counted.reads - before
                }
            }
        }
        val average = perPosition.average()
        val worst = perPosition.max()
        println("Pontos examinados por posição: média %.0f, máximo %d, em %d posições".format(average, worst, perPosition.size))
        assertTrue("O teste não mediu nada", average > 10)
        assertTrue("Média: $average", average <= MAX_AVERAGE)
        assertTrue("Máximo: $worst", worst <= MAX_WORST)
    }

    private companion object {
        const val PLACES = 50
        const val SPEED_MPS = 60 / 3.6

        // Um terço acima da 0.9.0: média de 298 e máximo de 674. Mudam se a base ganhar pontos.
        const val MAX_AVERAGE = 400.0
        const val MAX_WORST = 900L
    }
}
