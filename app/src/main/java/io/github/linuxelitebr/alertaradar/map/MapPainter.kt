package io.github.linuxelitebr.alertaradar.map

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import io.github.linuxelitebr.alertaradar.R
import io.github.linuxelitebr.alertaradar.core.map.LinePath
import io.github.linuxelitebr.alertaradar.core.map.MapFrame
import io.github.linuxelitebr.alertaradar.core.map.MapKind
import kotlin.math.floor
import kotlin.math.pow

/** Desenha o mapa de fundo. Tons apagados, para os radares se destacarem. */
class MapPainter(context: Context, private val density: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.barlow_500) ?: Typeface.DEFAULT
        strokeJoin = Paint.Join.ROUND
    }
    private val matrix = Matrix()
    private val path = Path()

    /** O que já foi escrito neste quadro. Um nome que cairia por cima de outro não sai. */
    private val taken = ArrayList<RectF>()

    fun draw(canvas: Canvas, frame: MapFrame, arts: List<CellArt>) {
        canvas.drawColor(Color.BLACK)
        for (kind in ORDER) {
            val width = width(kind, frame.camera.zoom) * density
            if (width <= 0) continue
            for (art in arts) drawKind(canvas, frame, art, kind, width)
        }
        taken.clear()
        for (rank in 0..3) for (art in arts) drawPlaces(canvas, frame, art, rank)
        for (art in arts) drawRoadNames(canvas, frame, art)
    }

    private fun drawKind(canvas: Canvas, frame: MapFrame, art: CellArt, kind: Int, width: Float) {
        val shape = art.paths[kind] ?: return
        val scale = (art.unit * frame.scale).toFloat()
        matrix.setScale(scale, scale)
        matrix.postTranslate(frame.screenX(art.originX), frame.screenY(art.originY))
        val paint = if (MapKind.isArea(kind)) fill else stroke
        paint.color = COLORS[kind]
        paint.strokeWidth = width / scale
        canvas.save()
        canvas.concat(matrix)
        canvas.drawPath(shape, paint)
        canvas.restore()
    }

    private fun drawPlaces(canvas: Canvas, frame: MapFrame, art: CellArt, rank: Int) {
        val zoom = frame.camera.zoom
        if (zoom < PLACE_ZOOM[rank] || (rank < 2 && zoom > 14)) return
        text.textAlign = Paint.Align.CENTER
        text.textSize = PLACE_SIZE[rank] * density
        for (place in art.places) {
            if (place.rank != rank) continue
            val x = frame.screenX(place.x)
            val y = frame.screenY(place.y)
            if (x < 0 || y < 0 || x > frame.width || y > frame.height) continue
            val half = text.measureText(place.name) / 2
            if (!take(x - half, y - text.textSize, x + half, y + text.textSize / 3)) continue
            write(canvas, if (rank == 3) QUIET else STRONG) { canvas.drawText(place.name, x, y, text) }
        }
    }

    private fun drawRoadNames(canvas: Canvas, frame: MapFrame, art: CellArt) {
        val zoom = frame.camera.zoom
        val scale = (art.unit * frame.scale).toFloat()
        val left = frame.screenX(art.originX)
        val top = frame.screenY(art.originY)
        // O espaçamento muda só quando a ampliação dobra; senão os nomes correriam pela via ao ampliar.
        val spacing = SPACING * density / (art.unit * frame.scale / 2.0.pow(zoom - floor(zoom))).toFloat()
        for (label in art.labels) {
            val kind = label.line.kind
            val withRef = label.line.ref.isNotEmpty() && kind <= MapKind.PRIMARY
            val withName = label.line.name.isNotEmpty() && zoom >= nameZoom(kind)
            if (!withRef && !withName) continue
            if (left + label.east * scale < 0 || left + label.west * scale > frame.width) continue
            if (top + label.south * scale < 0 || top + label.north * scale > frame.height) continue
            if (label.length * scale < MIN_ROAD * density) continue
            label.anchors(spacing).forEachIndexed { i, distance ->
                val (x, y) = label.pointAt(distance)
                val px = left + x * scale
                val py = top + y * scale
                if (px < 0 || py < 0 || px > frame.width || py > frame.height) return@forEachIndexed
                // Com os dois, a sigla e o nome se alternam.
                if (withRef && (!withName || i % 2 == 0)) drawRef(canvas, label.line.ref, px, py)
                else if (withName) drawName(canvas, label, distance, scale, left, top)
            }
        }
    }

    private fun drawRef(canvas: Canvas, ref: String, x: Float, y: Float) {
        text.textAlign = Paint.Align.CENTER
        text.textSize = REF_SIZE * density
        val half = text.measureText(ref) / 2 + 5 * density
        val height = text.textSize * 0.75f
        if (!take(x - half, y - height, x + half, y + height)) return
        val radius = 4 * density
        fill.color = REF_BACKGROUND
        canvas.drawRoundRect(x - half, y - height, x + half, y + height, radius, radius, fill)
        text.style = Paint.Style.FILL
        text.color = STRONG
        canvas.drawText(ref, x, y + text.textSize * 0.36f, text)
    }

    private fun drawName(canvas: Canvas, label: LinePath, distance: Float, scale: Float, left: Float, top: Float) {
        text.textAlign = Paint.Align.CENTER
        text.textSize = NAME_SIZE * density
        val window = label.window(distance, text.measureText(label.line.name) * 1.1f / scale) ?: return
        path.rewind()
        var west = Float.MAX_VALUE
        var east = -Float.MAX_VALUE
        var north = Float.MAX_VALUE
        var south = -Float.MAX_VALUE
        for (i in window.indices step 2) {
            val x = left + window[i] * scale
            val y = top + window[i + 1] * scale
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            west = minOf(west, x)
            east = maxOf(east, x)
            north = minOf(north, y)
            south = maxOf(south, y)
        }
        val half = text.textSize / 2
        if (!take(west, north - half, east, south + half)) return
        write(canvas, QUIET) { canvas.drawTextOnPath(label.line.name, path, 0f, text.textSize * 0.36f, text) }
    }

    /** O contorno preto mantém o nome legível em cima das vias. */
    private fun write(canvas: Canvas, color: Int, draw: () -> Unit) {
        text.style = Paint.Style.STROKE
        text.strokeWidth = 3 * density
        text.color = Color.BLACK
        draw()
        text.style = Paint.Style.FILL
        text.color = color
        draw()
    }

    private fun take(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        val gap = 4 * density
        if (taken.any { it.intersects(left - gap, top - gap, right + gap, bottom + gap) }) return false
        taken += RectF(left, top, right, bottom)
        return true
    }

    private companion object {
        val ORDER = intArrayOf(
            MapKind.SEA, MapKind.WATER, MapKind.BORDER, MapKind.STREET, MapKind.TERTIARY, MapKind.SECONDARY,
            MapKind.PRIMARY, MapKind.TRUNK, MapKind.MOTORWAY,
        )
        val COLORS = IntArray(MapKind.COUNT).also {
            it[MapKind.MOTORWAY] = 0xFFA08244.toInt()
            it[MapKind.TRUNK] = 0xFF8C7547.toInt()
            it[MapKind.PRIMARY] = 0xFF7A746B.toInt()
            it[MapKind.SECONDARY] = 0xFF625D55.toInt()
            it[MapKind.TERTIARY] = 0xFF4D4943.toInt()
            it[MapKind.STREET] = 0xFF3B3833.toInt()
            it[MapKind.WATER] = 0xFF14303C.toInt()
            it[MapKind.SEA] = 0xFF0D2029.toInt()
            it[MapKind.BORDER] = 0xFF3A4A52.toInt()
        }
        const val STRONG = 0xFFF2EDE4.toInt()
        const val QUIET = 0xFFBDB5A8.toInt()
        const val REF_BACKGROUND = 0xFF2B2A28.toInt()

        /** Por importância do lugar: capital, cidade grande, cidade, bairro. */
        val PLACE_ZOOM = doubleArrayOf(3.0, 5.5, 8.0, 12.0)
        val PLACE_SIZE = floatArrayOf(16f, 15f, 14f, 13f)
        const val NAME_SIZE = 13f
        const val REF_SIZE = 12f
        const val SPACING = 260f
        const val MIN_ROAD = 60f

        fun nameZoom(kind: Int) = when {
            kind <= MapKind.PRIMARY -> 12.5
            kind == MapKind.SECONDARY -> 13.5
            kind == MapKind.TERTIARY -> 14.0
            else -> 15.0
        }

        /** Em dp. As vias engrossam ao se aproximar. */
        fun width(kind: Int, zoom: Double): Float {
            if (MapKind.isArea(kind)) return 1f
            val base = when (kind) {
                MapKind.BORDER -> return 1f
                MapKind.MOTORWAY, MapKind.TRUNK -> 1.6f
                MapKind.PRIMARY -> 1.2f
                MapKind.SECONDARY -> 1f
                MapKind.TERTIARY -> 0.8f
                else -> 0.7f
            }
            return base * 1.28.pow((zoom - 9).coerceIn(-2.0, 8.0)).toFloat()
        }
    }
}
