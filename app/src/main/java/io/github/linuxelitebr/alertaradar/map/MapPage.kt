package io.github.linuxelitebr.alertaradar.map

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linuxelitebr.alertaradar.Palette
import io.github.linuxelitebr.alertaradar.Position
import io.github.linuxelitebr.alertaradar.PrimaryButton
import io.github.linuxelitebr.alertaradar.R
import io.github.linuxelitebr.alertaradar.ScreenActions
import io.github.linuxelitebr.alertaradar.ScreenState
import io.github.linuxelitebr.alertaradar.Title
import io.github.linuxelitebr.alertaradar.core.AlertGroup
import io.github.linuxelitebr.alertaradar.core.map.MapCamera
import io.github.linuxelitebr.alertaradar.core.map.MapLevel
import io.github.linuxelitebr.alertaradar.core.map.MapPoints
import io.github.linuxelitebr.alertaradar.core.map.MapSet
import io.github.linuxelitebr.alertaradar.core.map.MapStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

@Composable
fun MapPage(state: ScreenState, actions: ScreenActions, back: () -> Unit, openFiles: () -> Unit) {
    val position = rememberSaveable(saver = MapPosition.Saver) { MapPosition(MapCamera.BRAZIL) }
    var layers by rememberSaveable { mutableStateOf(MapLayers()) }
    // Girar a tela não pode desfazer o lugar que a pessoa escolheu.
    var centered by rememberSaveable { mutableStateOf(0.0 to 0.0) }
    var selected by remember { mutableStateOf<MapPick?>(null) }
    val density = LocalDensity.current.density
    val mapTitle = stringResource(R.string.map_title)
    val index = state.data?.index
    val points by produceState<MapPoints?>(null, index) {
        value = index?.let { withContext(Dispatchers.Default) { MapPoints(it) } }
    }
    val maps = rememberMaps(state, actions)
    val tiles = remember(maps) { maps?.let(::MapTiles) }

    fun center(me: Position) {
        centered = me.latitude to me.longitude
        if (!MapCamera.covers(me.latitude, me.longitude)) return
        position.hold()
        val hasCountry = state.maps.installed.any { it.code == MapStore.COUNTRY_CODE }
        position.camera = MapCamera.at(me.latitude, me.longitude, if (hasCountry) HERE_ZOOM else DOTS_ZOOM)
    }
    LaunchedEffect(Unit) { if (state.canLocate) actions.locate(false) }
    LaunchedEffect(state.me) { state.me?.let { if (centered != it.latitude to it.longitude) center(it) } }
    DisposableEffect(Unit) { onDispose(actions.stopLocating) }

    // O toque já é o pedido: não faz sentido pedir outro na página seguinte.
    val getMaps = {
        if (state.maps.offers == null) actions.listMaps()
        openFiles()
    }
    BackHandler(selected != null) { selected = null }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Header(state, layers, {
            layers = it
            selected = null
        }, back, openFiles)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            MapView(
                position, tiles, points, layers.groups, layers.stations, selected, state.me,
                onSelect = { selected = it },
                modifier = Modifier.fillMaxSize().semantics { contentDescription = mapTitle },
            )
            Hint(state, position, layers, maps, loading = points == null, getMaps, Modifier.align(Alignment.TopCenter))
            // Num lugar fixo: se subissem com o cartão, o dedo erraria o botão. Acima do meio, para não encostar nele.
            Column(Modifier.align(BiasAlignment(1f, -0.25f)).padding(12.dp), Arrangement.spacedBy(10.dp)) {
                RoundButton(R.string.map_locate, {
                    state.me?.let(::center)
                    actions.locate(true)
                }) { Target() }
                RoundButton(R.string.map_closer, { position.camera = position.camera.zoomBy(1.0, 0f, 0f, density) }) {
                    Cross(vertical = true)
                }
                RoundButton(R.string.map_farther, { position.camera = position.camera.zoomBy(-1.0, 0f, 0f, density) }) {
                    Cross(vertical = false)
                }
            }
            // Com o celular deitado, o cartão não pode chegar aos botões.
            Column(Modifier.align(Alignment.BottomStart).widthIn(max = 440.dp).padding(12.dp), Arrangement.spacedBy(8.dp)) {
                val pick = selected
                if (pick != null) {
                    PickDetails(pick, state.data, actions) { selected = null }
                } else if (maps != null && !maps.hasCountry) {
                    Column(Modifier.fillMaxWidth().background(Palette.Raised, RoundedCornerShape(14.dp)).padding(16.dp)) {
                        Text(stringResource(R.string.map_missing), Modifier.padding(bottom = 12.dp))
                        PrimaryButton(stringResource(R.string.map_get), getMaps)
                    }
                }
                Text(
                    stringResource(R.string.open_credit),
                    Modifier.background(Palette.Black.copy(alpha = 0.7f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    color = Palette.Muted,
                    style = MaterialTheme.typography.bodySmall, fontSize = 12.sp, lineHeight = 14.sp,
                )
            }
        }
    }
}

/** Com o celular deitado, título e filtros dividem a linha, para sobrar mapa. */
@Composable
private fun Header(
    state: ScreenState,
    layers: MapLayers,
    onChange: (MapLayers) -> Unit,
    back: () -> Unit,
    openFiles: () -> Unit,
) {
    val wide = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    val top = if (wide) 4.dp else 16.dp
    Row(Modifier.padding(start = 24.dp, end = 12.dp, top = top), verticalAlignment = Alignment.CenterVertically) {
        Title(stringResource(R.string.map_page), back)
        Box(Modifier.weight(1f)) { if (wide) MapFilters(layers, state.countByType, onChange) }
        TextButton(openFiles) { Text(stringResource(R.string.maps_button), color = Palette.Amber) }
    }
    if (!wide) MapFilters(layers, state.countByType, onChange)
}

/** Um aviso por vez, o que mais explica o que falta no mapa. */
@Composable
private fun Hint(
    state: ScreenState,
    position: MapPosition,
    layers: MapLayers,
    maps: MapSet?,
    loading: Boolean,
    getMaps: () -> Unit,
    modifier: Modifier,
) {
    val bumpsHidden by remember(layers) {
        derivedStateOf { AlertGroup.BUMP in layers.groups && position.camera.zoom < BUMP_ZOOM }
    }
    val streetsMissing by remember(maps) {
        derivedStateOf {
            maps != null && maps.hasCountry && position.camera.zoom >= STREETS_ZOOM && !maps.hasStreetsAt(position.camera)
        }
    }
    val stationsHidden by remember(layers) {
        derivedStateOf { layers.stations && position.camera.zoom < MapLevel.STATIONS_ZOOM }
    }
    val stationsMissing = layers.stations && maps != null && maps.hasCountry && !maps.hasStations
    val text = when {
        loading -> R.string.data_loading
        state.locating -> R.string.map_locating
        stationsMissing -> R.string.map_stations_missing
        stationsHidden && bumpsHidden -> R.string.map_both_far
        bumpsHidden -> R.string.map_bumps_far
        stationsHidden -> R.string.map_stations_far
        streetsMissing -> R.string.map_streets
        else -> return
    }
    val needsMap = text == R.string.map_streets || text == R.string.map_stations_missing
    val shape = RoundedCornerShape(14.dp)
    Text(
        stringResource(text),
        modifier.padding(8.dp).clip(shape).background(Palette.Raised)
            .clickable(needsMap, role = Role.Button, onClick = getMaps)
            .padding(horizontal = 14.dp, vertical = if (needsMap) 14.dp else 8.dp),
        color = if (needsMap) Palette.Amber else Palette.Ink,
        style = MaterialTheme.typography.bodySmall,
    )
}

/** De mais longe, as ruas não apareceriam nem com o mapa do estado. */
private const val STREETS_ZOOM = 13.0

/** Mostra as ruas e um bairro inteiro em volta da pessoa. */
private const val HERE_ZOOM = 13.3

/** Sem mapa, só os pontos orientam: é preciso ver vários. */
private const val DOTS_ZOOM = 9.0

/** Abre de novo quando um mapa chega ou é apagado, e fecha os arquivos ao sair da página. */
@Composable
private fun rememberMaps(state: ScreenState, actions: ScreenActions): MapSet? {
    val maps by produceState<MapSet?>(null, state.maps.installed) {
        var opened: MapSet? = null
        try {
            withContext(Dispatchers.IO) { opened = actions.openMaps() }
            value = opened
            awaitCancellation()
        } finally {
            opened?.close()
        }
    }
    return maps
}

@Composable
private fun RoundButton(label: Int, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val description = stringResource(label)
    Box(
        Modifier.size(52.dp).clip(CircleShape).background(Palette.Raised)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { icon() }
}

@Composable
private fun Cross(vertical: Boolean) = Canvas(Modifier.size(20.dp)) {
    val width = 2.5.dp.toPx()
    drawLine(Palette.Ink, Offset(0f, center.y), Offset(size.width, center.y), width, StrokeCap.Round)
    if (vertical) drawLine(Palette.Ink, Offset(center.x, 0f), Offset(center.x, size.height), width, StrokeCap.Round)
}

@Composable
private fun Target() = Canvas(Modifier.size(24.dp)) {
    val width = 2.5.dp.toPx()
    val radius = size.width * 0.33f
    drawCircle(Palette.Ink, radius, style = Stroke(width))
    drawCircle(Palette.Ink, size.width * 0.12f)
    for ((x, y) in listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)) {
        val direction = Offset(x, y)
        drawLine(Palette.Ink, center + direction * radius, center + direction * (size.width / 2), width)
    }
}
