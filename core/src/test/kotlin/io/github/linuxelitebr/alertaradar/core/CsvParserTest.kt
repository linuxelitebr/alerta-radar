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
}
