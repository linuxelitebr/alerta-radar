package io.github.linuxelitebr.alertaradar.map

import io.github.linuxelitebr.alertaradar.core.AlertGroup
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.map.MapFrame
import io.github.linuxelitebr.alertaradar.core.map.MapPlace
import io.github.linuxelitebr.alertaradar.core.map.MapPoints
import io.github.linuxelitebr.alertaradar.core.map.Mercator

/** O que a pessoa tocou no mapa. */
sealed interface MapPick {
    data class Alert(val point: AlertPoint) : MapPick
    data class Station(val place: MapPlace) : MapPick
}

/** O radar ou posto mais perto do toque, a até [reach] pixels. Empatados, vale o radar. */
fun pick(
    frame: MapFrame,
    points: MapPoints?,
    groups: Set<AlertGroup>,
    stations: List<MapPlace>,
    x: Float,
    y: Float,
    reach: Float,
): MapPick? {
    val point = points?.nearest(frame, groups, x, y, reach)
    val station = stations.minByOrNull { frame.distance(it.x, it.y, x, y) }
    val away = station?.let { frame.distance(it.x, it.y, x, y) } ?: Float.MAX_VALUE
    val alertAway = point?.let { frame.distance(Mercator.x(it.longitude), Mercator.y(it.latitude), x, y) } ?: reach
    return when {
        station != null && away < alertAway -> MapPick.Station(station)
        else -> point?.let(MapPick::Alert)
    }
}
