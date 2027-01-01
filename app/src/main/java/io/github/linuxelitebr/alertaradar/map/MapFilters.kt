package io.github.linuxelitebr.alertaradar.map

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.linuxelitebr.alertaradar.Palette
import io.github.linuxelitebr.alertaradar.R
import io.github.linuxelitebr.alertaradar.core.AlertGroup
import io.github.linuxelitebr.alertaradar.core.AlertType
import java.io.Serializable

/** O que o mapa mostra por cima das estradas. Os postos não são pontos de alerta: vêm no mapa do Brasil. */
data class MapLayers(
    val groups: Set<AlertGroup> = setOf(AlertGroup.ENFORCEMENT),
    val stations: Boolean = false,
) : Serializable

/** Os botões do filtro. Polícia e outros pontos dividem um só. */
private val filters = listOf(
    R.string.map_radars to setOf(AlertGroup.ENFORCEMENT),
    R.string.map_bumps to setOf(AlertGroup.BUMP),
    R.string.map_tolls to setOf(AlertGroup.TOLL),
    R.string.map_others to setOf(AlertGroup.POLICE, AlertGroup.OTHER),
)

@Composable
fun MapFilters(layers: MapLayers, count: Map<AlertType, Int>, onChange: (MapLayers) -> Unit) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
    Arrangement.spacedBy(4.dp),
) {
    for ((label, own) in filters) {
        if (count.none { it.key.group in own && it.value > 0 }) continue
        val on = layers.groups.containsAll(own)
        Chip(label, Color(PointPainter.color(own.first())), on) {
            onChange(layers.copy(groups = if (it) layers.groups + own else layers.groups - own))
        }
    }
    Chip(R.string.map_stations, Color(StationPainter.COLOR), layers.stations) { onChange(layers.copy(stations = it)) }
}

@Composable
private fun Chip(label: Int, color: Color, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.heightIn(min = 48.dp).clip(CircleShape).background(if (on) Palette.Raised else Color.Transparent)
        .border(1.dp, Palette.Line, CircleShape)
        .toggleable(on, role = Role.Checkbox, onValueChange = onChange)
        .padding(horizontal = 9.dp),
    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    Box(Modifier.size(10.dp).background(if (on) color else Palette.Line, CircleShape))
    val ink = if (on) Palette.Ink else Palette.Muted
    Text(stringResource(label), color = ink, style = MaterialTheme.typography.bodySmall)
}
