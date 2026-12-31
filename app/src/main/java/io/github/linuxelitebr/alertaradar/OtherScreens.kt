package io.github.linuxelitebr.alertaradar

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_BLUETOOTH_SETTINGS
import android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS
import android.speech.tts.TextToSpeech
import androidx.core.net.toUri
import io.github.linuxelitebr.alertaradar.core.AlertPoint

/** Tudo o que tira o usuário do app: configurações, navegador, mapa e clima. */
class OtherScreens(private val activity: Activity, private val onFailure: () -> Unit) {
    /** Sair por vontade própria não deve abrir a janelinha. Volta a false quando o app reaparece. */
    var opening = false

    fun open(action: () -> Unit) {
        if (!tryToOpen(action)) onFailure()
    }

    private fun open(intent: Intent) = open { activity.startActivity(intent) }

    private fun tryToOpen(action: () -> Unit): Boolean {
        opening = true
        try {
            action()
            return true
        } catch (_: ActivityNotFoundException) {
            // Nenhum app atende ao pedido.
        } catch (_: SecurityException) {
            // Há um app, mas fechado para os outros.
        }
        opening = false
        return false
    }

    fun url(id: Int) = open(Intent(Intent.ACTION_VIEW, activity.getString(id).toUri()))

    fun appSettings() =
        open(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))

    fun locationSettings() = open(Intent(ACTION_LOCATION_SOURCE_SETTINGS))

    fun bluetoothSettings() = open(Intent(ACTION_BLUETOOTH_SETTINGS))

    fun installVoice() = open(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))

    fun map(point: AlertPoint) {
        val place = "${point.latitude},${point.longitude}"
        open(Intent(Intent.ACTION_VIEW, "geo:$place?q=$place".toUri()))
    }

    /**
     * O app de clima do aparelho, a tela de clima do Google ou, se nenhum abrir, uma busca na web.
     * Sem a posição no endereço: quem abrir decide se informa onde está.
     */
    fun weather() {
        val opened = weatherApps().any { tryToOpen { activity.startActivity(it) } }
        if (!opened) url(R.string.url_weather)
    }

    private fun weatherApps() = buildList {
        // Poucos apps de clima se declaram assim.
        if (Build.VERSION.SDK_INT >= 33) {
            add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_WEATHER))
        }
        // A tela do atalho de clima do Google. Não é documentada: pode sumir ou ser fechada numa atualização.
        add(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(GOOGLE_APP, GOOGLE_WEATHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private companion object {
        const val GOOGLE_APP = "com.google.android.googlequicksearchbox"
        const val GOOGLE_WEATHER = "com.google.android.apps.search.weather.WeatherExportedActivity"
    }
}
