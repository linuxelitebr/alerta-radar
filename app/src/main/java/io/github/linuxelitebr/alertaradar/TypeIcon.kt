package io.github.linuxelitebr.alertaradar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import io.github.linuxelitebr.alertaradar.core.AlertType

private const val GRID = 24f

/** Só decorativo: o nome do tipo sempre vem ao lado. */
@Composable
fun TypeIcon(type: AlertType, size: Dp, color: Color = Palette.Amber) {
    val path = remember(type) { PathParser().parsePathString(drawing(type)).toPath() }
    Canvas(Modifier.size(size)) {
        scale(this.size.width / GRID, Offset.Zero) {
            drawPath(path, color, style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Traços numa grade de 24 por 24. */
private fun drawing(type: AlertType) = when (type) {
    // Câmera num poste.
    AlertType.FIXED_CAMERA ->
        "M5 3H14A2 2 0 0 1 16 5V9A2 2 0 0 1 14 11H5A2 2 0 0 1 3 9V5A2 2 0 0 1 5 3Z M16 6L20 4.5V9.5L16 8" +
            "M11 7A1.5 1.5 0 1 0 8 7A1.5 1.5 0 1 0 11 7 M9.5 11V21 M5.5 21H13.5"
    // A mesma câmera, num tripé.
    AlertType.MOBILE_CAMERA ->
        "M7 3H17A2 2 0 0 1 19 5V9A2 2 0 0 1 17 11H7A2 2 0 0 1 5 9V5A2 2 0 0 1 7 3Z" +
            "M13.5 7A1.5 1.5 0 1 0 10.5 7A1.5 1.5 0 1 0 13.5 7 M12 11V21 M12 11L6.5 21 M12 11L17.5 21"
    // Elevação baixa na pista, com as faixas pintadas.
    AlertType.SPEED_BUMP ->
        "M1 17.5H23 M3 17.5C6.5 17.5 7 10.5 12 10.5S17.5 17.5 21 17.5 M9 17.5L11 13.5 M13 17.5L15 13.5"
    AlertType.POLICE ->
        "M12 2.5L20 5.5V11.5C20 16.5 16.5 20 12 21.5C7.5 20 4 16.5 4 11.5V5.5Z M8.5 12L11 14.5L15.5 9.5"
    // Semáforo e velocímetro.
    AlertType.TRAFFIC_LIGHT_SPEED ->
        "$TRAFFIC_LIGHT M11.5 17.5A5.7 5.7 0 1 1 21.5 17.5 M16.5 14.8L19 11.8"
    // Semáforo e máquina fotográfica.
    AlertType.TRAFFIC_LIGHT_CAMERA ->
        "$TRAFFIC_LIGHT M12 10H13.5L14.5 8H18.5L19.5 10H21A1.5 1.5 0 0 1 22.5 11.5V17A1.5 1.5 0 0 1 21 18.5" +
            "H12A1.5 1.5 0 0 1 10.5 17V11.5A1.5 1.5 0 0 1 12 10Z M18.7 14A2.2 2.2 0 1 0 14.3 14A2.2 2.2 0 1 0 18.7 14"
    // Cabine e cancela.
    AlertType.TOLL ->
        "M4 20.5V6H9V20.5 M2 20.5H11 M9 9H22.5 M13 9L11.5 12 M17.5 9L16 12 M22 9L20.5 12"
    AlertType.OTHER -> "M12 3L22 20H2Z M12 9.5V14 M12 17V17.1"
}

private const val TRAFFIC_LIGHT =
    "M3.5 2.5H5.5A2 2 0 0 1 7.5 4.5V19.5A2 2 0 0 1 5.5 21.5H3.5A2 2 0 0 1 1.5 19.5V4.5A2 2 0 0 1 3.5 2.5Z" +
        "M4.5 7V7.1 M4.5 12V12.1 M4.5 17V17.1"
