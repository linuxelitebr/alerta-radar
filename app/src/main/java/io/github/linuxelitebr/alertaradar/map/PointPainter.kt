package io.github.linuxelitebr.alertaradar.map

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import io.github.linuxelitebr.alertaradar.R
import io.github.linuxelitebr.alertaradar.core.AlertGroup
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.map.MapFrame
import io.github.linuxelitebr.alertaradar.core.map.MapPoints
import io.github.linuxelitebr.alertaradar.core.map.Mercator

/** Desenha os pontos de alerta: de longe, pontinhos; de perto, a placa com o limite. */
class PointPainter(context: Context, private val density: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.barlow_condensed_700) ?: Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
        color = Color.BLACK
    }

    fun draw(canvas: Canvas, frame: MapFrame, points: MapPoints, groups: Set<AlertGroup>, selected: AlertPoint?) {
        val zoom = frame.camera.zoom
        val radius = radius(zoom) * density
        points.forEachVisible(frame, groups, radius) { point, x, y -> drawPoint(canvas, point, x, y, radius, zoom) }
        if (selected != null) {
            val x = frame.screenX(Mercator.x(selected.longitude))
            val y = frame.screenY(Mercator.y(selected.latitude))
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3 * density
            paint.color = SELECTED
            canvas.drawCircle(x, y, radius + 6 * density, paint)
            drawPoint(canvas, selected, x, y, radius, zoom)
        }
    }

    fun drawMe(canvas: Canvas, frame: MapFrame, latitude: Double, longitude: Double) {
        val x = frame.screenX(Mercator.x(longitude))
        val y = frame.screenY(Mercator.y(latitude))
        circle(canvas, x, y, 9 * density, Color.WHITE)
        circle(canvas, x, y, 6.5f * density, ME)
    }

    private fun drawPoint(canvas: Canvas, point: AlertPoint, x: Float, y: Float, radius: Float, zoom: Double) {
        val color = color(point.type.group)
        val limit = point.speedLimit
        if (zoom < SIGN_ZOOM || limit == null || !point.type.enforcesSpeed) {
            // Sem número para mostrar, um disco do tamanho da placa só taparia o mapa.
            val dot = if (zoom < SIGN_ZOOM) radius else radius * 0.65f
            if (zoom >= OUTLINE_ZOOM) circle(canvas, x, y, dot + density, Color.BLACK)
            circle(canvas, x, y, dot, color)
            return
        }
        circle(canvas, x, y, radius, color)
        circle(canvas, x, y, radius * 0.76f, Color.WHITE)
        text.textSize = radius * if (limit < 100) 1.1f else 0.85f
        canvas.drawText(limit.toString(), x, y + text.textSize * 0.35f, text)
    }

    private fun circle(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawCircle(x, y, radius, paint)
    }

    companion object {
        private const val OUTLINE_ZOOM = 9.0
        private const val SIGN_ZOOM = 13.5
        private const val SELECTED = 0xFFF2EDE4.toInt()
        private const val ME = 0xFF3D8BFD.toInt()

        private fun radius(zoom: Double) = when {
            zoom < 6 -> 1.5f
            zoom < 8 -> 2.5f
            zoom < 11 -> 4f
            zoom < SIGN_ZOOM -> 5f
            zoom < 15 -> 10f
            else -> 13f
        }

        fun color(group: AlertGroup): Int = when (group) {
            AlertGroup.ENFORCEMENT -> 0xFFFF5A52.toInt()
            AlertGroup.BUMP -> 0xFFFFB020.toInt()
            AlertGroup.TOLL -> 0xFF7CC4A0.toInt()
            AlertGroup.POLICE, AlertGroup.OTHER -> 0xFF9DB7E0.toInt()
        }
    }
}
