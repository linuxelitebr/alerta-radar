package io.github.linuxelitebr.alertaradar

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Cores do painel. O fundo é preto puro para emitir o mínimo de luz à noite. */
object Palette {
    val Black = Color.Black
    val Ink = Color(0xFFF2EDE4)
    val Muted = Color(0xFFBDB5A8)
    val Line = Color(0xFF33302C)
    val Track = Color(0xFF2B2A28)
    val Raised = Color(0xFF22201E)
    val Outline = Color(0xFF5B564E)

    /** Botão apagado, mas ainda legível de relance. */
    val Dimmed = Color(0xFF8A8378)
    val Amber = Color(0xFFFFB020)
    val OnAmber = Color(0xFF1C1300)
    val Calm = Color(0xFFA9A297)
    val Over = Color(0xFFFF5A52)
    val OverFill = Color(0xFFC81E26)
    val OverTrack = Color(0xFF7A0F15)
    val OverBackground = Color(0xFF1F0506)

    /** Só para chuva provável, em todo o app: a cor precisa dizer "chuva" antes da leitura. */
    val Rain = Color(0xFF7CC8FF)
    val SignRed = Color(0xFFD3232B)
}

val Barlow = FontFamily(
    Font(R.font.barlow_400, FontWeight.Normal),
    Font(R.font.barlow_500, FontWeight.Medium),
    Font(R.font.barlow_600, FontWeight.SemiBold),
    Font(R.font.barlow_700, FontWeight.Bold),
)
val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_600, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_700, FontWeight.Bold),
)

/** Sempre escuro, mesmo com o sistema no modo claro: o app é usado à noite ao volante. */
@Composable
fun AlertaRadarTheme(content: @Composable () -> Unit) {
    val body = TextStyle(fontFamily = Barlow, fontSize = 18.sp, lineHeight = 25.sp)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Amber, onPrimary = Palette.OnAmber,
            background = Palette.Black, onBackground = Palette.Ink,
            surface = Palette.Black, onSurface = Palette.Ink, onSurfaceVariant = Palette.Muted,
            surfaceContainer = Palette.Raised, outline = Palette.Outline, outlineVariant = Palette.Line,
            error = Palette.Over, errorContainer = Color(0xFF3A1412), onErrorContainer = Color(0xFFFFDAD6),
        ),
        typography = Typography(
            bodyLarge = body, bodyMedium = body, bodySmall = body.copy(fontSize = 16.sp, lineHeight = 22.sp),
            labelLarge = body.copy(fontWeight = FontWeight.SemiBold),
        ),
        content = content,
    )
}
