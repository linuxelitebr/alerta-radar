package io.github.linuxelitebr.alertaradar.core.road

import io.github.linuxelitebr.alertaradar.core.Geo
import io.github.linuxelitebr.alertaradar.core.map.MapLevel
import io.github.linuxelitebr.alertaradar.core.map.MapSet

/** Lê do mapa baixado as vias em volta do carro, e de novo só quando ele se aproxima da borda. Não é thread-safe. */
class RoadSource(private val maps: MapSet) {
    private var latitude = 0.0
    private var longitude = 0.0
    private var loaded = false

    fun needsReload(latitude: Double, longitude: Double) = !maps.isEmpty &&
        (!loaded || Geo.distance(latitude, longitude, this.latitude, this.longitude) > RELOAD_METERS)

    fun load(latitude: Double, longitude: Double): Roads {
        val cells = LEVELS.flatMap { maps.around(it, latitude, longitude, WINDOW_METERS) }
        this.latitude = latitude
        this.longitude = longitude
        loaded = true
        return Roads.around(latitude, longitude, WINDOW_METERS, cells)
    }

    private companion object {
        val LEVELS = listOf(MapLevel.NEAR, MapLevel.STREET)
        const val WINDOW_METERS = 5_000.0

        /** A 200 km/h, ainda sobram 12 s para ler antes que falte mapa à frente. */
        const val RELOAD_METERS = 3_000.0
    }
}
