package io.github.linuxelitebr.alertaradar.core

/**
 * Soma duas bases sem apagar pontos. [twins] liga, nos dois sentidos, os pontos que parecem ser o mesmo
 * lugar visto por cada base: o par gera uma fala só, dada pelo que vier primeiro no trajeto.
 */
class Merged(val points: List<AlertPoint>, val twins: Map<AlertPoint, AlertPoint>)

object Twins {
    /** Acima disso, o mesmo radar é raro e radares vizinhos diferentes ficam comuns. */
    private const val MAX_METERS = 50.0
    private const val MAX_BUMP_METERS = 30.0

    /** Com limites diferentes, só pontos colados: mais longe, pode ser outra pista. */
    private const val MAX_DIFFERENT_LIMIT_METERS = 15.0

    /** Nenhuma base tem prioridade. Num par com limites diferentes, vale o menor. */
    fun merge(first: List<AlertPoint>, second: List<AlertPoint>): Merged {
        val a = first.distinct()
        val seen = a.toHashSet()
        val b = second.distinct().filterNot(seen::contains)
        if (a.isEmpty() || b.isEmpty()) return Merged(a + b, emptyMap())

        // Só o mais próximo de cada lado, e só se a escolha for recíproca: uma fila de radares não vira um.
        val nearestInA = nearest(b, AlertIndex(a))
        val nearestInB = nearest(nearestInA.values.toSet(), AlertIndex(b))
        val pairs = nearestInA.filter { (p, q) -> nearestInB[q] == p }
        if (pairs.isEmpty()) return Merged(a + b, emptyMap())

        val adjusted = HashMap<AlertPoint, AlertPoint>()
        for ((p, q) in pairs) {
            val limit = listOfNotNull(p.speedLimit, q.speedLimit).minOrNull()
            adjusted[p] = p.copy(speedLimit = limit)
            adjusted[q] = q.copy(speedLimit = limit)
        }
        val twins = HashMap<AlertPoint, AlertPoint>()
        for ((p, q) in pairs) {
            val x = adjusted.getValue(p)
            val y = adjusted.getValue(q)
            if (x != y) {
                twins[x] = y
                twins[y] = x
            }
        }
        return Merged((a + b).map { adjusted[it] ?: it }.distinct(), twins)
    }

    private fun nearest(points: Collection<AlertPoint>, others: AlertIndex): Map<AlertPoint, AlertPoint> {
        val found = HashMap<AlertPoint, AlertPoint>()
        for (point in points) {
            others.near(point.latitude, point.longitude, MAX_METERS)
                .filter { matches(point, it) }
                .minByOrNull { distance(point, it) }
                ?.let { found[point] = it }
        }
        return found
    }

    private fun matches(a: AlertPoint, b: AlertPoint): Boolean {
        if (a.type.group != b.type.group) return false
        // O radar móvel muda de lugar: perto de um fixo, continua sendo outro.
        if ((a.type == AlertType.MOBILE_CAMERA) != (b.type == AlertType.MOBILE_CAMERA)) return false
        val sameLimit = a.speedLimit == null || b.speedLimit == null || a.speedLimit == b.speedLimit
        val reach = when {
            a.type.group == AlertGroup.BUMP -> MAX_BUMP_METERS
            sameLimit -> MAX_METERS
            else -> MAX_DIFFERENT_LIMIT_METERS
        }
        return distance(a, b) <= reach
    }

    private fun distance(a: AlertPoint, b: AlertPoint) = Geo.distance(a.latitude, a.longitude, b.latitude, b.longitude)
}
