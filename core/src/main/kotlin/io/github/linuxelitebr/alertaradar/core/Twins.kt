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
        val seen = first.toHashSet()
        val others = second.filterNot(seen::contains)
        val pairs = pairs(first, others)

        val adjusted = HashMap<AlertPoint, AlertPoint>()
        val twins = HashMap<AlertPoint, AlertPoint>()
        for ((p, q) in pairs) {
            val limit = listOfNotNull(p.speedLimit, q.speedLimit).minOrNull()
            val x = p.copy(speedLimit = limit)
            val y = q.copy(speedLimit = limit)
            if (x != p) adjusted[p] = x
            if (y != q) adjusted[q] = y
            if (x != y) {
                twins[x] = y
                twins[y] = x
            }
        }
        // O ajuste do limite pode igualar dois pontos.
        return Merged((first + others).mapTo(LinkedHashSet()) { adjusted[it] ?: it }.toList(), twins)
    }

    /**
     * Soma as bases que vêm no app numa só. De cada par fica o ponto de [main], com o menor limite dos dois:
     * assim a base importada continua formando par com um ponto só.
     */
    fun union(main: List<AlertPoint>, extra: List<AlertPoint>): List<AlertPoint> {
        val others = extra - main.toHashSet()
        val pairs = pairs(others, main)
        val repeated = pairs.values.toHashSet()
        val points = main.map { point ->
            val limit = listOfNotNull(point.speedLimit, pairs[point]?.speedLimit).minOrNull()
            if (limit == point.speedLimit) point else point.copy(speedLimit = limit)
        }
        return points + others.filterNot(repeated::contains)
    }

    /** Só o mais próximo de cada lado, e só se a escolha for recíproca: uma fila de radares não vira um. */
    private fun pairs(first: List<AlertPoint>, second: List<AlertPoint>): Map<AlertPoint, AlertPoint> {
        if (first.isEmpty() || second.isEmpty()) return emptyMap()
        val index = AlertIndex(first)
        val nearestInFirst = HashMap<AlertPoint, AlertPoint>()
        val nearestInSecond = HashMap<AlertPoint, AlertPoint>()
        for (p in second) {
            for (q in index.near(p.latitude, p.longitude, MAX_METERS)) {
                if (!matches(p, q)) continue
                val distance = distance(p, q)
                nearestInFirst.merge(p, q) { old, new -> if (distance < distance(p, old)) new else old }
                nearestInSecond.merge(q, p) { old, new -> if (distance < distance(old, q)) new else old }
            }
        }
        return nearestInFirst.filter { (p, q) -> nearestInSecond[q] == p }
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
