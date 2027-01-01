package io.github.linuxelitebr.alertaradar.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.linuxelitebr.alertaradar.MessageDialog
import io.github.linuxelitebr.alertaradar.Palette
import io.github.linuxelitebr.alertaradar.PrimaryButton
import io.github.linuxelitebr.alertaradar.R
import io.github.linuxelitebr.alertaradar.ScreenActions
import io.github.linuxelitebr.alertaradar.ScreenState
import io.github.linuxelitebr.alertaradar.Scrollable
import io.github.linuxelitebr.alertaradar.Title
import io.github.linuxelitebr.alertaradar.core.map.InstalledMap
import io.github.linuxelitebr.alertaradar.core.map.MapOffer
import io.github.linuxelitebr.alertaradar.core.map.MapStore
import java.text.Collator
import java.util.Locale

/** Os mapas do aparelho e os que dá para baixar. Nada aqui usa a internet antes de um toque. */
@Composable
fun MapFilesPage(state: ScreenState, actions: ScreenActions, back: () -> Unit) = Scrollable {
    val maps = state.maps
    var removing by remember { mutableStateOf<InstalledMap?>(null) }
    Title(stringResource(R.string.maps_title), back)
    Text(stringResource(R.string.maps_help), Modifier.padding(top = 16.dp, bottom = 16.dp), color = Palette.Muted)
    // Diálogo: no fim da lista, um aviso no topo não seria visto.
    maps.error?.let { MessageDialog(stringResource(it), actions.dismissMapError) }

    val offers = maps.offers.orEmpty().associateBy { it.code }
    if (maps.installed.isNotEmpty()) Section(R.string.maps_here)
    for (map in maps.installed) {
        val newer = offers[map.code]?.takeIf { it.date > map.date }
        MapRow(map.name, stringResource(R.string.maps_installed, size(map.bytes), day(map.date)), maps.progress[map.code], {
            actions.cancelMap(map.code)
        }) {
            if (newer != null) RowButton(R.string.maps_update) { actions.downloadMap(newer) }
            RowButton(R.string.maps_remove) { removing = map }
        }
    }
    val present = maps.installed.map { it.code }.toSet()
    val missing = maps.offers.orEmpty().filter { it.code !in present }.sortedWith(order)
    if (missing.isNotEmpty()) Section(R.string.maps_available)
    for (offer in missing) {
        MapRow(offer.name, size(offer.bytes), maps.progress[offer.code], { actions.cancelMap(offer.code) }) {
            RowButton(R.string.maps_download) { actions.downloadMap(offer) }
        }
    }
    if (maps.offers == null) {
        Spacer(Modifier.height(24.dp))
        PrimaryButton(stringResource(if (maps.listing) R.string.maps_listing else R.string.maps_list), actions.listMaps)
    }

    removing?.let { map ->
        AlertDialog(
            onDismissRequest = { removing = null },
            confirmButton = {
                RowButton(R.string.maps_remove) {
                    actions.removeMap(map.code)
                    removing = null
                }
            },
            dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.cancel)) } },
            text = { Text(stringResource(R.string.maps_remove_confirm, map.name), color = Palette.Ink) },
            containerColor = Palette.Raised,
        )
    }
}

/** Em português, "Pará" vem antes de "Paraíba", e não depois de todos sem acento. */
private val order = compareBy<MapOffer> { it.code != MapStore.COUNTRY_CODE }
    .thenBy(Collator.getInstance(Locale.forLanguageTag("pt-BR"))) { it.name }

@Composable
private fun Section(title: Int) = Text(
    stringResource(title), Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() },
    fontWeight = FontWeight.SemiBold,
)

@Composable
private fun MapRow(name: String, detail: String, progress: Int?, cancel: () -> Unit, buttons: @Composable () -> Unit) {
    HorizontalDivider()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name)
            Text(
                when (progress) {
                    null -> detail
                    MapsState.WAITING -> stringResource(R.string.maps_waiting)
                    else -> stringResource(R.string.maps_progress, progress)
                },
                color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
            )
        }
        if (progress == null) buttons() else RowButton(R.string.cancel, cancel)
    }
}

@Composable
private fun RowButton(label: Int, onClick: () -> Unit) = TextButton(onClick) {
    Text(stringResource(label), color = Palette.Amber, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun size(bytes: Long) = stringResource(R.string.maps_size, bytes / 1e6)

/** AAAA-MM-DD para DD/MM/AAAA. */
private fun day(date: String) = date.split('-').reversed().joinToString("/")
