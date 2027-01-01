package io.github.linuxelitebr.alertaradar.core

import java.io.BufferedReader
import java.io.Reader
import java.text.Normalizer
import java.util.Locale

data class ParseResult(val points: List<AlertPoint>, val skippedLines: Int)

/**
 * Lê o formato `longitude,latitude,Descrição - 60 kmh@60`, sem cabeçalho.
 * A base oficial acrescenta o sentido: `Descrição - ANTT rumo 92@60`.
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
        // Poucas descrições se repetem por toda a base: cada uma é interpretada uma vez.
        val kinds = HashMap<String, Kind>()
        var skipped = 0
        BufferedReader(reader).forEachLine { raw ->
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isNotEmpty() && !line.startsWith('#')) {
                val point = parseLine(line, kinds)
                if (point == null) skipped++ else points += point
            }
        }
        return ParseResult(points.toList(), skipped)
    }

    private class Kind(val type: AlertType, val limit: Int?, val heading: Int?)

    private fun parseLine(line: String, kinds: MutableMap<String, Kind>): AlertPoint? {
        val first = line.indexOf(',')
        val second = line.indexOf(',', first + 1)
        if (first < 0 || second < 0) return null
        val longitude = parseDegrees(line.substring(0, first)) ?: return null
        val latitude = parseDegrees(line.substring(first + 1, second)) ?: return null
        // A comparação por intervalo também rejeita NaN.
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
        val text = line.substring(second + 1)
        val kind = kinds[text] ?: parseKind(text)?.also { kinds[text] = it } ?: return null
        return AlertPoint(latitude, longitude, kind.type, kind.limit, kind.heading)
    }

    private fun parseKind(text: String): Kind? {
        val description = text.trim().trim('"')
        val name = description.substringBefore('@').substringBefore(" - ")
        if (name.isBlank()) return null
        val limit = description.substringAfterLast('@', "").trim().toIntOrNull()?.takeIf { it in 1..200 }
        val heading = description.substringBefore('@').substringAfterLast(" rumo ", "").toIntOrNull()?.takeIf { it in 0..359 }
        return Kind(names[normalize(name)] ?: AlertType.OTHER, limit, heading)
    }

    /** O mesmo resultado de toDoubleOrNull, várias vezes mais rápido no formato comum: a base tem mais de 200 mil números. */
    internal fun parseDegrees(text: String): Double? {
        var digits = 0L
        var decimals = -1
        val negative = text.startsWith('-')
        val start = if (negative) 1 else 0
        if (text.length - start !in 1..MAX_EXACT_LENGTH) return text.trim().toDoubleOrNull()
        for (i in start until text.length) {
            val char = text[i]
            when {
                char in '0'..'9' -> {
                    digits = digits * 10 + (char - '0')
                    if (decimals >= 0) decimals++
                }
                char == '.' && decimals < 0 -> decimals = 0
                else -> return text.trim().toDoubleOrNull()
            }
        }
        // Sem dígito nenhum ("-", "."): a leitura comum decide.
        if (text[text.length - 1] !in '0'..'9') return text.trim().toDoubleOrNull()
        // Inteiro e potência de dez exatos: a divisão dá o double mais próximo, como a leitura comum.
        val value = digits / POWERS[decimals.coerceAtLeast(0)]
        return if (negative) -value else value
    }

    /** Até 15 dígitos cabem sem perda num double; o ponto ocupa mais um lugar. */
    private const val MAX_EXACT_LENGTH = 15
    private val POWERS = DoubleArray(MAX_EXACT_LENGTH + 1).also { powers ->
        powers[0] = 1.0
        for (i in 1..MAX_EXACT_LENGTH) powers[i] = powers[i - 1] * 10
    }

    private fun normalize(text: String) =
        Normalizer.normalize(text.trim(), Normalizer.Form.NFD).replace(accents, "").lowercase(Locale.ROOT)
}
