package io.github.linuxelitebr.alertaradar.map

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import io.github.linuxelitebr.alertaradar.core.map.CellKey
import io.github.linuxelitebr.alertaradar.core.map.MapFrame
import io.github.linuxelitebr.alertaradar.core.map.MapSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Lê em segundo plano as células à vista e guarda as últimas. Tudo fora de [read] roda na thread da tela.
 * O que está à vista nunca é descartado: senão uma tela cheia ficaria lendo e jogando fora sem parar.
 */
class MapTiles(private val maps: MapSet) {
    /** Muda a cada célula lida. Quem desenha lê este valor para se redesenhar. */
    var version by mutableIntStateOf(0)
        private set

    private val ready = LinkedHashMap<CellKey, CellArt?>(64, 0.75f, true)
    private var wanted = emptyList<CellKey>()
    private var complete = emptyList<CellArt>()
    private val changed = Channel<Unit>(Channel.CONFLATED)

    /** As células à vista que já foram lidas. Enquanto falta alguma, vêm antes as da última tela completa. */
    fun visible(frame: MapFrame, stations: Boolean): List<CellArt> {
        wanted = maps.visible(frame, stations)
        val arts = wanted.mapNotNull { ready[it] }
        if (wanted.all(ready::containsKey)) {
            complete = arts
            return arts
        }
        changed.trySend(Unit)
        return complete + arts.filterNot(complete::contains)
    }

    /** Roda enquanto o mapa está na tela. */
    suspend fun load() {
        for (ignored in changed) {
            var drawn = SystemClock.uptimeMillis()
            while (true) {
                // Relê a lista a cada vez: o que já saiu da tela não precisa mais ser lido.
                val next = wanted.firstOrNull { it !in ready } ?: break
                ready[next] = withContext(Dispatchers.IO) { read(next) }
                discard()
                // Redesenhar a cada célula custaria mais que ler todas, num aparelho lento.
                if (SystemClock.uptimeMillis() - drawn < REDRAW_MS) continue
                version++
                drawn = SystemClock.uptimeMillis()
            }
            version++
        }
    }

    /** Um trecho que não abre fica em branco. Também falha assim se a página fechar o mapa no meio da leitura. */
    private fun read(key: CellKey): CellArt? = try {
        maps.read(key)?.let(::CellArt)
    } catch (e: IOException) {
        Log.w("AlertaRadar", "Trecho do mapa ilegível", e)
        null
    }

    private fun discard() {
        var weight = ready.values.sumOf { it?.weight ?: 0 }
        val entries = ready.entries.iterator()
        while (weight > MAX_WEIGHT && entries.hasNext()) {
            val (key, art) = entries.next()
            if (key in wanted) continue
            weight -= art?.weight ?: 0
            entries.remove()
        }
    }

    private companion object {
        /** Em pontos, cada um com uns 9 bytes no traço e mais 12 nos nomes. */
        const val MAX_WEIGHT = 250_000
        const val REDRAW_MS = 150L
    }
}
