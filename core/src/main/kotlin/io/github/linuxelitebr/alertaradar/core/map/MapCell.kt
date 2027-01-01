package io.github.linuxelitebr.alertaradar.core.map

/** Os números são os do arquivo: veja scripts/mapa/gerar.py. */
object MapKind {
    const val MOTORWAY = 0
    const val TRUNK = 1
    const val PRIMARY = 2
    const val SECONDARY = 3
    const val TERTIARY = 4
    const val STREET = 5
    const val WATER = 8
    const val SEA = 9
    const val BORDER = 10
    const val COUNT = 11

    fun isArea(kind: Int) = kind == WATER || kind == SEA
}

/** [points] traz x e y alternados, em unidades da célula. [ref] é a sigla da rodovia, como BR-116. */
class MapLine(val kind: Int, val ref: String, val name: String, val points: FloatArray) {
    val length: Float
        get() {
            var total = 0f
            for (i in 2 until points.size step 2) {
                total += kotlin.math.hypot(points[i] - points[i - 2], points[i + 1] - points[i - 1])
            }
            return total
        }
}

/** [rank]: 0 para capital, 1 para cidade grande, 2 para cidade, 3 para vila ou bairro, [FUEL] para posto. */
class MapPlace(val rank: Int, val name: String, val x: Double, val y: Double) {
    companion object {
        const val FUEL = 4
    }
}

/**
 * Um pedaço do mapa. As posições dos traços são relativas ao canto ([originX], [originY]),
 * para caberem num Float sem perder precisão; cada unidade delas vale [unit] do mundo.
 */
class MapCell(
    val originX: Double,
    val originY: Double,
    val unit: Double,
    val lines: List<MapLine>,
    val places: List<MapPlace>,
) {
    /** Uma via aparece em vários traços. Basta um nome por célula, no traço mais longo. */
    fun labels(): List<MapLine> = lines.asSequence()
        .filter { it.ref.isNotEmpty() || it.name.isNotEmpty() }
        .groupBy { it.ref to it.name }
        .map { (_, same) -> same.maxBy { it.length } }
        .sortedWith(compareBy<MapLine> { it.kind }.thenByDescending { it.length })
}
