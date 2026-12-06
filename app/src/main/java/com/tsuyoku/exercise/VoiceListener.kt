package com.tsuyoku.exercise

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * NEXT2 8: the phone's on-device speech recogniser, used only on break screens and only when
 * voice commands are on. Never the network: where the phone has no on-device recogniser,
 * [available] is false and the screen says so.
 */
class VoiceListener(private val context: Context, private val onHeard: (String) -> Unit, private val onState: (Boolean) -> Unit) {
    private var rec: SpeechRecognizer? = null
    private var active = false

    fun start() {
        if (active || !available(context)) return
        val r = if (Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else return
        active = true
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = onState(true)
            override fun onResults(results: Bundle?) {
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onHeard)
                again()
            }
            override fun onError(error: Int) = again()
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        listen()
    }

    private fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        runCatching { rec?.startListening(i) }.onFailure { stop() }
    }

    private fun again() { if (active) { onState(false); listen() } }

    fun stop() {
        active = false
        onState(false)
        runCatching { rec?.cancel(); rec?.destroy() }
        rec = null
    }

    companion object {
        fun available(context: Context): Boolean =
            Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    }
}
