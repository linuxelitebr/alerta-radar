package io.github.linuxelitebr.alertaradar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp

/** Mira riscada. Só decorativa: o texto ao lado já diz o que houve. */
@Composable
fun GpsLostIcon(size: Dp, color: Color) = Canvas(Modifier.size(size)) {
    val unit = this.size.width / 24f
    val width = 2.2f * unit
    drawCircle(color, 6.5f * unit, style = Stroke(width))
    for ((x, y) in listOf(0f to -1f, 0f to 1f, -1f to 0f, 1f to 0f)) {
        val from = center + Offset(x, y) * (6.5f * unit)
        drawLine(color, from, center + Offset(x, y) * (10.5f * unit), width, StrokeCap.Round)
    }
    drawLine(color, Offset(3f * unit, 3f * unit), Offset(21f * unit, 21f * unit), width, StrokeCap.Round)
}
