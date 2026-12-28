package io.github.linuxelitebr.alertaradar.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Desloca um ponto [forward] metros no rumo [heading] e [right] metros para a direita dele. */
fun move(lat: Double, lon: Double, heading: Double, forward: Double, right: Double = 0.0): Pair<Double, Double> {
    val h = heading * PI / 180
    val north = forward * cos(h) - right * sin(h)
    val east = forward * sin(h) + right * cos(h)
    return lat + north / Geo.METERS_PER_DEGREE to
        lon + east / (Geo.METERS_PER_DEGREE * cos(lat * PI / 180))
}

/** Percurso reto a uma posição por segundo, passando por (lat, lon) no metro zero. */
fun AlertEngine.drive(
    lat: Double, lon: Double, heading: Double, kmh: Double, from: Double = -1500.0, to: Double = 500.0,
): List<AlertEvent> {
    val step = kmh / 3.6
    return generateSequence(from) { it + step }.takeWhile { it <= to }.flatMap {
        val (y, x) = move(lat, lon, heading, it)
        update(Fix(y, x, step, heading, 5.0)).events
    }.toList()
}
