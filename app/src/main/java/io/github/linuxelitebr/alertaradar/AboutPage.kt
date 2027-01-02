package io.github.linuxelitebr.alertaradar

import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Date

@Composable
fun About(
    state: ScreenState,
    actions: ScreenActions,
    back: () -> Unit,
    openData: () -> Unit,
) = Scrollable {
    val total = state.countByType.values.sum()
    val small = MaterialTheme.typography.bodySmall
    Title(stringResource(R.string.about_title), back)
    Row(Modifier.padding(top = 16.dp, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(84.dp).clip(RoundedCornerShape(21.dp)).background(Color(0xFF1B1917)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(R.drawable.ic_foreground), contentDescription = null,
                Modifier.requiredSize(126.dp), contentScale = ContentScale.FillBounds,
            )
        }
        Column(Modifier.padding(start = 18.dp)) {
            Text(stringResource(R.string.app_name), fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.version, state.version), color = Palette.Muted)
        }
    }
    PrimaryButton(stringResource(R.string.check_updates)) { actions.checkUpdate() }
    Text(
        stringResource(R.string.check_updates_detail),
        Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp, bottom = 24.dp),
        color = Palette.Muted, style = small,
    )
    HorizontalDivider()
    Spacer(Modifier.height(14.dp))
    Fact(stringResource(R.string.data_row), stringResource(R.string.data_points, formatNumber(total)))
    Fact(stringResource(R.string.data_open), stringResource(R.string.data_points, formatNumber(state.openCount)))
    if (state.baseCount > 0) {
        val date = state.importedAt?.let { DateFormat.getDateFormat(LocalContext.current).format(Date(it)) }
        Fact(
            stringResource(R.string.data_mine),
            if (date == null) stringResource(R.string.data_bundled) else stringResource(R.string.data_imported, date),
        )
    }
    Spacer(Modifier.height(14.dp))
    LinkRow(stringResource(R.string.data_title), onClick = openData)
    LinkRow(stringResource(R.string.open_credit), stringResource(R.string.open_license)) {
        actions.openUrl(R.string.url_open_credit)
    }
    LinkRow(stringResource(R.string.official_credit), stringResource(R.string.open_license)) {
        actions.openUrl(R.string.url_official_credit)
    }
    LinkRow(stringResource(R.string.rain_credit), stringResource(R.string.rain_license)) {
        actions.openUrl(R.string.url_rain)
    }
    LinkRow(stringResource(R.string.source_code)) { actions.openUrl(R.string.url_source) }
    LinkRow(stringResource(R.string.privacy)) { actions.openUrl(R.string.url_privacy) }
    LinkRow(stringResource(R.string.license), stringResource(R.string.license_name)) {
        actions.openUrl(R.string.url_license)
    }
    Spacer(Modifier.height(16.dp))
    Spacer(Modifier.weight(1f))
    Text(stringResource(R.string.works_offline), Modifier.padding(bottom = 12.dp), style = small)
    Text(stringResource(R.string.disclaimer), color = Palette.Muted, style = small)
    Text(stringResource(R.string.made_in_brazil), Modifier.padding(top = 12.dp), style = small)
}

/** Com letra grande, quem quebra ou desce de linha é o valor, e não o nome. */
@Composable
private fun Fact(name: String, value: String) = FlowRow(Modifier.fillMaxWidth()) {
    Text(name, Modifier.padding(end = 12.dp))
    Text(value, Modifier.weight(1f), color = Palette.Muted, textAlign = TextAlign.End)
}
