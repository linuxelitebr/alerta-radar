package io.github.linuxelitebr.alertaradar.core.road

import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.Geo
import kotlin.math.abs
import kotlin.math.hypot

/**
 * O que o mapa diz do caminho à frente do carro. Duas perguntas, com erros de peso diferente:
 * [follows] só antecipa um aviso, e por isso olha uma via só; [excludes] tira um "Reduza", e por isso
 * considera toda via em que o carro possa estar ou entrar. Na dúvida, as duas dizem não.
 */
class RoadAhead private constructor(
    private val roads: Roads,
    private val x: Double,
    private val y: Double,
    private val start: Step,
    private val possible: List<Step>,
) {
    /** O carro entra na via em [position], depois de andar [done] metros. */
    private class Step(val road: Road, val position: Double, val forward: Boolean, val done: Double) {
        /** Até onde ele vai nesta via. */
        fun end(limit: Double) =
            if (forward) minOf(road.length, position + limit - done) else maxOf(0.0, position - limit + done)
    }

    /** O pedaço de uma via que o carro percorre. */
    private class Span(val step: Step, val end: Double) {
        val done get() = step.done + abs(end - step.position)

        fun snap(x: Double, y: Double) = step.road.snap(x, y, minOf(step.position, end), maxOf(step.position, end))
        fun doneAt(position: Double) = step.done + abs(position - step.position)
    }

    private val main by lazy(LazyThreadSafetyMode.NONE, ::follow)
    private val reachable by lazy(LazyThreadSafetyMode.NONE, ::explore)

    /** O ponto fica na via do carro, a [meters] de percurso. */
    fun follows(point: AlertPoint, meters: ClosedRange<Double>): Boolean {
        val x = roads.x(point.longitude)
        val y = roads.y(point.latitude)
        return main.any { span ->
            val snap = span.snap(x, y)
            snap.distance <= ON_ROAD_METERS && span.doneAt(snap.position) in meters
        }
    }

    /** O ponto está longe de todo caminho que ele possa seguir. */
    fun excludes(point: AlertPoint): Boolean {
        val x = roads.x(point.longitude)
        val y = roads.y(point.latitude)
        // O mapa acaba antes do ponto: não dá para saber.
        if (main.last().done < hypot(x - this.x, y - this.y) + END_METERS) return false
        val side = (main + reachable).minOf { it.snap(x, y).distance }
        if (side > OFF_ROAD_METERS) return true
        // Mais perto, só com outra via que explique o ponto: a posição dele na base pode estar errada.
        return side > DOUBT_METERS && roads.near(x, y, OTHER_ROAD_METERS).any { it.distance + OTHER_GAP_METERS < side }
    }

    /** A continuação mais reta. */
    private fun follow(): List<Span> {
        val spans = ArrayList<Span>()
        val used = HashSet<Road>()
        var step: Step? = start
        while (step != null && spans.size < MAX_SPANS) {
            val current = step
            used += current.road
            val span = Span(current, current.end(LOOK_METERS)).also(spans::add)
            step = if (span.done >= LOOK_METERS - 1) null else {
                roads.exits(current.road, current.forward)
                    .filter { it.at == span.end && it.turn <= MAIN_ANGLE && it.road !in used }
                    .minByOrNull { it.turn }?.let { Step(it.road, it.position, it.forward, span.done) }
            }
        }
        return spans
    }

    /** Todas as vias que o carro alcança seguindo em frente ou entrando em alças e bifurcações. */
    private fun explore(): List<Span> {
        val spans = ArrayList<Span>()
        val pending = ArrayDeque(possible)
        val seen = HashSet<Triple<Road, Boolean, Int>>()
        while (pending.isNotEmpty() && spans.size < MAX_SPANS) {
            val step = pending.removeFirst()
            if (!seen.add(Triple(step.road, step.forward, step.position.toInt()))) continue
            val span = Span(step, step.end(LOOK_METERS)).also(spans::add)
            val range = minOf(step.position, span.end)..maxOf(step.position, span.end)
            for (exit in roads.exits(step.road, step.forward)) {
                if (exit.at in range) pending += Step(exit.road, exit.position, exit.forward, span.doneAt(exit.at))
            }
        }
        return spans
    }

    companion object {
        private const val LOOK_METERS = 1_300.0
        private const val SNAP_METERS = 25.0
        private const val AMBIGUOUS_METERS = 15.0
        private const val SNAP_ANGLE = 25.0
        private const val MAIN_ANGLE = 50.0
        private const val ON_ROAD_METERS = 20.0
        private const val DOUBT_METERS = 30.0
        private const val OFF_ROAD_METERS = 45.0
        private const val OTHER_ROAD_METERS = 15.0
        private const val OTHER_GAP_METERS = 10.0
        private const val END_METERS = 50.0
        private const val MAX_SPANS = 200

        /** null se o carro não está claramente sobre uma via do mapa. */
        fun of(roads: Roads, latitude: Double, longitude: Double, heading: Double): RoadAhead? {
            val x = roads.x(longitude)
            val y = roads.y(latitude)
            val starts = roads.near(x, y, SNAP_METERS + AMBIGUOUS_METERS)
                .sortedBy { it.distance }
                .mapNotNull { snap ->
                    val forward = Geo.angleDifference(snap.road.course(snap.segment, true), heading)
                    when {
                        forward <= SNAP_ANGLE -> snap.distance to Step(snap.road, snap.position, true, 0.0)
                        forward >= 180 - SNAP_ANGLE -> snap.distance to Step(snap.road, snap.position, false, 0.0)
                        else -> null
                    }
                }
            val (nearest, start) = starts.firstOrNull()?.takeIf { it.first <= SNAP_METERS } ?: return null
            return RoadAhead(roads, x, y, start, starts.filter { it.first <= nearest + AMBIGUOUS_METERS }.map { it.second })
        }
    }
}
