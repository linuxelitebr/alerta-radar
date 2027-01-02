package io.github.linuxelitebr.alertaradar

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import io.github.linuxelitebr.alertaradar.core.AlertEngine
import io.github.linuxelitebr.alertaradar.core.Phrases
import io.github.linuxelitebr.alertaradar.core.Upcoming
import io.github.linuxelitebr.alertaradar.core.highlighted
import io.github.linuxelitebr.alertaradar.rain.RainLine
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val GAUGE_MAX_KMH = 160f
private const val GAUGE_SWEEP = 270f
private const val HOLD_MS = 1_500f
private const val SAME_PLACE_METERS = 80

/** "1,9 km": nenhuma distância do painel ocupa mais largura. */
private const val WIDEST_METERS = 1_900.0

/** O que o painel mostra, já decidido: a mesma leitura vale em pé, deitado e na janelinha. */
private class Reading(val monitor: MonitorState) {
    val over = monitor.overLimit

    /** Com "REDUZA", a distância é a do radar que pede a redução, e não a de uma lombada no caminho. */
    val next: Upcoming? = monitor.ahead.highlighted(over)
    val others = monitor.ahead.filter { it != next }
    val lost = monitor.gps != GpsStatus.OK

    val lostText = when (monitor.gps) {
        // Desligado no aparelho, o GPS não está procurando nada.
        GpsStatus.DISABLED -> R.string.gps_off
        GpsStatus.IMPRECISE -> R.string.gps_imprecise
        else -> R.string.searching_gps
    }
    val emptyText = if (monitor.waitingToMove) R.string.waiting_to_move else R.string.nothing_ahead
    val near = monitor.ahead.any { it.announced }
    private val warned = monitor.ahead.firstOrNull {
        it.announced && it.point.type.enforcesSpeed && it.point.speedLimit != null
    }

    /** O radar mais próximo não tem limite na base. Mostrar o do seguinte faria o motorista confiar no número errado. */
    val unknownLimit = over == null && next != null && next.announced && next.point.type.enforcesSpeed &&
        next.point.speedLimit == null && (warned == null || warned.distance - next.distance > SAME_PLACE_METERS)
    private val reference = warned ?: next

    /** Um número só, entre os de pistas paralelas, contradiria a voz. */
    val lanes = if (over == null && !unknownLimit) reference?.lanes.orEmpty() else emptyList()
    val limit: Int? = if (unknownLimit || lanes.isNotEmpty()) null else (over ?: reference?.point)?.speedLimit
    val lanesText = if (reference == next && lanes.isNotEmpty()) Phrases.limits(lanes) else null

    /**
     * Com uma lombada antes do radar, "dentro do limite" soaria como "pode passar".
     * Sem excesso não quer dizer dentro do limite: o radar que o mapa mostra em outra via não manda reduzir.
     */
    val withinLimit = over == null && warned != null && warned == next && lanes.isEmpty() &&
        !AlertEngine.exceeds(monitor.speedKmh.toDouble(), warned.point.speedLimit)
    val accent = when {
        over != null -> Palette.Over
        near || lost -> Palette.Amber
        else -> Palette.Calm
    }

    /**
     * O limite a partir do qual o arco mostra o excesso. Depois do aviso, só quem manda reduzir é o "REDUZA":
     * o radar que o mapa mostra em outra via não vira excesso.
     */
    val exceeded = limit?.takeIf { over != null || (!near && AlertEngine.exceeds(monitor.speedKmh.toDouble(), it)) }
    val background = if (over != null) Palette.OverBackground else Palette.Black
    val speed = if (lost) "–" else monitor.speedKmh.toString()
}

/** Tamanho que acompanha o desenho, não a fonte do sistema: estes números já são enormes. */
@Composable
internal fun Dp.asText() = with(LocalDensity.current) { toSp() }

@Composable
fun DrivingPanel(state: ScreenState, actions: ScreenActions, onAdd: () -> Unit, onClassify: (() -> Unit)? = null) {
    val reading = Reading(state.monitor)
    val background by animateColorAsState(reading.background, label = "fundo")
    BoxWithConstraints(
        Modifier.fillMaxSize().background(background).windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (maxWidth > maxHeight) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(36.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Gauge(reading, min(this@BoxWithConstraints.maxHeight - 32.dp, this@BoxWithConstraints.maxWidth * 0.42f))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        Headline(reading, gap = 16.dp)
                        Problems(state, actions)
                        if (onClassify != null) Notice(R.string.pending_title, onClick = onClassify)
                        OtherPoints(reading, count = 1)
                        Rain(state, reading)
                    }
                    BottomBar(state, actions, onAdd)
                }
            }
        } else {
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 16.dp),
            ) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Gauge(reading, min(this@BoxWithConstraints.maxWidth - 48.dp, this@BoxWithConstraints.maxHeight * 0.44f))
                    Spacer(Modifier.height(18.dp))
                    Headline(reading, gap = 28.dp)
                    Problems(state, actions)
                    if (onClassify != null) Notice(R.string.pending_title, onClick = onClassify)
                    OtherPoints(reading, count = 2)
                    Rain(state, reading)
                }
                BottomBar(state, actions, onAdd)
            }
        }
    }
}

/** O botão de marcar fica apagado sem boa precisão, mas não some: quem o procura precisa saber por quê. */
@Composable
private fun BottomBar(state: ScreenState, actions: ScreenActions, onAdd: () -> Unit) = Row(
    Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    HoldToStop(actions.stop, Modifier.weight(1f))
    AddButton(ready = state.monitor.canMark, pending = state.pending.size, onAdd)
}

@Composable
private fun Gauge(reading: Reading, size: Dp) {
    val color by animateColorAsState(if (reading.exceeded != null) Palette.Calm else reading.accent, label = "arco")
    val excess by animateColorAsState(if (reading.over != null) Palette.Over else Palette.Amber, label = "excesso")
    // O arco termina antes do pé do círculo; a placa ocupa essa abertura.
    val unit = size / 342f
    Box(Modifier.size(size, unit * 322f)) {
        Canvas(Modifier.fillMaxSize()) {
            val scale = this.size.width / 342f
            val stroke = Stroke(16f * scale, cap = StrokeCap.Round)
            val topLeft = Offset(25f * scale, 20f * scale)
            val arc = Size(292f * scale, 292f * scale)
            val center = Offset(171f * scale, 166f * scale)
            drawArc(Palette.Track, 135f, GAUGE_SWEEP, false, topLeft, arc, style = stroke)
            if (!reading.lost && reading.monitor.speedKmh > 0) {
                val speed = sweep(reading.monitor.speedKmh)
                drawArc(color, 135f, speed, false, topLeft, arc, style = stroke)
                reading.exceeded?.let { limit ->
                    val start = sweep(limit)
                    drawArc(excess, 135f + start, speed - start, false, topLeft, arc, style = Stroke(stroke.width))
                    // Só a ponta é redonda: no limite, a cor começa reta, sob o traço.
                    rotate(speed - 135f, center) { drawCircle(excess, 8f * scale, Offset(center.x, topLeft.y)) }
                }
            }
            reading.limit?.let { limit ->
                rotate(sweep(limit) - 135f, center) {
                    drawLine(
                        Palette.Ink, Offset(center.x, 6f * scale), Offset(center.x, 42f * scale),
                        strokeWidth = 5f * scale, cap = StrokeCap.Round,
                    )
                }
            }
        }
        Text(
            reading.speed,
            Modifier.fillMaxWidth().offset(y = unit * 46f),
            fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            fontSize = (unit * 148f).asText(), lineHeight = (unit * 140f).asText(),
        )
        Text(
            stringResource(R.string.kmh),
            Modifier.fillMaxWidth().offset(y = unit * 198f),
            color = Palette.Muted, textAlign = TextAlign.Center,
            fontSize = (unit * 18f).asText(), lineHeight = (unit * 24f).asText(),
        )
        LimitSign(reading, unit * 84f, Modifier.align(Alignment.BottomCenter))
    }
}

private fun sweep(kmh: Int) = kmh.coerceAtMost(GAUGE_MAX_KMH.toInt()) / GAUGE_MAX_KMH * GAUGE_SWEEP

@Composable
private fun LimitSign(reading: Reading, size: Dp, modifier: Modifier = Modifier) {
    val limit = reading.limit
    if (limit == null && !reading.unknownLimit) return
    val description = if (limit == null) stringResource(R.string.map_no_limit) else stringResource(R.string.limit, limit)
    Box(
        modifier.size(size).background(Color.White, CircleShape).border(size * 0.107f, Palette.SignRed, CircleShape)
            .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            limit?.toString() ?: "?",
            color = Color(0xFF141312), fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
            fontSize = (size * if (limit != null && limit >= 100) 0.38f else 0.45f).asText(),
        )
    }
}

/**
 * Com "REDUZA", a ordem e a distância ficam num cartão só. Ele avança sobre a margem da tela,
 * para nada lá dentro encolher nem mudar de lugar quando o vermelho aparece.
 */
@Composable
private fun Headline(reading: Reading, gap: Dp) {
    val card = if (reading.over == null) Modifier else Modifier.drawBehind {
        val margin = 12.dp.toPx()
        drawRoundRect(
            Palette.OverFill, Offset(-margin, 0f), Size(size.width + 2 * margin, size.height), CornerRadius(20.dp.toPx()),
        )
    }.padding(bottom = 16.dp)
    Column(card) {
        Situation(reading)
        NextPoint(reading, Modifier.padding(top = gap))
    }
}

@Composable
private fun Situation(reading: Reading) {
    val over = reading.over
    val text = when {
        over?.speedLimit != null -> stringResource(R.string.reduce_to, over.speedLimit!!)
        reading.lost -> stringResource(reading.lostText)
        reading.unknownLimit -> stringResource(R.string.check_limit)
        reading.lanesText != null && reading.near -> stringResource(R.string.limit_lanes, reading.lanesText).uppercase()
        reading.lanesText != null -> stringResource(R.string.limit_lanes, reading.lanesText)
        reading.withinLimit -> stringResource(R.string.within_limit)
        reading.near -> stringResource(R.string.near)
        reading.limit != null -> stringResource(R.string.limit_ahead, reading.limit)
        reading.next != null -> stringResource(R.string.ahead)
        else -> stringResource(reading.emptyText)
    }
    val (fill, ink) = when {
        over != null -> Palette.OverFill to Color.White
        // Texto colorido, e não fundo: âmbar cheio é cor de botão.
        reading.near -> Palette.Raised to Palette.Amber
        else -> Palette.Raised to Palette.Ink
    }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).background(fill, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (over == null && reading.lost) GpsLostIcon(24.dp, Palette.Amber)
            Text(
                text, color = ink, fontSize = 21.sp, lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            )
        }
    }
}

/** Vem antes dos avisos de problema: em tela pequena, eles empurrariam a distância para fora. */
@Composable
private fun NextPoint(reading: Reading, modifier: Modifier) {
    val next = reading.next ?: return
    Column(modifier.fillMaxWidth()) {
        LabelAndDistance(formatDistance(WIDEST_METERS)) {
            Text(next.point.type.label, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Medium)
            Text(formatDistance(next.distance), style = distanceStyle(), maxLines = 1)
            TypeIcon(next.point.type, 28.dp, Palette.Ink)
        }
        val progress = (1 - next.distance / AlertEngine.VISIBLE_METERS).toFloat().coerceIn(0f, 1f)
        // No cartão vermelho, a barra vermelha sumiria.
        val (accent, track) = if (reading.over != null) Color.White to Palette.OverTrack else reading.accent to Palette.Track
        Box(
            Modifier.fillMaxWidth().padding(top = 4.dp).height(10.dp).clip(CircleShape).background(track)
                .drawBehind {
                    drawRoundRect(
                        accent, size = Size(size.width * progress, size.height), cornerRadius = CornerRadius(size.height / 2),
                    )
                },
        )
    }
}

/**
 * Encolhe o nome quando a maior palavra não cabe ao lado da distância: "Semáforo" partido no meio atrapalha a leitura.
 *
 * O ícone só usa espaço que sobra: fica ao lado do nome se não o quebrar em mais linhas, senão acima dele,
 * e some se nem assim couber. A conta usa a distância mais larga, [widest], para ele não mudar de lugar no caminho.
 */
@Composable
private fun LabelAndDistance(widest: String, content: @Composable () -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = distanceStyle()
    Layout(content, Modifier.fillMaxWidth()) { items, constraints ->
        val width = constraints.maxWidth
        val distance = items[1].measure(Constraints(maxWidth = width))
        val icon = items[2].measure(Constraints())
        val gap = 8.dp.roundToPx()
        val needed = items[0].minIntrinsicWidth(Constraints.Infinity).coerceAtLeast(1)
        val reserved = maxOf(distance.width, measurer.measure(widest, style, maxLines = 1).size.width)
        val least = (width - reserved - gap).coerceAtLeast(1)
        val indent = icon.width + gap
        val beside = least - indent >= needed &&
            items[0].maxIntrinsicHeight(least - indent) == items[0].maxIntrinsicHeight(least)
        val above = !beside && least >= needed && icon.height + items[0].maxIntrinsicHeight(least) <= distance.height

        val left = if (beside) indent else 0
        val free = (width - distance.width - gap - left).coerceAtLeast(1)
        val scale = (free.toFloat() / needed).coerceAtMost(1f)
        val label = items[0].measure(Constraints(maxWidth = maxOf(free, needed)))
        val height = maxOf((label.height * scale).roundToInt(), distance.height)
        val top = if (above) (height - icon.height - label.height) / 2 + icon.height else (height - label.height) / 2
        layout(width, height) {
            label.placeWithLayer(left, top) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            if (beside) icon.place(0, (height - icon.height) / 2)
            if (above) icon.place(0, top - icon.height)
            distance.place(width - distance.width, (height - distance.height) / 2)
        }
    }
}

@Composable
private fun distanceStyle() = LocalTextStyle.current.copy(
    fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 80.dp.asText(), lineHeight = 84.dp.asText(),
)

@Composable
private fun OtherPoints(reading: Reading, count: Int) = Column(
    Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    reading.others.take(count).forEach {
        Row {
            Text(it.point.type.label, Modifier.weight(1f), color = Palette.Muted, fontSize = 20.sp)
            Text(formatDistance(it.distance), color = Palette.Muted, fontSize = 20.sp)
        }
    }
}

/** Some perto de um radar, para não dividir a atenção. */
@Composable
private fun Rain(state: ScreenState, reading: Reading) {
    if (!reading.near && reading.over == null) state.rain?.let { RainLine(it) }
}

@Composable
private fun formatDistance(meters: Double): String {
    val rounded = (meters / 10).roundToInt() * 10
    return if (rounded < 1000) stringResource(R.string.meters, rounded)
    else stringResource(R.string.kilometers, meters / 1000)
}

/**
 * Só para depois de [HOLD_MS] de toque contínuo: um esbarrão não pode deixar o motorista sem alertas.
 * O leitor de tela aciona direto, porque já exige foco e toque duplo.
 *
 * O tempo é contado por quadro, e não por animação, porque o Android pode ter as animações desligadas
 * e aí o botão encheria na hora.
 */
@Composable
private fun HoldToStop(onStop: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val stop by rememberUpdatedState(onStop)
    var progress by remember { mutableFloatStateOf(0f) }
    val description = stringResource(R.string.stop)
    Box(
        modifier.fillMaxWidth().heightIn(min = 60.dp).clip(CircleShape)
            .drawBehind { drawRect(Palette.Outline, size = Size(size.width * progress, size.height)) }
            .border(2.dp, if (progress > 0) Palette.Ink else Palette.Outline, CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val job = scope.launch {
                            val start = withFrameMillis { it }
                            while (progress < 1f) withFrameMillis { progress = ((it - start) / HOLD_MS).coerceIn(0f, 1f) }
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            stop()
                        }
                        tryAwaitRelease()
                        job.cancel()
                        progress = 0f
                    },
                )
            }
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = description
                onClick {
                    stop()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(if (progress > 0) R.string.keep_holding else R.string.hold_to_stop),
            Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        )
    }
}

/** Versão para a janelinha: só velocidade, limite, ponto e distância, em escala com a janela. */
@Composable
fun MiniPanel(monitor: MonitorState) {
    val reading = Reading(monitor)
    BoxWithConstraints(Modifier.fillMaxSize().background(reading.background)) {
        val unit = min(maxHeight / 144f, maxWidth / 256f)
        Column(
            Modifier.fillMaxSize().padding(horizontal = unit * 16f, vertical = unit * 8f),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    reading.speed, color = Palette.Ink, fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold,
                    fontSize = (unit * 74f).asText(), lineHeight = (unit * 76f).asText(),
                )
                // Ao lado do texto, o ícone o quebraria em duas linhas.
                if (reading.lost) GpsLostIcon(unit * 44f, Palette.Amber)
                LimitSign(reading, unit * 58f)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    when {
                        reading.over != null -> stringResource(R.string.over_short)
                        reading.lost -> stringResource(reading.lostText)
                        reading.next != null -> reading.next.point.type.label
                        monitor.volumeLow -> stringResource(R.string.volume_low_short)
                        else -> stringResource(reading.emptyText)
                    },
                    Modifier.weight(1f),
                    color = if (reading.over != null || reading.near) reading.accent else Palette.Ink,
                    fontSize = (unit * 18f).asText(), lineHeight = (unit * 21f).asText(),
                    fontWeight = FontWeight.SemiBold, maxLines = 2,
                )
                reading.next?.let {
                    Text(
                        formatDistance(it.distance), color = Palette.Ink,
                        fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold,
                        fontSize = (unit * 36f).asText(), lineHeight = (unit * 38f).asText(), maxLines = 1,
                    )
                }
            }
        }
    }
}
