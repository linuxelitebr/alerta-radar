package io.github.linuxelitebr.alertaradar.core

import java.io.BufferedReader
import java.io.Reader
import java.text.Normalizer
import java.util.Locale

data class ParseResult(val points: List<AlertPoint>, val skippedLines: Int)

/**
 * Lê o formato `longitude,latitude,Descrição - 60 kmh@60`, sem cabeçalho.
 * Linhas iniciadas por `#` são comentários.
 * Linhas inválidas são contadas e ignoradas; elas não impedem a leitura das demais.
 */
object CsvParser {
    private val names = mapOf(
        "radar fixo" to AlertType.FIXED_CAMERA,
        "radar movel" to AlertType.MOBILE_CAMERA,
        "semaforo com radar" to AlertType.TRAFFIC_LIGHT_SPEED,
        "semaforo com camera" to AlertType.TRAFFIC_LIGHT_CAMERA,
        "lombada" to AlertType.SPEED_BUMP,
        "pedagio" to AlertType.TOLL,
        "policia rodoviaria" to AlertType.POLICE,
    )
    private val accents = Regex("\\p{Mn}+")

    /** Mesmo formato que [parse] lê. O rótulo do tipo serve de descrição. */
    fun format(points: List<AlertPoint>): String = points.joinToString("") {
        val limit = it.speedLimit ?: 0
        String.format(Locale.ROOT, "%.6f,%.6f,%s - %d kmh@%d\n", it.longitude, it.latitude, it.type.label, limit, limit)
    }

    fun parse(reader: Reader): ParseResult {
        val points = LinkedHashSet<AlertPoint>()
        val types = HashMap<String, AlertType>()
        var skipped = 0
        BufferedReader(reader).forEachLine { raw ->
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isNotEmpty() && !line.startsWith('#')) {
                val point = parseLine(line, types)
                if (point == null) skipped++ else points += point
            }
        }
        return ParseResult(points.toList(), skipped)
    }

    private fun parseLine(line: String, types: MutableMap<String, AlertType>): AlertPoint? {
        val fields = line.split(',', limit = 3)
        if (fields.size < 3) return null
        val longitude = fields[0].trim().toDoubleOrNull() ?: return null
        val latitude = fields[1].trim().toDoubleOrNull() ?: return null
        // A comparação por intervalo também rejeita NaN.
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null

        val description = fields[2].trim().trim('"')
        val name = description.substringBefore('@').substringBefore(" - ")
        if (name.isBlank()) return null
        val type = types.getOrPut(name) { names[normalize(name)] ?: AlertType.OTHER }
        val limit = description.substringAfterLast('@', "").trim().toIntOrNull()?.takeIf { it in 1..200 }
        return AlertPoint(latitude, longitude, type, limit)
    }

    private fun normalize(text: String) =
        Normalizer.normalize(text.trim(), Normalizer.Form.NFD).replace(accents, "").lowercase(Locale.ROOT)
}
