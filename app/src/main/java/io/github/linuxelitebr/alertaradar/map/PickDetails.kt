package io.github.linuxelitebr.alertaradar.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.linuxelitebr.alertaradar.AlertData
import io.github.linuxelitebr.alertaradar.Dismiss
import io.github.linuxelitebr.alertaradar.Palette
import io.github.linuxelitebr.alertaradar.Position
import io.github.linuxelitebr.alertaradar.R
import io.github.linuxelitebr.alertaradar.ScreenActions
import io.github.linuxelitebr.alertaradar.core.AlertPoint
import io.github.linuxelitebr.alertaradar.core.map.MapPlace
import io.github.linuxelitebr.alertaradar.core.map.Mercator

/** O cartão do que foi tocado no mapa. */
@Composable
fun PickDetails(pick: MapPick, data: AlertData?, actions: ScreenActions, close: () -> Unit) = when (pick) {
    is MapPick.Alert -> AlertDetails(pick.point, data, actions, close)
    is MapPick.Station -> StationDetails(pick.place, actions, close)
}

@Composable
private fun AlertDetails(point: AlertPoint, data: AlertData?, actions: ScreenActions, close: () -> Unit) =
    Card(Position(point.latitude, point.longitude), actions, close) {
        val sources = remember(point, data) { data?.sources(point).orEmpty() }.map { stringResource(it) }
        Text(point.type.label, fontWeight = FontWeight.SemiBold)
        val limit = point.speedLimit
        if (limit != null) Text(stringResource(R.string.limit, limit))
        else if (point.type.enforcesSpeed) Text(stringResource(R.string.map_no_limit), color = Palette.Muted)
        if (sources.isNotEmpty()) Source(sources.joinToString(" + "))
    }

@Composable
private fun StationDetails(station: MapPlace, actions: ScreenActions, close: () -> Unit) =
    Card(Position(Mercator.latitude(station.y), Mercator.longitude(station.x)), actions, close) {
        Text(stringResource(R.string.map_station), fontWeight = FontWeight.SemiBold)
        if (station.name.isNotEmpty()) Text(station.name)
        Source(stringResource(R.string.source_open))
    }

@Composable
private fun Source(name: String) = Text(
    stringResource(R.string.map_sources, name),
    color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
)

@Composable
private fun Card(place: Position, actions: ScreenActions, close: () -> Unit, content: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().background(Palette.Raised, RoundedCornerShape(14.dp))
        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
) {
    Column(Modifier.weight(1f).padding(top = 6.dp)) {
        content()
        TextButton(
            { actions.openMap(place) },
            contentPadding = PaddingValues(vertical = 8.dp),
        ) { Text(stringResource(R.string.map_elsewhere), color = Palette.Amber) }
    }
    Dismiss(close)
}
