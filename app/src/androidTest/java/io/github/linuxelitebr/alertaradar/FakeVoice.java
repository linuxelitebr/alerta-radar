package io.github.linuxelitebr.alertaradar;

import android.media.AudioFormat;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.tts.SynthesisCallback;
import android.speech.tts.SynthesisRequest;
import android.speech.tts.TextToSpeech;
import android.speech.tts.TextToSpeechService;
import android.util.Log;

/**
 * Registra cada fala no log e toca silêncio. Em Java porque roda em outro processo, sem a biblioteca do Kotlin.
 * A configuração global MODE simula as falhas: ausente (sem português), travada (aceita a fala e nunca começa).
 */
public class FakeVoice extends TextToSpeechService {
    static final String MODE = "voz_de_teste";
    static final String TAG = "VozDeTeste";
    private volatile boolean stopped;

    private boolean is(String mode) {
        return mode.equals(Settings.Global.getString(getContentResolver(), MODE));
    }

    @Override
    protected int onIsLanguageAvailable(String language, String country, String variant) {
        if (is("ausente") || !"por".equals(language)) return TextToSpeech.LANG_NOT_SUPPORTED;
        return "BRA".equals(country) ? TextToSpeech.LANG_COUNTRY_AVAILABLE : TextToSpeech.LANG_AVAILABLE;
    }

    @Override
    protected String[] onGetLanguage() {
        return new String[] {"por", "BRA", ""};
    }

    @Override
    protected int onLoadLanguage(String language, String country, String variant) {
        return onIsLanguageAvailable(language, country, variant);
    }

    @Override
    protected void onStop() {
        stopped = true;
    }

    @Override
    protected void onSynthesizeText(SynthesisRequest request, SynthesisCallback callback) {
        stopped = false;
        // Travada, não destrava sozinha: só uma conexão nova resolve.
        boolean stuck = is("travada");
        while (stuck && !stopped) SystemClock.sleep(100);
        if (stopped) return;
        Log.i(TAG, request.getCharSequenceText().toString());
        callback.start(16_000, AudioFormat.ENCODING_PCM_16BIT, 1);
        callback.audioAvailable(new byte[3_200], 0, 3_200);
        callback.done();
    }
}
