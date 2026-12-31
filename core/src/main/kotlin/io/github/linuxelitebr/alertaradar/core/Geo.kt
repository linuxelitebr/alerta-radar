package io.github.linuxelitebr.alertaradar.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Aproximação plana: erro desprezível nas distâncias usadas aqui (poucos quilômetros). */
object Geo {
    const val METERS_PER_DEGREE = 111_195.0

    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        hypot(north(lat1, lat2), east(lat1, lon1, lat2, lon2))

    /** Rumo de 0 a 360 graus, com 0 no norte e sentido horário. */
    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        (atan2(east(lat1, lon1, lat2, lon2), north(lat1, lat2)) * 180 / PI + 360) % 360

    fun angleDifference(a: Double, b: Double): Double = abs((a - b + 540).mod(360.0) - 180)

    /** Latitude e longitude a [meters] daqui, no rumo dado; negativo anda para trás. */
    fun move(latitude: Double, longitude: Double, bearing: Double, meters: Double): Pair<Double, Double> {
        val angle = bearing * PI / 180
        val newLatitude = latitude + meters * cos(angle) / METERS_PER_DEGREE
        val perDegree = METERS_PER_DEGREE * cos((latitude + newLatitude) / 2 * PI / 180)
        return newLatitude to longitude + meters * sin(angle) / perDegree
    }

    private fun north(lat1: Double, lat2: Double) = (lat2 - lat1) * METERS_PER_DEGREE

    private fun east(lat1: Double, lon1: Double, lat2: Double, lon2: Double) =
        (lon2 - lon1) * METERS_PER_DEGREE * cos((lat1 + lat2) / 2 * PI / 180)
}
