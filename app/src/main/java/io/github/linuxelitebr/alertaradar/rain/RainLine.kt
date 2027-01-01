package io.github.linuxelitebr.alertaradar.rain

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linuxelitebr.alertaradar.Palette
import io.github.linuxelitebr.alertaradar.R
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
    val color = if (rain.likely) Palette.Rain else Palette.Muted
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Drop(color)
        Text(
            when {
                later == null -> stringResource(R.string.rain_now, here)
                rain.moving -> stringResource(R.string.rain_now_ahead, here, later)
                else -> stringResource(R.string.rain_now_later, here, later)
            },
            Modifier.weight(1f, fill = false),
            color = color, fontSize = 20.sp, lineHeight = 25.sp, textAlign = TextAlign.Center,
            fontWeight = if (rain.likely) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
    // Diz quantos centros preveem chuva, e também quando algum faltou. Com todos sem chuva, não há o que dizer.
    if (rain.votes > 0 || rain.of < CENTERS) {
        Text(
            pluralStringResource(R.plurals.rain_votes, rain.votes, rain.votes, rain.of),
            color = if (rain.votes > 0) Palette.Ink else Palette.Muted,
            fontSize = 17.sp, lineHeight = 22.sp, textAlign = TextAlign.Center,
        )
    }
    Text(
        stringResource(R.string.rain_source, DateFormat.getTimeFormat(LocalContext.current).format(Date(rain.askedAt))),
        color = Palette.Muted, fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
    )
}

private const val CENTERS = 3

@Composable
private fun Drop(color: Color) = Canvas(Modifier.size(15.dp, 21.dp)) {
    val (width, height) = size
    val drop = Path().apply {
        moveTo(width / 2, 0f)
        cubicTo(width * 0.62f, height * 0.24f, width, height * 0.42f, width, height * 0.65f)
        cubicTo(width, height * 0.86f, width * 0.78f, height, width / 2, height)
        cubicTo(width * 0.22f, height, 0f, height * 0.86f, 0f, height * 0.65f)
        cubicTo(0f, height * 0.42f, width * 0.38f, height * 0.24f, width / 2, 0f)
        close()
    }
    drawPath(drop, color)
}
