package io.github.linuxelitebr.alertaradar.core

import kotlin.math.roundToInt

/** Marcado com o carro andando, à espera de o usuário dizer o que há ali. Não gera aviso. */
data class PendingPoint(
    val latitude: Double,
    val longitude: Double,
    /** Rumo em graus no momento do toque, ou null se o GPS não informou. */
    val bearing: Double?,
    val markedAt: Long,
) {
    /** Desloca pela linha do rumo: negativo é antes do toque. Sem rumo, não sai do lugar. */
    fun moved(meters: Int): Pair<Double, Double> =
        if (bearing == null) latitude to longitude else Geo.move(latitude, longitude, bearing, meters.toDouble())
}

/** Decide se um toque no "+" vira ponto. */
object Marking {
    /** Pior que isso, o ponto poderia cair em outra rua. */
    const val MAX_ACCURACY_METERS = 30.0

    /** A 100 km/h, uma posição de 3 s atrás já ficou a mais de 80 m. */
    private const val MAX_AGE_MS = 3_000L
    private const val REPEAT_MS = 3_000L
    private const val REPEAT_METERS = 100.0
    private const val SAME_PLACE_METERS = 15.0

    /** 0 é o que [Fix] traz quando o GPS não informa a precisão. */
    fun isPrecise(fix: Fix) = fix.accuracyMeters > 0 && fix.accuracyMeters <= MAX_ACCURACY_METERS

    fun isUsable(fix: Fix, ageMs: Long) = isPrecise(fix) && ageMs <= MAX_AGE_MS

    /** Quem não tem certeza se o toque valeu toca de novo: é o mesmo ponto. */
    fun isRepeat(new: PendingPoint, pending: List<PendingPoint>) = pending.any {
        val distance = Geo.distance(it.latitude, it.longitude, new.latitude, new.longitude)
        distance <= SAME_PLACE_METERS || (distance <= REPEAT_METERS && new.markedAt - it.markedAt in 0..REPEAT_MS)
    }
}

/** Uma linha por ponto: `hora,longitude,latitude,rumo`, com o rumo vazio se desconhecido. */
object PendingFormat {
    fun format(points: List<PendingPoint>): String = points.joinToString("") {
        "${it.markedAt},${it.longitude},${it.latitude},${it.bearing?.roundToInt() ?: ""}\n"
    }

    /** Uma linha danificada não leva as outras junto. */
    fun parse(text: String): List<PendingPoint> = text.lineSequence().mapNotNull(::parseLine).toList()

    private fun parseLine(line: String): PendingPoint? {
        val fields = line.trim().split(',')
        if (fields.size != 4) return null
        val markedAt = fields[0].toLongOrNull() ?: return null
        val longitude = fields[1].toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return null
        val latitude = fields[2].toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return null
        return PendingPoint(latitude, longitude, fields[3].toDoubleOrNull()?.takeIf { it in 0.0..360.0 }, markedAt)
    }
}
