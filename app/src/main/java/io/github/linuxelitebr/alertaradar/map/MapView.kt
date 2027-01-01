package io.github.linuxelitebr.alertaradar.map

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import io.github.linuxelitebr.alertaradar.Position
import io.github.linuxelitebr.alertaradar.core.AlertGroup
import io.github.linuxelitebr.alertaradar.core.map.MapCamera
import io.github.linuxelitebr.alertaradar.core.map.MapFrame
import io.github.linuxelitebr.alertaradar.core.map.MapPoints
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log2

/** Para onde o mapa está olhando. Só quem desenha lê [camera], então arrastar não recompõe a tela. */
@Stable
class MapPosition(start: MapCamera) {
    var camera by mutableStateOf(start)
    private var gliding: Job? = null

    /** O mapa continua um pouco depois que o dedo sai. */
    fun glide(scope: CoroutineScope, velocityX: Float, velocityY: Float, density: Float) {
        gliding = scope.launch {
            var last = 0f
            val speed = hypot(velocityX, velocityY)
            if (speed < MIN_GLIDE * density) return@launch
            AnimationState(0f, speed).animateDecay(exponentialDecay(frictionMultiplier = 1.6f)) {
                val step = value - last
                last = value
                camera = camera.pan(step * velocityX / speed, step * velocityY / speed, density)
            }
        }
    }

    fun shift(scope: CoroutineScope, dy: Float, density: Float) {
        hold()
        gliding = scope.launch {
            var last = 0f
            AnimationState(0f).animateTo(dy) {
                camera = camera.pan(0f, value - last, density)
                last = value
            }
        }
    }

    fun hold() {
        gliding?.cancel()
    }

    companion object {
        private const val MIN_GLIDE = 80f

        val Saver = listSaver<MapPosition, Double>(
            save = { listOf(it.camera.x, it.camera.y, it.camera.zoom) },
            restore = { MapPosition(MapCamera(it[0], it[1], it[2])) },
        )
    }
}

@Composable
fun MapView(
    position: MapPosition,
    tiles: MapTiles?,
    points: MapPoints?,
    groups: Set<AlertGroup>,
    /** Mostra os postos de combustível. */
    stations: Boolean,
    selected: MapPick?,
    me: Position?,
    onSelect: (MapPick?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val painter = remember(density) { MapPainter(context, density) }
    val pointPainter = remember(density) { PointPainter(context, density) }
    val stationPainter = remember(density) { StationPainter(density) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(tiles) { tiles?.load() }

    Canvas(
        modifier.clipToBounds()
            .pointerInput(density) { detectMoves(position, scope, density) }
            .pointerInput(tiles, points, groups, stations, density) {
                detectTapGestures(
                    onDoubleTap = { position.camera = position.camera.zoomBy(1.0, it, size, density) },
                    onTap = { tap ->
                        val frame = MapFrame(position.camera, size.width.toFloat(), size.height.toFloat(), density)
                        val fuel = tiles?.visible(frame, stations).orEmpty().flatMap { it.stations }
                        val pick = pick(frame, points, shownGroups(groups, frame), fuel, tap.x, tap.y, TOUCH * density)
                        onSelect(pick)
                        // O cartão que abre embaixo taparia o ponto.
                        val hidden = tap.y - (size.height - CARD * density)
                        if (pick != null && hidden > 0) position.shift(scope, -hidden, density)
                    },
                )
            },
    ) {
        val frame = MapFrame(position.camera, size.width, size.height, density)
        drawIntoCanvas { canvas ->
            tiles?.version // Redesenha quando chega uma célula nova.
            val arts = tiles?.visible(frame, stations).orEmpty()
            painter.draw(canvas.nativeCanvas, frame, arts)
            // Os radares ficam por cima dos postos.
            if (stations) stationPainter.draw(canvas.nativeCanvas, frame, arts, (selected as? MapPick.Station)?.place)
            if (points != null) {
                val alert = (selected as? MapPick.Alert)?.point
                pointPainter.draw(canvas.nativeCanvas, frame, points, shownGroups(groups, frame), alert)
            }
            if (me != null) pointPainter.drawMe(canvas.nativeCanvas, frame, me.latitude, me.longitude)
        }
    }
}

/** As lombadas são dezenas de milhares: de longe, cobririam o mapa. */
private fun shownGroups(groups: Set<AlertGroup>, frame: MapFrame) =
    if (frame.camera.zoom < BUMP_ZOOM) groups - AlertGroup.BUMP else groups

private fun MapCamera.zoomBy(levels: Double, at: Offset, size: IntSize, density: Float) =
    zoomBy(levels, at.x - size.width / 2f, at.y - size.height / 2f, density)

/** Arrastar com um dedo e ampliar com dois. O toque simples fica para detectTapGestures. */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectMoves(
    position: MapPosition,
    scope: CoroutineScope,
    density: Float,
) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false)
    position.hold()
    val tracker = VelocityTracker()
    var moved = Offset.Zero
    var zoomed = 1f
    var moving = false
    var fingers = 1
    do {
        val event = awaitPointerEvent()
        val pan = event.calculatePan()
        val zoom = event.calculateZoom()
        if (!moving) {
            moved += pan
            zoomed *= zoom
            val spread = abs(1 - zoomed) * size.width / 2
            moving = moved.getDistance() > viewConfiguration.touchSlop || spread > viewConfiguration.touchSlop
        }
        val pressed = event.changes.filter { it.pressed }
        if (pressed.size != fingers) {
            // Ao tirar um dos dedos, a velocidade dos dois juntos faria o mapa saltar.
            tracker.resetTracking()
            if (pressed.isNotEmpty()) fingers = pressed.size
        }
        if (moving) {
            val center = event.calculateCentroid(useCurrent = false)
            var camera = position.camera
            if (zoom != 1f && center.isSpecified()) camera = camera.zoomBy(log2(zoom).toDouble(), center, size, density)
            position.camera = camera.pan(pan.x, pan.y, density)
            pressed.firstOrNull()?.let { tracker.addPosition(it.uptimeMillis, it.position) }
            event.changes.forEach { if (it.positionChanged()) it.consume() }
        }
    } while (pressed.isNotEmpty())
    if (moving && fingers == 1) {
        val velocity = tracker.calculateVelocity()
        position.glide(scope, velocity.x, velocity.y, density)
    }
}

private fun Offset.isSpecified() = this != Offset.Unspecified

/** Distância do dedo ao ponto, em dp. */
private const val TOUCH = 28f

/** Altura do cartão do ponto, com folga, em dp. */
private const val CARD = 180f
const val BUMP_ZOOM = 12.0
