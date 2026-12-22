package com.example.freestride.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.appcompat.app.AppCompatDelegate
import java.util.Locale

class AudioCueManager(private val context: Context) {

    private var tts: TextToSpeech? = null
    private var ready = false
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(
        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
    )
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        .build()

    fun initialize() {
        if (tts != null) return
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    applyCurrentLocale()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit
                        override fun onDone(utteranceId: String?) {
                            audioManager?.abandonAudioFocusRequest(focusRequest)
                        }
                        @Suppress("OVERRIDE_DEPRECATION")
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            audioManager?.abandonAudioFocusRequest(focusRequest)
                        }
                        override fun onError(utteranceId: String?, errorCode: Int) {
                            audioManager?.abandonAudioFocusRequest(focusRequest)
                        }
                    })
                    ready = true
                }
            }
        }
    }

    fun applyCurrentLocale() {
        val engine = tts ?: return
        val appLocales = AppCompatDelegate.getApplicationLocales()
        val desiredLocale = if (!appLocales.isEmpty) {
            appLocales[0] ?: Locale.getDefault()
        } else {
            Locale.getDefault()
        }
        val result = runCatching { engine.setLanguage(desiredLocale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            runCatching { engine.setLanguage(Locale.ENGLISH) }
        }
    }

    fun speak(message: String) {
        if (!ready || message.isBlank()) return
        runCatching {
            applyCurrentLocale()
            audioManager?.requestAudioFocus(focusRequest)
            tts?.speak(
                message,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "freestride_cue_${System.currentTimeMillis()}"
            )
        }
    }

    fun shutdown() {
        runCatching {
            audioManager?.abandonAudioFocusRequest(focusRequest)
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        ready = false
    }
}
