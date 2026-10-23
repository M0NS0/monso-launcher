package com.monso.launcher.assistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Monso hablando: síntesis de voz del sistema, en español de España. */
class Speaker(context: Context) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    fun speak(text: String) {
        val clean = text.replace(Regex("[*_#`]"), "").trim()
        if (clean.isEmpty()) return
        val engine = tts
        when {
            engine == null -> {
                pending = clean
                tts = TextToSpeech(appContext, this)
            }
            ready -> say(engine, clean)
            else -> pending = clean
        }
    }

    override fun onInit(status: Int) {
        val engine = tts ?: return
        ready = status == TextToSpeech.SUCCESS
        if (!ready) return
        engine.setLanguage(Locale.forLanguageTag("es-ES"))
        pending?.let { say(engine, it) }
        pending = null
    }

    private fun say(engine: TextToSpeech, text: String) {
        engine.speak(text.take(500), TextToSpeech.QUEUE_FLUSH, null, "monso-" + System.currentTimeMillis())
    }

    fun stop() {
        runCatching { tts?.stop() }
    }
}

/** Escucha una frase con el reconocimiento de voz del sistema. */
class VoiceInput(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onFailure: (String) -> Unit,
    private val onListening: (Boolean) -> Unit,
    private val onLevel: (Float) -> Unit,
) {
    private var recognizer: SpeechRecognizer? = null

    fun available(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun start() {
        stop()
        val r = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        if (r == null) {
            onFailure("Este móvil no tiene reconocimiento de voz disponible.")
            return
        }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = onListening(true)
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
                onListening(false)
                onFailure(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "No te he entendido. Prueba otra vez."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No he oído nada."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Necesito permiso para usar el micrófono."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Sin conexión para reconocer la voz."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "El micrófono está ocupado."
                        else -> "No he podido escucharte."
                    },
                )
                release()
            }

            override fun onResults(results: Bundle?) {
                onListening(false)
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isNotBlank()) onFinal(text) else onFailure("No te he entendido. Prueba otra vez.")
                release()
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isNotBlank()) onPartial(text)
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        recognizer = r
        runCatching { r.startListening(intent) }.onFailure {
            onFailure("No he podido usar el micrófono.")
            release()
        }
    }

    fun stop() {
        runCatching { recognizer?.stopListening() }
        release()
    }

    private fun release() {
        runCatching { recognizer?.destroy() }
        recognizer = null
        onListening(false)
    }
}
