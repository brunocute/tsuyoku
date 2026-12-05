package com.tsuyoku.exercise

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale

/**
 * Speaks rep counts with the system text-to-speech engine, preferring a voice that is
 * installed on the device so nothing is sent over the network.
 */
class RepSpeaker(context: Context) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(context.applicationContext, this)

    @Volatile
    private var ready = false

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Log.w(TAG, "TextToSpeech init failed: $status")
            return
        }
        val locale = Locale.getDefault()
        val result = tts.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.US)
        }
        offlineVoiceFor(tts.voice?.locale ?: locale)?.let { tts.voice = it }
        ready = true
    }

    /** Speaks [text], interrupting anything still being said so counts stay in sync with reps. */
    fun speak(text: String) {
        if (ready) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "rep-$text")
    }

    /** Stops anything being said right now (muting mid-sentence). */
    fun stop() { if (ready) tts.stop() }

    fun shutdown() {
        ready = false
        tts.stop()
        tts.shutdown()
    }

    private fun offlineVoiceFor(locale: Locale): Voice? = runCatching {
        tts.voices.orEmpty()
            .filter { voice ->
                voice.locale.language == locale.language &&
                    !voice.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty()
            }
            .sortedWith(
                compareByDescending<Voice> { it.locale.country == locale.country }
                    .thenByDescending { it.quality }
            )
            .firstOrNull()
    }.getOrNull()

    private companion object {
        const val TAG = "RepSpeaker"
    }
}
