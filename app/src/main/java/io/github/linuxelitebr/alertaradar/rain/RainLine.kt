package io.github.linuxelitebr.alertaradar.rain

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linuxelitebr.alertaradar.Palette
import io.github.linuxelitebr.alertaradar.R
import io.github.linuxelitebr.alertaradar.core.rain.RainTracker
import io.github.linuxelitebr.alertaradar.core.rain.RainView
import java.util.Date

/** A chance de chuva no painel, com a fonte e a hora da consulta. */
@Composable
fun RainLine(rain: RainView) = Column(
    Modifier.fillMaxWidth().padding(top = 18.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    val here = rain.here
    val later = rain.later
    if (here == null) {
        Text(
            stringResource(R.string.rain_trying), color = Palette.Muted,
            fontSize = 18.sp, lineHeight = 23.sp, textAlign = TextAlign.Center,
        )
        return@Column
    }
    Text(
        when {
            later == null -> stringResource(R.string.rain_now, here)
            rain.moving -> stringResource(R.string.rain_now_ahead, here, later)
            else -> stringResource(R.string.rain_now_later, here, later)
        },
        color = if (maxOf(here, later ?: 0) >= RainTracker.LIKELY) Palette.Ink else Palette.Muted,
        fontSize = 20.sp, lineHeight = 25.sp, textAlign = TextAlign.Center,
    )
    Text(
        stringResource(R.string.rain_source, DateFormat.getTimeFormat(LocalContext.current).format(Date(rain.askedAt))),
        color = Palette.Muted, fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
    )
}
