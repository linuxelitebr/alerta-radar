package io.github.linuxelitebr.alertaradar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.StringReader

class CsvParserTest {
    private fun parse(text: String) = CsvParser.parse(StringReader(text))

    @Test
    fun `le longitude antes de latitude`() {
        val point = parse("-43.030287,-22.665031,Radar Fixo - 30 kmh@30").points.single()
        assertEquals(AlertPoint(-22.665031, -43.030287, AlertType.FIXED_CAMERA, 30), point)
    }

    @Test
    fun `le o sentido so quando a base informa`() {
        val lines = listOf("ANTT+DNIT rumo 92@80", "ANTT rumo 92", "ANTT@80", "ANTT rumo 400@80", "rumo norte@80")
        val points = lines.flatMap { parse("-43.0,-22.0,Radar Fixo - $it").points }
        assertEquals(listOf(92, 92, null, null, null), points.map { it.heading })
        assertEquals(listOf(80, null, 80, 80, 80), points.map { it.speedLimit })
    }

    @Test
    fun `velocidade zero significa sem limite`() {
        assertNull(parse("-43.0,-22.0,Lombada - 0 kmh@0").points.single().speedLimit)
    }

    @Test
    fun `reconhece todos os tipos com ou sem acento`() {
        val names = listOf(
            "Radar Fixo", "Radar Móvel", "Semaforo com Radar", "Semáforo com Câmera",
            "Lombada", "Pedagio", "Policia Rodoviaria", "Buraco",
        )
        val text = names.mapIndexed { i, n -> "-43.$i,-22.0,$n - 0 kmh@0" }.joinToString("\n")
        assertEquals(AlertType.entries, parse(text).points.map { it.type })
    }

    @Test
    fun `ignora linhas invalidas, vazias e repetidas`() {
        val result = parse(
            """
            longitude,latitude,descricao
            -43.0,-22.0,Radar Fixo - 60 kmh@60

            -43.0,-22.0,Radar Fixo - 60 kmh@60
            NaN,-22.0,Radar Fixo - 60 kmh@60
            -43.0,-122.0,Radar Fixo - 60 kmh@60
            -43.0
            """.trimIndent(),
        )
        assertEquals(1, result.points.size)
        assertEquals(4, result.skippedLines)
    }

    @Test
    fun `aceita BOM e quebras de linha do Windows`() {
        val result = parse("\uFEFF-43.0,-22.0,Radar Fixo - 60 kmh@60\r\n-43.1,-22.0,Pedagio - 0 kmh@0\r\n")
        assertEquals(2, result.points.size)
        assertEquals(60, result.points[0].speedLimit)
    }

    @Test
    fun `o que foi exportado volta igual`() {
        val points = AlertType.entries.mapIndexed { i, type ->
            AlertPoint(-23.123456 - i, -46.654321, type, if (type.enforcesSpeed) 60 else null)
        }
        val result = CsvParser.parse(CsvParser.format(points).reader())
        assertEquals(points, result.points)
        assertEquals(0, result.skippedLines)
    }

    @Test
    fun `reconhece o mesmo ponto marcado de novo`() {
        val point = AlertPoint(-23.0, -46.0, AlertType.SPEED_BUMP, null)
        val index = AlertIndex(listOf(point))
        assertEquals(true, index.hasSame(point.copy(latitude = -23.0002)))
        assertEquals(false, index.hasSame(point.copy(latitude = -23.0005)))
        assertEquals(false, index.hasSame(point.copy(type = AlertType.TOLL)))
    }

    /** Valida o que chega por pull request. */
    @Test
    fun `a base da comunidade e valida`() {
        val result = java.io.File(System.getProperty("baseComunidade")!!).reader().use(CsvParser::parse)
        assertEquals("Linhas inválidas", 0, result.skippedLines)
        for (point in result.points) {
            assertEquals("Tipo desconhecido: $point", false, point.type == AlertType.OTHER)
            assertEquals("Fora do Brasil: $point", true, point.latitude in -34.0..5.5 && point.longitude in -74.0..-28.0)
        }
    }

    @Test
    fun `leitura rapida de numeros da o mesmo resultado`() {
        val random = kotlin.random.Random(1)
        val common = (1..20_000).map {
            val decimals = random.nextInt(9)
            String.format(java.util.Locale.ROOT, "%.${decimals}f", random.nextDouble(-180.0, 180.0))
        }
        val odd = listOf("", "-", ".", "-.", "1.", ".5", "-0.0", "0", "+1", "1e2", " 1.5 ", "1.2.3", "abc") +
            listOf("NaN", "1".repeat(30), "--1", "1,5")
        for (text in common + odd) {
            val expected = text.trim().toDoubleOrNull()
            assertEquals(text, expected, CsvParser.parseDegrees(text))
        }
    }
}
