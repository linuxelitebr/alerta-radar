package io.github.linuxelitebr.alertaradar.rain

import android.util.Log
import io.github.linuxelitebr.alertaradar.core.rain.Place
import io.github.linuxelitebr.alertaradar.core.rain.RainAnswer
import io.github.linuxelitebr.alertaradar.core.rain.RainHour
import io.github.linuxelitebr.alertaradar.core.rain.RainSeries
import io.github.linuxelitebr.alertaradar.core.rain.RainSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Previsão do Open-Meteo (CC BY 4.0), grátis só para uso não comercial. [server] muda apenas nos testes.
 * Um pedido só leva todos os lugares.
 */
class OpenMeteo(private val server: String = "https://api.open-meteo.com") : RainSource {
    override suspend fun ask(places: List<Place>): RainAnswer = withContext(Dispatchers.IO) {
        try {
            read(places, MODELS)
        } catch (e: IOException) {
            // Sem o endereço, que leva a posição: o registro do Android não é lugar para ela.
            Log.w(TAG, "Previsão de chuva sem resposta: ${e.javaClass.simpleName}")
            RainAnswer.NoAnswer
        } catch (e: JSONException) {
            Log.w(TAG, "Previsão de chuva ilegível: ${e.javaClass.simpleName}")
            RainAnswer.NoAnswer
        } catch (e: RuntimeException) {
            // Alguns aparelhos lançam SecurityException com a internet do app bloqueada. Os alertas não podem cair por isso.
            Log.w(TAG, "Previsão de chuva falhou: ${e.javaClass.simpleName}")
            RainAnswer.NoAnswer
        }
    }

    private fun read(places: List<Place>, models: String?): RainAnswer {
        val connection = URL(server + path(places, models)).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            // O padrão do Android informaria o modelo do aparelho.
            connection.setRequestProperty("User-Agent", "AlertaRadar")
            val code = connection.responseCode
            // Um centro mudou de nome ou saiu do serviço: a previsão padrão ainda serve.
            if (code == HttpURLConnection.HTTP_BAD_REQUEST && models != null) return read(places, null)
            if (code in 400..499) {
                Log.w(TAG, "Previsão de chuva recusada: HTTP $code")
                return RainAnswer.Refused
            }
            if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
            val series = parse(connection.inputStream.use { read(it) }.decodeToString())
            return if (series.size == places.size) RainAnswer.Forecast(series) else RainAnswer.NoAnswer
        } finally {
            connection.disconnect()
        }
    }

    /** A resposta tem poucos KB. Outra coisa no lugar dela não pode encher a memória. */
    private fun read(stream: InputStream): ByteArray {
        val content = ByteArrayOutputStream()
        val block = ByteArray(8 * 1024)
        while (true) {
            val size = stream.read(block)
            if (size < 0) return content.toByteArray()
            content.write(block, 0, size)
            if (content.size() > MAX_BYTES) throw IOException("Resposta grande demais")
        }
    }

    companion object {
        private const val TAG = "AlertaRadar"
        private const val TIMEOUT_MS = 10_000
        private const val MAX_BYTES = 256 * 1024
        private const val HOUR_MS = 3_600_000L
        private const val CHANCE = "precipitation_probability"

        /** Estados Unidos, Alemanha e Europa: três centros diferentes, todos com previsão para o Brasil. */
        private const val MODELS = "ncep_gfs_seamless,dwd_icon_seamless,ecmwf_ifs"

        /** Duas casas dão cerca de 1 km. Mais precisão não mudaria a resposta. */
        internal fun path(places: List<Place>, models: String? = MODELS): String {
            fun list(value: (Place) -> Double) = places.joinToString(",") { "%.2f".format(Locale.US, value(it)) }
            return "/v1/forecast?latitude=${list { it.latitude }}&longitude=${list { it.longitude }}" +
                "&hourly=$CHANCE&forecast_hours=13&timeformat=unixtime" + models?.let { "&models=$it" }.orEmpty()
        }

        /** Com um lugar só vem um objeto; com vários, uma lista deles. */
        internal fun parse(json: String): List<RainSeries> = when (val root = JSONTokener(json).nextValue()) {
            is JSONObject -> listOf(series(root))
            is JSONArray -> List(root.length()) { series(root.getJSONObject(it)) }
            else -> throw JSONException("Resposta inesperada")
        }

        private fun series(place: JSONObject): RainSeries {
            val hourly = place.getJSONObject("hourly")
            val times = hourly.getJSONArray("time")
            // Com vários centros, há uma lista para cada um, com o nome dele no fim da chave.
            val models = hourly.keys().asSequence().filter { it.startsWith(CHANCE) }.map(hourly::getJSONArray).toList()
            return RainSeries(
                List(times.length()) { hour ->
                    // O valor das 15h é a chance entre 14h e 15h.
                    RainHour(times.getLong(hour) * 1_000 - HOUR_MS, models.filterNot { it.isNull(hour) }.map { it.getInt(hour) })
                },
            )
        }
    }
}
