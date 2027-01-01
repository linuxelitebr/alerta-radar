package io.github.linuxelitebr.alertaradar.map

import android.graphics.Path
import io.github.linuxelitebr.alertaradar.core.map.LinePath
import io.github.linuxelitebr.alertaradar.core.map.MapCell
import io.github.linuxelitebr.alertaradar.core.map.MapKind
import io.github.linuxelitebr.alertaradar.core.map.MapPlace

/** Uma célula pronta para desenhar: um traço por tipo de via e os nomes. */
class CellArt(cell: MapCell) {
    val originX = cell.originX
    val originY = cell.originY
    val unit = cell.unit
    val paths = arrayOfNulls<Path>(MapKind.COUNT)
    val labels: List<LinePath> = cell.labels().map(::LinePath)
    val places: List<MapPlace>
    val stations: List<MapPlace>

    /** Quanto ocupa, em pontos. */
    val weight = WEIGHT_EMPTY + cell.lines.sumOf { it.points.size / 2 } + cell.places.size

    init {
        val (fuel, towns) = cell.places.partition { it.rank == MapPlace.FUEL }
        stations = fuel
        places = towns
        for (line in cell.lines) {
            val path = paths.getOrNull(line.kind) ?: Path().also {
                it.fillType = Path.FillType.EVEN_ODD
                if (line.kind < paths.size) paths[line.kind] = it
            }
            val points = line.points
            if (points.size < 4) continue
            path.moveTo(points[0], points[1])
            for (i in 2 until points.size step 2) path.lineTo(points[i], points[i + 1])
            if (MapKind.isArea(line.kind)) path.close()
        }
    }

    private companion object {
        const val WEIGHT_EMPTY = 50
    }
}
