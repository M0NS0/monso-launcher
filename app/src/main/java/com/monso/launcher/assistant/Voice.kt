package com.monso.launcher.assistant

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Monso hablando: síntesis de voz del sistema, en español de España, bajando la música mientras habla. */
class Speaker(context: Context) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: Pair<String, (() -> Unit)?>? = null
    private val callbacks = ConcurrentHashMap<String, () -> Unit>()
    /** Lo que tiene en cola por decir (la música sigue bajada hasta que acaba todo). */
    private val active: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val counter = AtomicInteger()
    private val audio = appContext.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()

    @Volatile var speaking = false
        private set

    /**
     * Dice el texto; [onDone] se llama al acabar (no si se para antes). Con [queue], lo dice después de lo
     * que esté diciendo (para ir diciendo una respuesta frase a frase mientras se escribe).
     */
    fun speak(text: String, onDone: (() -> Unit)? = null, queue: Boolean = false) {
        val clean = text.replace(Regex("[*_#`]"), "").trim()
        if (clean.isEmpty()) {
            onDone?.let { main.post(it) }
            return
        }
        val engine = tts
        val waiting = pending
        when {
            engine == null -> {
                pending = clean to onDone
                tts = TextToSpeech(appContext, this)
            }
            ready -> say(engine, clean, onDone, queue)
            queue && waiting != null -> pending = (waiting.first + " " + clean) to (onDone ?: waiting.second)
            else -> pending = clean to onDone
        }
    }

    /** [onDone] cuando acabe todo lo que tiene por decir. */
    fun afterQueue(onDone: () -> Unit) {
        val engine = tts
        val waiting = pending
        when {
            engine != null && ready -> {
                val id = "monso-" + counter.incrementAndGet()
                callbacks[id] = onDone
                active += id
                if (engine.playSilentUtterance(1, TextToSpeech.QUEUE_ADD, id) != TextToSpeech.SUCCESS) finished(id)
            }
            waiting != null -> pending = waiting.first to {
                waiting.second?.invoke()
                onDone()
            }
            else -> main.post(onDone)
        }
    }

    override fun onInit(status: Int) {
        val engine = tts ?: return
        ready = status == TextToSpeech.SUCCESS
        val waiting = pending
        pending = null
        if (!ready) {
            // Sin voz: lo que esperaba se da por dicho (para que la conversación siga) y se vuelve a intentar
            // la próxima vez que haya algo que decir.
            runCatching { engine.shutdown() }
            tts = null
            waiting?.second?.let { main.post(it) }
            return
        }
        engine.setLanguage(Locale.forLanguageTag("es-ES"))
        engine.setAudioAttributes(attributes)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                speaking = true
            }

            override fun onDone(utteranceId: String?) = finished(utteranceId)

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finished(utteranceId)

            override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId)

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                utteranceId?.let {
                    callbacks.remove(it)
                    active.remove(it)
                }
                if (active.isEmpty()) {
                    speaking = false
                    runCatching { audio?.abandonAudioFocusRequest(focus) }
                }
            }
        })
        waiting?.let { say(engine, it.first, it.second) }
    }

    private fun finished(id: String?) {
        id?.let { active.remove(it) }
        if (active.isEmpty()) {
            speaking = false
            runCatching { audio?.abandonAudioFocusRequest(focus) }
        }
        id?.let { callbacks.remove(it) }?.let { main.post(it) }
    }

    private fun say(engine: TextToSpeech, text: String, onDone: (() -> Unit)?, queue: Boolean = false) {
        val id = "monso-" + counter.incrementAndGet()
        // Sin cola, lo que estuviera diciendo se corta (y su aviso de fin ya no llega).
        if (!queue) {
            active.clear()
            callbacks.clear()
        }
        active += id
        if (onDone != null) callbacks[id] = onDone
        runCatching { audio?.requestAudioFocus(focus) }
        val result = engine.speak(text.take(500), if (queue) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH, null, id)
        if (result != TextToSpeech.SUCCESS) finished(id)
    }

    fun stop() {
        callbacks.clear()
        active.clear()
        pending = null
        speaking = false
        runCatching { tts?.stop() }
        runCatching { audio?.abandonAudioFocusRequest(focus) }
    }
}

/**
 * Escucha una frase con el reconocimiento de voz del sistema. Si el móvil reconoce la voz por sí
 * mismo (sin internet), se usa ese; si no, el normal de Google.
 */
class VoiceInput(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    /** El mensaje para enseñar y si ha sido solo silencio (no se ha oído nada o nada claro). */
    private val onFailure: (String, Boolean) -> Unit,
    private val onListening: (Boolean) -> Unit,
    private val onLevel: (Float) -> Unit,
) {
    private var recognizer: SpeechRecognizer? = null

    fun available(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun start() = start(onDevice = !onDeviceBroken && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false))

    private fun start(onDevice: Boolean) {
        stop()
        val r = runCatching {
            if (onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context)
        }.getOrNull()
        if (r == null) {
            onFailure("Este móvil no tiene reconocimiento de voz disponible.", false)
            return
        }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = onListening(true)
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
                // El reconocedor del propio móvil no tiene el español (o falla): se usa el normal.
                if (onDevice && error in ON_DEVICE_UNAVAILABLE) {
                    onDeviceBroken = true
                    release()
                    start(onDevice = false)
                    return
                }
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
                    error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                )
                release()
            }

            override fun onResults(results: Bundle?) {
                onListening(false)
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isNotBlank()) onFinal(text) else onFailure("No te he entendido. Prueba otra vez.", true)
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
            // Que dé la frase por acabada tras un segundo callado (algunos reconocedores esperan bastante más).
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
        recognizer = r
        runCatching { r.startListening(intent) }.onFailure {
            onFailure("No he podido usar el micrófono.", false)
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

    companion object {
        @Volatile
        private var onDeviceBroken = false

        private val ON_DEVICE_UNAVAILABLE = setOf(
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
            SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_CLIENT,
        )
    }
}
