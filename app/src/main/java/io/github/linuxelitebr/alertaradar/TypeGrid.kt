package io.github.linuxelitebr.alertaradar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.linuxelitebr.alertaradar.core.AlertType

private val GAP = 12.dp
private val PADDING = 14.dp
private val ICON = 40.dp
private val LABEL = 18.sp

/** "rodoviária", a palavra mais larga, em relação ao tamanho da letra, com folga. */
private const val WIDEST_WORD = 4.7f

/** Em pares, como aparecem. O último ocupa a linha inteira. */
private val choices = listOf(
    AlertType.FIXED_CAMERA, AlertType.MOBILE_CAMERA,
    AlertType.SPEED_BUMP, AlertType.POLICE,
    AlertType.TRAFFIC_LIGHT_SPEED, AlertType.TRAFFIC_LIGHT_CAMERA,
    AlertType.TOLL,
)

/** Um cartão por tipo: alvos grandes, para acertar de luva. */
@Composable
fun TypeGrid(onChoose: (AlertType) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val screen = LocalConfiguration.current
    val word = with(LocalDensity.current) { LABEL.toDp() } * WIDEST_WORD
    val fit = ((maxWidth + GAP) / (word + PADDING * 2 + GAP)).toInt()
    val columns = fit.coerceIn(1, if (screen.screenWidthDp > screen.screenHeightDp) 3 else 2)
    val height = if (screen.screenHeightDp >= TALL_SCREEN_DP) 136.dp else 104.dp
    Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
        if (columns == 1) {
            choices.forEach { WideCard(it, onChoose) }
        } else {
            choices.dropLast(1).chunked(columns).forEach { row ->
                // Com um nome em duas linhas, o vizinho acompanha a altura.
                Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(GAP)) {
                    row.forEach { Card(it, height, Modifier.weight(1f).fillMaxHeight(), onChoose) }
                }
            }
            WideCard(choices.last(), onChoose)
        }
    }
}

@Composable
private fun Card(type: AlertType, height: Dp, modifier: Modifier, onChoose: (AlertType) -> Unit) = Column(
    modifier.card { onChoose(type) }.heightIn(min = height).padding(PADDING),
    Arrangement.SpaceBetween,
) {
    TypeIcon(type, ICON)
    Label(type, Modifier.padding(top = 8.dp))
}

@Composable
private fun WideCard(type: AlertType, onChoose: (AlertType) -> Unit) = Row(
    Modifier.fillMaxWidth().card { onChoose(type) }.heightIn(min = 72.dp).padding(PADDING),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    TypeIcon(type, ICON)
    Label(type)
}

@Composable
private fun Label(type: AlertType, modifier: Modifier = Modifier) =
    Text(type.label, modifier, fontSize = LABEL, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)

private fun Modifier.card(onClick: () -> Unit) =
    clip(RoundedCornerShape(18.dp)).background(Palette.Raised).clickable(role = Role.Button, onClick = onClick)

private const val TALL_SCREEN_DP = 720
