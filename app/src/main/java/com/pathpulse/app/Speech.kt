package com.pathpulse.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Speaks replies aloud with the phone's text-to-speech engine. */
class Speaker(
    context: Context,
    private val onStart: () -> Unit,
    private val onDone: () -> Unit,
) : TextToSpeech.OnInitListener {

    private val main = Handler(Looper.getMainLooper())
    private var counter = 0
    private var waiting: Triple<String, Float, Float>? = null
    private val tts = TextToSpeech(context, this)

    /** True once the engine is ready. False while starting, or if no engine is installed. */
    var ready = false
        private set
    var failed = false
        private set

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            failed = true
            waiting = null
            main.post(onDone)
            return
        }
        val result = tts.setLanguage(Locale.UK)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.US)
        }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { main.post(onStart) }
            override fun onDone(utteranceId: String?) { main.post(onDone) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { main.post(onDone) }
        })
        ready = true
        waiting?.let { speak(it.first, it.second, it.third) }
        waiting = null
    }

    fun speak(text: String, volume: Float, rate: Float) {
        if (failed) {
            main.post(onDone)
            return
        }
        if (!ready) {
            waiting = Triple(text, volume, rate)
            return
        }
        tts.setSpeechRate(rate)
        val params = Bundle()
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume)
        counter++
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "pp-$counter")
    }

    fun stop() {
        if (ready) tts.stop()
    }

    fun shutdown() {
        tts.shutdown()
    }
}

/** Listens for one spoken command with the phone's speech recogniser. Nothing is recorded or stored. */
class Listener(
    private val context: Context,
    private val onResult: (String) -> Unit,
    private val onError: (Int) -> Unit,
) {
    private var recognizer: SpeechRecognizer? = null

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(preferOffline: Boolean) {
        stop()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onError(error: Int) {
                stop()
                onError.invoke(error)
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                stop()
                if (text.isNullOrBlank()) onError.invoke(SpeechRecognizer.ERROR_NO_MATCH) else onResult(text)
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        r.startListening(intent)
    }

    fun stop() {
        recognizer?.let {
            it.cancel()
            it.destroy()
        }
        recognizer = null
    }
}
