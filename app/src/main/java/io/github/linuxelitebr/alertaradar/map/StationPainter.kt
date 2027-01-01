package io.github.linuxelitebr.alertaradar.map

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import io.github.linuxelitebr.alertaradar.core.map.MapFrame
import io.github.linuxelitebr.alertaradar.core.map.MapLevel
import io.github.linuxelitebr.alertaradar.core.map.MapPlace

/** Desenha os postos: de longe, pontinhos; de perto, uma bomba num quadrado, para não parecer placa de radar. */
class StationPainter(private val density: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hose = Path()

    fun draw(canvas: Canvas, frame: MapFrame, arts: List<CellArt>, selected: MapPlace?) {
        // A última tela completa pode ainda ter postos de quando o mapa estava mais perto.
        if (frame.camera.zoom < MapLevel.STATIONS_ZOOM) return
        for (art in arts) for (station in art.stations) drawStation(canvas, frame, station, false)
        if (selected != null) drawStation(canvas, frame, selected, true)
    }

    private fun drawStation(canvas: Canvas, frame: MapFrame, station: MapPlace, selected: Boolean) {
        val x = frame.screenX(station.x)
        val y = frame.screenY(station.y)
        val near = frame.camera.zoom >= ICON_ZOOM
        val half = (if (near) ICON else DOT) * density
        if (x < -half || y < -half || x > frame.width + half || y > frame.height + half) return
        if (selected) square(canvas, x, y, half + 4 * density, Color.WHITE)
        square(canvas, x, y, half + density, Color.BLACK)
        square(canvas, x, y, half, COLOR)
        if (near) drawPump(canvas, x, y, half / 10)
    }

    private fun square(canvas: Canvas, x: Float, y: Float, half: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawRoundRect(x - half, y - half, x + half, y + half, half * 0.4f, half * 0.4f, paint)
    }

    /** [unit] é um décimo de meio quadrado. */
    private fun drawPump(canvas: Canvas, x: Float, y: Float, unit: Float) {
        paint.color = Color.BLACK
        canvas.drawRect(x - 5 * unit, y - 6 * unit, x + 2 * unit, y + 6 * unit, paint)
        paint.color = COLOR
        canvas.drawRect(x - 3.5f * unit, y - 4.5f * unit, x + 0.5f * unit, y - unit, paint)
        paint.color = Color.BLACK
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f * unit
        hose.rewind()
        hose.moveTo(x + 2 * unit, y + unit)
        hose.lineTo(x + 3.7f * unit, y + unit)
        hose.lineTo(x + 3.7f * unit, y + 5 * unit)
        hose.lineTo(x + 6 * unit, y + 5 * unit)
        hose.lineTo(x + 6 * unit, y - 2.5f * unit)
        hose.lineTo(x + 4 * unit, y - 5 * unit)
        canvas.drawPath(hose, paint)
    }

    companion object {
        /** Não pode se confundir com radar, lombada, pedágio, polícia nem com o azul da chuva. */
        const val COLOR = 0xFFC9A0E6.toInt()
        private const val ICON_ZOOM = 13.0
        private const val DOT = 2.5f
        private const val ICON = 10f
    }
}
