package io.github.linuxelitebr.alertaradar.core

import io.github.linuxelitebr.alertaradar.core.road.RoadAhead
import io.github.linuxelitebr.alertaradar.core.road.Roads
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

data class Fix(
    val latitude: Double,
    val longitude: Double,
    val speedMps: Double,
    /** Rumo do deslocamento em graus, ou null se o GPS não informou. */
    val bearing: Double?,
    val accuracyMeters: Double = 0.0,
) {
    val speedKmh get() = speedMps * 3.6
}

data class AlertConfig(
    val enabledTypes: Set<AlertType> = AlertType.entries.toSet(),
    /** Antecedência do aviso, em segundos de percurso na velocidade atual. */
    val leadTimeSeconds: Int = 15,
    val overspeedWarning: Boolean = true,
    /** Bipe curto ao chegar num ponto de fiscalização dentro do limite. */
    val arrivalBeep: Boolean = true,
    /** Bipes cada vez mais rápidos e agudos até a fiscalização. Substitui o bipe de chegada. */
    val progressiveBeeps: Boolean = false,
    /** A quantos metros do ponto os bipes progressivos já estão no máximo. */
    val peakMeters: Int = 100,
)

/**
 * [announced] indica que o aviso sonoro deste ponto já foi dado.
 * [lanes] traz os limites, do maior ao menor, enquanto não dá para saber em qual pista paralela o carro está.
 */
data class Upcoming(
    val point: AlertPoint,
    val distance: Double,
    val announced: Boolean = false,
    val lanes: List<Int> = emptyList(),
)

/** O ponto em destaque na tela: aquele de quem é o "Reduza", ou o mais perto se não houver excesso. */
fun List<Upcoming>.highlighted(overLimit: AlertPoint?): Upcoming? =
    firstOrNull { it.point.isPlaceOf(overLimit) } ?: firstOrNull()

/** O limite pode diferir: entre pistas paralelas, o "Reduza" usa o maior deles. */
private fun AlertPoint.isPlaceOf(other: AlertPoint?) = other != null && copy(speedLimit = other.speedLimit) == other

sealed interface AlertEvent {
    val point: AlertPoint
    val distance: Double

    /** [lanes] traz os limites, do maior ao menor, quando há um radar para cada pista paralela. */
    data class Approaching(
        override val point: AlertPoint,
        override val distance: Double,
        val overLimit: Boolean,
        val lanes: List<Int> = emptyList(),
    ) : AlertEvent

    /** Aviso curto: logo depois do ponto que acabou de passar há outro do mesmo grupo. */
    data class Another(
        override val point: AlertPoint,
        override val distance: Double,
        val overLimit: Boolean,
    ) : AlertEvent

    /** Segundo aviso, só com bipe: já perto do ponto e dentro do limite. */
    data class Arriving(override val point: AlertPoint, override val distance: Double) : AlertEvent

    /** Segundo aviso: já perto do ponto e ainda acima do limite. */
    data class SlowDown(override val point: AlertPoint, override val distance: Double) : AlertEvent
}

/**
 * [stage] vai de 1 (longe) a [AlertEngine.PROXIMITY_STAGES] (no pico). [alarm] indica que é preciso reduzir.
 * Com [unknownLimit], não dá para saber: a base não informa o limite.
 */
data class Proximity(val stage: Int, val alarm: Boolean, val unknownLimit: Boolean = false)

/** Por que não dá para dizer o que há à frente. Sem isto, a tela afirmaria que não há nada. */
enum class Blind { IMPRECISE, NO_HEADING }

data class EngineResult(
    val events: List<AlertEvent> = emptyList(),
    /** Próximos pontos para mostrar na tela, do mais perto ao mais longe. */
    val ahead: List<Upcoming> = emptyList(),
    /** Ponto já anunciado cujo limite está sendo excedido agora. */
    val overLimit: AlertPoint? = null,
    /** Bipes progressivos, ou null sem bipes. */
    val proximity: Proximity? = null,
    /** null quando a posição e o rumo bastam para avaliar os pontos. */
    val blind: Blind? = null,
)

/**
 * Decide quando alertar. Mantém estado do trajeto e não é thread-safe:
 * chame [update] sempre da mesma thread, com posições em ordem.
 *
 * Poucos pontos informam o sentido da via. Nos demais, o filtro usa o rumo do veículo e o
 * afastamento lateral do ponto, o que não elimina avisos da pista contrária.
 * Com [roads], o mapa antecipa o aviso em curvas e tira o "Reduza" de radares
 * de outra via, mas nunca deixa de avisar um ponto.
 */
class AlertEngine(private val index: AlertIndex, var config: AlertConfig = AlertConfig()) {

    /** [leader] é o vizinho já anunciado de quem este ponto espera a passagem para ganhar o aviso curto. */
    private class Tracked(val announced: Boolean, val rearmDistance: Double, var leader: AlertPoint? = null) {
        var slowDownDone = false
        var arrivalDone = false
        var passed = false
        var alarm = false

        /** Limites que a fala deste ponto já disse, um por pista. */
        var lanes = emptyList<Int>()

        /** Limite dito na fala, que pode ter vindo de outro ponto do mesmo lugar. */
        var limit: Int? = null
    }

    private val tracked = HashMap<AlertPoint, Tracked>()
    private var heading: Double? = null

    /** As vias em volta do carro, se houver mapa baixado. Sem elas, valem só o rumo e o afastamento lateral. */
    var roads: Roads? = null

    /** O caminho à frente na posição atual e nas anteriores, da mais antiga para a atual. */
    private val paths = ArrayDeque<RoadAhead>()

    internal val trackedCount get() = tracked.size

    fun update(fix: Fix): EngineResult {
        if (fix.accuracyMeters > MAX_ACCURACY_METERS) return EngineResult(blind = Blind.IMPRECISE)
        val moving = fix.speedMps >= MIN_SPEED_MPS
        if (moving && fix.bearing != null) heading = fix.bearing
        val heading = heading ?: return EngineResult(blind = Blind.NO_HEADING)

        val nearby = index.near(fix.latitude, fix.longitude, VISIBLE_METERS)
            .filter { it.type in config.enabledTypes && (it in tracked || !isOpposite(it, heading)) }
            .map { Upcoming(it, Geo.distance(fix.latitude, fix.longitude, it.latitude, it.longitude)) }
            .sortedBy { it.distance }

        lookAhead(fix, heading, moving && nearby.any { it.point.type.group == AlertGroup.ENFORCEMENT })
        rearm(fix, heading)

        val events = ArrayList<AlertEvent>()
        if (moving) {
            for (item in nearby) {
                if (item.point in tracked) secondWarning(fix, heading, item, nearby)?.let(events::add)
                else approaching(fix, heading, item, nearby)?.let(events::add)
            }
        }
        val ahead = ahead(fix, heading, nearby)
        val overLimit = overLimit(fix, ahead, nearby)
        return EngineResult(events, shown(ahead, overLimit), overLimit, proximity(fix, heading, nearby))
    }

    /** O mais perto, a não ser que a voz já tenha mandado reduzir por outro de limite menor: a tela repete a voz. */
    private fun overLimit(fix: Fix, ahead: List<Upcoming>, nearby: List<Upcoming>): AlertPoint? {
        val exceeded = ahead.filter {
            it.announced && isOverLimit(fix, it.point.allowing(it.lanes)) && !isOffRoad(fix, it, nearby)
        }
        return exceeded.filterIndexed { i, it -> i == 0 || tracked[it.point]?.slowDownDone == true }
            .map { it.point.allowing(it.lanes) }
            .minByOrNull { it.speedLimit ?: Int.MAX_VALUE }
    }

    /** As etapas seguem o tempo que falta até o pico, para o ritmo ser o mesmo em qualquer velocidade. */
    private fun proximity(fix: Fix, heading: Double, nearby: List<Upcoming>): Proximity? {
        if (!beepsProgressively(fix)) return null
        val targets = nearby.filter {
            val state = tracked[it.point]
            it.point.type.group == AlertGroup.ENFORCEMENT && state != null && !state.passed &&
                !isOnOtherLane(fix, heading, it, nearby)
        }
        val target = targets.firstOrNull() ?: return null
        val seconds = (target.distance - peakDistance(fix)) / fix.speedMps
        val state = tracked.getValue(target.point)
        val lanes = unresolvedLanes(fix, heading, target, nearby)
        val point = if (lanes.isEmpty()) strictestAround(fix, heading, target.point, nearby) else target.point.allowing(lanes)
        // Um radar de outra via, mais perto, não cala a sirene do que vem depois na via do carro.
        state.alarm = needsAlarm(fix, point, state.alarm) &&
            (!isOffRoad(fix, target, nearby) || targets.any { isOverLimit(fix, it.point) && !isOffRoad(fix, it, nearby) })
        return Proximity(1 + STAGE_SECONDS.count { seconds <= it }, state.alarm, point.hasUnknownLimit)
    }

    private fun lookAhead(fix: Fix, heading: Double, needed: Boolean) {
        val path = if (needed) roads?.let { RoadAhead.of(it, fix.latitude, fix.longitude, heading) } else null
        if (path != null) paths += path
        // No bico de uma curva fechada o mapa falha por uma posição. As anteriores ainda servem, mas saem aos poucos.
        if (paths.size > SURE_FIXES || path == null) paths.removeFirstOrNull()
    }

    /** Uma posição ruim do GPS não pode calar um "Reduza": o mapa precisa dizer o mesmo várias vezes seguidas. */
    private fun isExcluded(point: AlertPoint) = paths.size == SURE_FIXES && paths.all { it.excludes(point) }

    private fun isOnPath(point: AlertPoint, meters: ClosedRange<Double>) =
        point.type.group == AlertGroup.ENFORCEMENT && paths.lastOrNull()?.follows(point, meters) == true

    /** O mapa mostra o ponto em outra via. Ele ainda é avisado e bipa, mas não manda reduzir. */
    private fun isOffRoad(fix: Fix, item: Upcoming, nearby: List<Upcoming>): Boolean {
        if (item.point.type.group != AlertGroup.ENFORCEMENT || !isExcluded(item.point)) return false
        // Uma fala vale para todos os colados: se um deles é da via do carro, o "Reduza" também é dele.
        return nearby.none {
            it.point != item.point && isOverLimit(fix, it.point) && areNeighbors(it.point, item.point) && !isExcluded(it.point)
        }
    }

    /** Radares colados tocam juntos: vale o menor limite entre os que ainda não passaram. */
    private fun strictestAround(fix: Fix, heading: Double, point: AlertPoint, nearby: List<Upcoming>): AlertPoint = nearby
        .filter {
            tracked[it.point]?.passed == false && it.point.type.enforcesSpeed && it.point.speedLimit != null &&
                isSameSpot(it.point, point) && !isOnOtherLane(fix, heading, it, nearby)
        }
        .minByOrNull { it.point.speedLimit ?: Int.MAX_VALUE }?.point ?: point

    /**
     * Numa via com pistas paralelas (expressa, central e local), cada uma tem o seu radar e o seu limite.
     * De perto, o afastamento lateral diz qual é a do carro; mandar reduzir pelo limite da outra causaria uma freada.
     * Só vale se houver um vizinho claramente mais perto da trajetória: um radar nunca fica sem aviso por isto.
     */
    private fun isOnOtherLane(fix: Fix, heading: Double, item: Upcoming, nearby: List<Upcoming>): Boolean {
        if (item.point.speedLimit == null || item.distance > LANE_METERS) return false
        val side = lateral(fix, heading, item)
        return nearby.any { isOtherLimit(it.point, item.point) && lateral(fix, heading, it) + LANE_GAP_METERS < side }
    }

    private fun isOtherLimit(a: AlertPoint, b: AlertPoint) = a.type.enforcesSpeed && b.type.enforcesSpeed &&
        a.speedLimit != null && b.speedLimit != null && a.speedLimit != b.speedLimit && areNeighbors(a, b)

    /** De longe não dá para saber a pista do carro. Por isso a fala diz o limite de cada uma. */
    private fun lanes(fix: Fix, heading: Double, item: Upcoming, nearby: List<Upcoming>): List<Int> {
        val side = signedLateral(fix, heading, item)
        val others = nearby.filter {
            isOtherLimit(it.point, item.point) && angleTo(fix, heading, it.point) <= 90 &&
                abs(signedLateral(fix, heading, it) - side) > LANE_GAP_METERS
        }
        if (others.isEmpty()) return emptyList()
        return (others + item).mapNotNull { it.point.speedLimit }.distinct().sortedDescending()
    }

    /** De perto, [isOnOtherLane] já diz a pista. Até lá, sirene e tela seguem a fala, que não manda reduzir pela pista ao lado. */
    private fun unresolvedLanes(fix: Fix, heading: Double, item: Upcoming, nearby: List<Upcoming>) =
        if (item.distance > LANE_METERS && item.point.speedLimit != null) lanes(fix, heading, item, nearby) else emptyList()

    /** O maior limite entre as pistas: acima dele, é preciso reduzir em qualquer uma. */
    private fun AlertPoint.allowing(lanes: List<Int>) = if (lanes.isEmpty()) this else copy(speedLimit = lanes.first())

    /** Liga acima da margem e só desliga quando a velocidade exibida chega ao limite, para o som não alternar com a oscilação do GPS. */
    private fun needsAlarm(fix: Fix, point: AlertPoint, active: Boolean): Boolean {
        if (!point.type.enforcesSpeed) return false
        // Sem saber o limite, a sirene tocaria também para quem já está certo, e deixaria de ser levada a sério.
        val limit = point.speedLimit ?: return false
        return if (active) fix.speedKmh.roundToInt() > limit else isOverLimit(fix, point)
    }

    /** Compensa o atraso do GPS: sem isso, o pico soaria dezenas de metros depois do pedido. */
    private fun peakDistance(fix: Fix) = config.peakMeters + fix.speedMps * GPS_DELAY_SECONDS

    /** Em trânsito lento o ponto demora a passar, e os bipes só cansariam. */
    private fun beepsProgressively(fix: Fix) = config.progressiveBeeps && fix.speedMps >= PROGRESSIVE_MIN_MPS

    /** Lombadas mais perto, como as da rua ao lado, não podem tirar da tela o radar que a voz acabou de avisar. */
    private fun shown(ahead: List<Upcoming>, overLimit: AlertPoint?): List<Upcoming> {
        val nearest = ahead.take(MAX_SHOWN)
        val camera = if (overLimit != null) ahead.highlighted(overLimit) else ahead.firstOrNull(::isWarnedCamera)
        return if (camera == null || camera in nearest) nearest else nearest.dropLast(1) + camera
    }

    private fun isWarnedCamera(item: Upcoming) = item.announced && item.point.type.group == AlertGroup.ENFORCEMENT

    /**
     * Os pontos mais próximos e, depois deles, só os radares já avisados.
     * A tela olha mais longe que o aviso sonoro, com um corredor de largura limitada.
     */
    private fun ahead(fix: Fix, heading: Double, nearby: List<Upcoming>): List<Upcoming> {
        val shown = ArrayList<Upcoming>()
        for (item in nearby) {
            val state = tracked[item.point]
            if (shown.size >= MAX_SHOWN && (state == null || item.point.type.group != AlertGroup.ENFORCEMENT)) continue
            val visible = if (state != null) !state.passed else isAhead(fix, heading, item)
            val repeated = shown.any {
                it.point.type.group == item.point.type.group && areNeighbors(it.point, item.point) &&
                    (!isStricter(item.point.speedLimit, it.point.speedLimit) || item.point.speedLimit in it.lanes)
            }
            if (visible && !repeated && !isOnOtherLane(fix, heading, item, nearby)) {
                shown += item.copy(announced = state != null, lanes = unresolvedLanes(fix, heading, item, nearby))
            }
        }
        return shown
    }

    private fun areNeighbors(a: AlertPoint, b: AlertPoint) = distance(a, b) <= MERGE_METERS

    /** Perto demais para o motorista distinguir um ponto do outro, ou o mesmo ponto em duas bases. */
    private fun isSameSpot(a: AlertPoint, b: AlertPoint) =
        a.type.group == b.type.group && (distance(a, b) <= SAME_SPOT_METERS || index.twinOf(a) == b)

    private fun distance(a: AlertPoint, b: AlertPoint) = Geo.distance(a.latitude, a.longitude, b.latitude, b.longitude)

    private fun approaching(fix: Fix, heading: Double, item: Upcoming, nearby: List<Upcoming>): AlertEvent? {
        val (point, distance) = item
        val warnDistance = warnDistance(point.type, fix)
        if (distance > warnDistance) return null
        // Depois de uma curva, o radar fica fora do corredor, mas o mapa mostra que a via passa por ele.
        if (!isAhead(fix, heading, item) && !isOnPath(point, 1.0..warnDistance)) return null

        // Só um ponto que foi anunciado representa os vizinhos; senão uma fila deles ficaria muda.
        val leader = tracked.filter { (it, state) ->
            state.announced && it.type.group == point.type.group &&
                areNeighbors(it, point) &&
                (!isStricter(point.speedLimit, state.limit) || point.speedLimit in state.lanes)
        }.keys.minByOrNull { distance(it, point) }
        // Num par de pistas, o segundo radar não é outro à frente: é o mesmo lugar.
        val sameSpot = leader != null && (isSameSpot(leader, point) || point.speedLimit in tracked[leader]?.lanes.orEmpty())
        val lanes = if (leader == null) lanes(fix, heading, item, nearby) else emptyList()
        val known = point.copy(speedLimit = point.speedLimit ?: limitAround(fix, heading, point, nearby))
        tracked[point] = Tracked(
            announced = leader == null,
            rearmDistance = maxOf(warnDistance * 1.5, 400.0),
            leader = leader.takeIf { !sameSpot && point.type.spokenAnother != null },
        ).apply {
            // Aviso dado já em cima do ponto: um bipe logo depois não acrescenta nada.
            arrivalDone = sameSpot || distance <= closeDistance(fix) * 1.3
            slowDownDone = sameSpot && !isStricter(point.speedLimit, leader.speedLimit) && tracked[leader]?.slowDownDone == true
            this.lanes = lanes
            limit = known.speedLimit
        }
        if (leader != null) return null
        val overLimit = isOverLimit(fix, known.allowing(lanes)) && !isOffRoad(fix, item, nearby)
        return AlertEvent.Approaching(known, distance, overLimit, lanes)
    }

    /** Uma base pode saber o limite que a outra não informa no mesmo lugar. */
    private fun limitAround(fix: Fix, heading: Double, point: AlertPoint, nearby: List<Upcoming>): Int? {
        if (!point.type.enforcesSpeed) return null
        return nearby.filter {
            it.point.type.enforcesSpeed && isSameSpot(it.point, point) && angleTo(fix, heading, it.point) <= 90
        }.mapNotNull { it.point.speedLimit }.minOrNull()
    }

    /** A fala repetida some, mas bipes, "Reduza" e sirene seguem até o último ponto da fila. */
    private fun secondWarning(fix: Fix, heading: Double, item: Upcoming, nearby: List<Upcoming>): AlertEvent? {
        val state = tracked.getValue(item.point)
        if (state.passed || isOnOtherLane(fix, heading, item, nearby)) return null
        state.leader?.let { leader ->
            // Enquanto o anterior não passa, é ele que fala.
            if (tracked[leader]?.passed == false) return null
            // Fora da faixa, em geral é o radar da pista contrária: bipa, mas não ganha a fala.
            if (lateral(fix, heading, item) > SAME_ROAD_METERS) return@let
            state.leader = null
            state.arrivalDone = true
            val overLimit = config.overspeedWarning && isOverLimit(fix, item.point) && !isOffRoad(fix, item, nearby)
            if (overLimit) markSlowDown(item.point)
            followNext(item.point)
            return AlertEvent.Another(item.point, item.distance, overLimit)
        }
        if (state.slowDownDone || item.distance > closeDistance(fix)) return null
        if (config.overspeedWarning && isOverLimit(fix, item.point)) {
            if (isOffRoad(fix, item, nearby)) return null
            markSlowDown(item.point)
            return AlertEvent.SlowDown(item.point, item.distance)
        }
        if (!config.arrivalBeep || beepsProgressively(fix) || state.arrivalDone) return null
        if (item.point.type.group != AlertGroup.ENFORCEMENT) return null
        state.arrivalDone = true
        return AlertEvent.Arriving(item.point, item.distance)
    }

    /** Os demais que esperavam passam a esperar [point]; os colados nele já foram avisados junto. */
    private fun followNext(point: AlertPoint) = tracked.forEach { (it, state) ->
        if (state.leader == null || it == point || it.type.group != point.type.group) return@forEach
        if (isSameSpot(it, point)) {
            state.leader = null
            state.arrivalDone = true
        } else if (areNeighbors(it, point)) {
            state.leader = point
        }
    }

    /** O "Reduza" de um ponto vale para os colados nele, exceto os de limite menor. */
    private fun markSlowDown(point: AlertPoint) = tracked.forEach { (it, state) ->
        if (it == point || (isSameSpot(it, point) && !isStricter(it.speedLimit, point.speedLimit))) state.slowDownDone = true
    }

    /** Com bipes progressivos, a fala termina antes do pico, para não o cobrir. */
    private fun closeDistance(fix: Fix) =
        if (beepsProgressively(fix)) peakDistance(fix) + fix.speedMps * SPEECH_SECONDS
        else maxOf(80.0, fix.speedMps * CLOSE_SECONDS)

    /** Libera um novo aviso quando o ponto ficou para trás ou o trajeto se afastou dele. */
    private fun rearm(fix: Fix, heading: Double) {
        val iterator = tracked.entries.iterator()
        while (iterator.hasNext()) {
            val (point, state) = iterator.next()
            val distance = Geo.distance(fix.latitude, fix.longitude, point.latitude, point.longitude)
            val angle = angleTo(fix, heading, point)
            // Numa curva fechada, o radar que ainda vem chega a ficar para trás do rumo.
            state.passed = angle > 90 && !isOnPath(point, TURN_METERS)
            if ((state.passed && distance > PASSED_REARM_METERS) || distance > state.rearmDistance) iterator.remove()
        }
    }

    /** Um aviso já dado segue até o fim: numa curva, o rumo do veículo muda antes do ponto. */
    private fun isOpposite(point: AlertPoint, heading: Double) =
        point.heading != null && Geo.angleDifference(point.heading.toDouble(), heading) > OPPOSITE_ANGLE

    private fun isAhead(fix: Fix, heading: Double, item: Upcoming) = angleTo(fix, heading, item.point) <= MAX_ANGLE &&
        lateral(fix, heading, item) <= (LATERAL_BASE_METERS + slope(fix, item) * item.distance).coerceAtMost(LATERAL_MAX_METERS)

    /** Em estrada, um radar logo depois da curva fica fora do corredor estreito e só seria avisado em cima da hora. */
    private fun slope(fix: Fix, item: Upcoming) =
        if (fix.speedMps >= ROAD_MPS && item.point.type.group == AlertGroup.ENFORCEMENT) ROAD_SLOPE else LATERAL_SLOPE

    private fun lateral(fix: Fix, heading: Double, item: Upcoming) = abs(signedLateral(fix, heading, item))

    /** Positivo à direita do trajeto. */
    private fun signedLateral(fix: Fix, heading: Double, item: Upcoming): Double {
        val bearing = Geo.bearing(fix.latitude, fix.longitude, item.point.latitude, item.point.longitude)
        return item.distance * sin((bearing - heading) * PI / 180)
    }

    private fun angleTo(fix: Fix, heading: Double, point: AlertPoint) = Geo.angleDifference(
        heading,
        Geo.bearing(fix.latitude, fix.longitude, point.latitude, point.longitude),
    )

    private fun warnDistance(type: AlertType, fix: Fix): Double {
        val base = fix.speedMps * config.leadTimeSeconds
        if (type == AlertType.SPEED_BUMP) return (base * 0.6).coerceIn(80.0, 500.0)
        // A antecedência conta até o pico dos bipes, senão as primeiras etapas não caberiam.
        val peak = if (type.group == AlertGroup.ENFORCEMENT && beepsProgressively(fix)) config.peakMeters else 0
        return base.coerceIn(150.0, 1000.0) + peak
    }

    private fun isOverLimit(fix: Fix, point: AlertPoint) =
        point.type.enforcesSpeed && exceeds(fix.speedKmh, point.speedLimit)

    private fun isStricter(limit: Int?, than: Int?) = limit != null && (than == null || limit < than)

    companion object {
        /** Alcance do que aparece na tela. */
        const val VISIBLE_METERS = 2000.0
        const val PROXIMITY_STAGES = 4
        private val STAGE_SECONDS = listOf(7.0, 3.5, 0.0)
        private const val PROGRESSIVE_MIN_MPS = 5.5
        private const val MAX_ACCURACY_METERS = 100.0
        private const val MIN_SPEED_MPS = 2.8
        private const val MERGE_METERS = 80.0
        private const val SAME_SPOT_METERS = 30.0
        private const val SAME_ROAD_METERS = 15.0
        private const val PASSED_REARM_METERS = 200.0

        /** De menos, o radar que acaba de passar pareceria estar à frente, pelo erro do GPS. */
        private val TURN_METERS = 60.0..1000.0
        private const val SURE_FIXES = 3
        private const val CLOSE_SECONDS = 6.0
        private const val SPEECH_SECONDS = 4.5
        private const val GPS_DELAY_SECONDS = 1.0
        private const val MAX_ANGLE = 45.0

        /** Com folga: numa serra, a própria pista chega a virar mais de 90 graus antes do radar. */
        private const val OPPOSITE_ANGLE = 135.0
        private const val LATERAL_BASE_METERS = 30.0
        private const val LATERAL_SLOPE = 0.15
        private const val LATERAL_MAX_METERS = 180.0

        /** 95 km/h: abaixo disso, na serra e na cidade, o corredor largo pegaria radares da via ao lado. */
        private const val ROAD_MPS = 26.4
        private const val ROAD_SLOPE = 0.35

        /** Mais longe, o erro do rumo passa da distância entre duas pistas. */
        private const val LANE_METERS = 300.0
        private const val LANE_GAP_METERS = 8.0
        private const val MAX_SHOWN = 3
        private const val GPS_MARGIN_KMH = 2.0

        /** Com folga para o erro do GPS. Sem limite conhecido, não há excesso. */
        fun exceeds(speedKmh: Double, limit: Int?) = limit != null && speedKmh > limit + GPS_MARGIN_KMH
    }
}
