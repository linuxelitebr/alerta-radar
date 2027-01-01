package io.github.linuxelitebr.alertaradar.core.map

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/** Projeção dos mapas da web: o mundo inteiro em um quadrado de lado 1, com y crescendo para o sul. */
object Mercator {
    fun x(longitude: Double) = (longitude + 180) / 360

    fun y(latitude: Double) = (1 - ln(tan(PI / 4 + latitude * PI / 360)) / PI) / 2

    fun longitude(x: Double) = x * 360 - 180

    fun latitude(y: Double) = (2 * atan(exp(PI * (1 - 2 * y))) - PI / 2) * 180 / PI
}

/** O que está no centro da tela e o quanto está ampliado. Cada unidade de [zoom] dobra o tamanho. */
data class MapCamera(val x: Double, val y: Double, val zoom: Double) {
    /** Pixels por volta ao mundo. */
    fun scale(density: Float) = TILE * density * 2.0.pow(zoom)

    fun pan(dx: Float, dy: Float, density: Float): MapCamera {
        val scale = scale(density)
        return copy(x = x - dx / scale, y = y - dy / scale).limited()
    }

    /** O ponto sob os dedos, a ([fromCenterX], [fromCenterY]) pixels do centro, não sai do lugar. */
    fun zoomBy(levels: Double, fromCenterX: Float, fromCenterY: Float, density: Float): MapCamera {
        val changed = copy(zoom = (zoom + levels).coerceIn(MIN_ZOOM, MAX_ZOOM))
        val shift = 1 / scale(density) - 1 / changed.scale(density)
        return changed.copy(x = x + fromCenterX * shift, y = y + fromCenterY * shift).limited()
    }

    private fun limited() = copy(x = x.coerceIn(WEST, EAST), y = y.coerceIn(NORTH, SOUTH))

    companion object {
        private const val TILE = 256.0
        const val MIN_ZOOM = 3.5
        const val MAX_ZOOM = 17.5

        // Arrastar para longe do Brasil só levaria a uma tela vazia.
        private val WEST = Mercator.x(-76.0)
        private val EAST = Mercator.x(-27.0)
        private val NORTH = Mercator.y(7.0)
        private val SOUTH = Mercator.y(-36.0)

        val BRAZIL = at(-15.0, -53.5, 3.7)

        fun covers(latitude: Double, longitude: Double) =
            Mercator.x(longitude) in WEST..EAST && Mercator.y(latitude) in NORTH..SOUTH

        fun at(latitude: Double, longitude: Double, zoom: Double) =
            MapCamera(Mercator.x(longitude), Mercator.y(latitude), zoom).limited()
    }
}

/** A câmera numa tela de tamanho conhecido: converte entre o mapa e os pixels. */
class MapFrame(val camera: MapCamera, val width: Float, val height: Float, density: Float) {
    val scale = camera.scale(density)
    val west = camera.x - width / 2 / scale
    val east = camera.x + width / 2 / scale
    val north = camera.y - height / 2 / scale
    val south = camera.y + height / 2 / scale

    fun screenX(x: Double) = ((x - west) * scale).toFloat()
    fun screenY(y: Double) = ((y - north) * scale).toFloat()

    /** Em pixels, de um lugar do mapa a um ponto da tela. */
    fun distance(mapX: Double, mapY: Double, x: Float, y: Float) = hypot(screenX(mapX) - x, screenY(mapY) - y)

    /** As células de [side] graus à vista, da mais perto do centro para a mais longe. */
    fun cells(side: Double): List<Pair<Int, Int>> {
        val columns = index(Mercator.longitude(west), side)..index(Mercator.longitude(east), side)
        val rows = index(Mercator.latitude(south), side)..index(Mercator.latitude(north), side)
        val column = Mercator.longitude(camera.x) / side - 0.5
        val row = Mercator.latitude(camera.y) / side - 0.5
        return columns.flatMap { c -> rows.map { r -> c to r } }
            .sortedBy { (c, r) -> (c - column) * (c - column) + (r - row) * (r - row) }
    }

    private fun index(degrees: Double, side: Double) = floor(degrees / side).toInt()
}
