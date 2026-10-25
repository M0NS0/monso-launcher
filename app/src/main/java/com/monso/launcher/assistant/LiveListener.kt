package com.monso.launcher.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.annotation.RequiresApi
import com.monso.launcher.BuildConfig
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Escucha continua para conversar con Monso como con una persona: el micrófono no se cierra entre frase y
 * frase (sin pitidos ni huecos), se ve lo que entiende mientras hablas y puedes hablarle mientras habla él.
 *
 * Monso graba el micrófono él mismo con cancelación de eco (para no oírse a sí mismo) y se lo pasa al
 * reconocedor de voz del móvil en una sesión «por segmentos» (Android 13+): devuelve cada frase al acabarla
 * sin cerrar la sesión. Si el reconocedor no admite sesiones por segmentos, se encadenan sesiones normales
 * sobre el mismo audio. Si ni eso funciona, avisa con [onFailure] para volver a la escucha por turnos.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class LiveListener(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onSegment: (String) -> Unit,
    private val onLevel: (Float) -> Unit,
    private val onFailure: (String) -> Unit,
    /** Si Monso está hablando (su voz por el altavoz no cuenta para saber si el reconocedor nos oye). */
    private val selfTalking: () -> Boolean = { false },
) {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    private var recorder: AudioRecord? = null
    /** Solo en la prueba de voz del emulador: el «micrófono» son archivos (ver [TestMic]). */
    private var testMic: TestMic? = null
    private val effects = ArrayList<AudioEffect>()
    @Volatile private var sink: OutputStream? = null
    private var source: ParcelFileDescriptor? = null
    private var recognizer: SpeechRecognizer? = null
    private var onDevice = true
    private var session = 0
    private var sessionStartedAt = 0L
    private var ready = false
    private var quickFailures = 0
    /** Cuánta voz clara ha habido desde el último resultado (si sube mucho sin resultados, el reconocedor no nos oye). */
    @Volatile private var loudMs = 0
    /** El nivel más alto oído desde la última comprobación (para el registro). */
    @Volatile private var peakDb = -120.0

    /** Arranca el micrófono y el reconocedor. false si no se puede (sin permiso o micrófono ocupado). */
    fun start(): Boolean {
        if (running) return true
        val fake = openTestMic()
        val r = if (fake == null) openRecorder() ?: return false else null
        recorder = r
        testMic = fake
        running = true
        Thread({ pump(r, fake) }, "monso-escucha").start()
        startSession()
        main.postDelayed(::checkDeaf, DEAF_CHECK_MS)
        return true
    }

    /**
     * Algunos reconocedores no usan el audio que les pasamos y abren el micrófono por su cuenta (y oyen
     * silencio, porque lo tenemos nosotros). Si se habla bastante y no entiende nada, no vale en este móvil.
     */
    private fun checkDeaf() {
        if (!running) return
        val peak = peakDb
        peakDb = -120.0
        if (peak > -50) Log.i(TAG, "Nivel máximo %.0f dB; voz sin entender: %d ms".format(peak, loudMs))
        if (loudMs >= DEAF_LOUD_MS) {
            if (onDevice) {
                Log.i(TAG, "El reconocedor del móvil no oye el audio que le pasamos; pruebo el normal")
                onDevice = false
                loudMs = 0
                startSession()
            } else {
                fail("La escucha continua no funciona en este móvil.")
                return
            }
        }
        main.postDelayed(::checkDeaf, DEAF_CHECK_MS)
    }

    fun stop() {
        if (!running) return
        running = false
        main.removeCallbacksAndMessages(null)
        endSession()
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        effects.forEach { runCatching { it.release() } }
        effects.clear()
        recorder = null
        testMic = null
    }

    /** En la versión de depuración, si la prueba ha preparado la carpeta files/microfono. */
    private fun openTestMic(): TestMic? {
        if (!BuildConfig.DEBUG) return null
        val dir = context.getExternalFilesDir(null)?.let { File(it, "microfono") }?.takeIf { it.isDirectory } ?: return null
        Log.i(TAG, "Micrófono de prueba: ${dir.absolutePath}")
        return TestMic(dir, RATE)
    }

    // ------------------------------------------------------------ micrófono

    @SuppressLint("MissingPermission")
    private fun openRecorder(): AudioRecord? = try {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        // Fuente de llamada: el móvil aplica su cancelación de eco y de ruido (así no se oye a sí mismo hablando).
        val r = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min, RATE))
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            r.release()
            null
        } else {
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(r.audioSessionId)?.let { it.enabled = true; effects += it }
            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(r.audioSessionId)?.let { it.enabled = true; effects += it }
            r.startRecording()
            if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                r.release()
                null
            } else {
                r
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "No se puede abrir el micrófono", e)
        null
    }

    /** Lee el micrófono en trozos de 20 ms y se los pasa al reconocedor que esté escuchando. */
    private fun pump(r: AudioRecord?, fake: TestMic?) {
        val frame = ShortArray(RATE / 50)
        val bytes = ByteArray(frame.size * 2)
        var tick = 0
        var energy = 0.0
        var samples = 0
        while (running) {
            val n = try {
                fake?.read(frame) ?: r?.read(frame, 0, frame.size) ?: -1
            } catch (e: Exception) {
                -1
            }
            if (n < 0) break
            if (n == 0) continue
            for (i in 0 until n) {
                val v = frame[i].toInt()
                bytes[2 * i] = (v and 0xff).toByte()
                bytes[2 * i + 1] = ((v shr 8) and 0xff).toByte()
                energy += v.toDouble() * v
            }
            samples += n
            sink?.let { out ->
                try {
                    out.write(bytes, 0, n * 2)
                } catch (e: IOException) {
                    // Si el reconocedor va atrasado, se pierde este trozo; si la sesión se ha cerrado, se espera a la siguiente.
                    if ((e.cause as? ErrnoException)?.errno != OsConstants.EAGAIN && sink === out) sink = null
                }
            }
            if (++tick % 5 == 0) {
                val rms = sqrt(energy / samples.coerceAtLeast(1))
                val db = 20 * log10(max(rms, 1.0) / 32768.0)
                // Voz clara en el micrófono: sirve para saber si el reconocedor está oyendo lo que le pasamos.
                if (db > LOUD_DB && !selfTalking()) loudMs += 100
                if (db > peakDb) peakDb = db
                val level = ((db + 55) / 40).coerceIn(0.0, 1.0).toFloat()
                main.post { if (running) onLevel(level) }
                energy = 0.0
                samples = 0
            }
        }
        fake?.close()
    }

    // ------------------------------------------------------------ reconocedor

    private fun startSession() {
        if (!running) return
        endSession()
        val id = ++session
        val pipe = try {
            ParcelFileDescriptor.createPipe()
        } catch (e: IOException) {
            fail("No he podido preparar el micrófono.")
            return
        }
        // Que escribir en la tubería no se quede esperando si el reconocedor va lento.
        runCatching { Os.fcntlInt(pipe[1].fileDescriptor, OsConstants.F_SETFL, OsConstants.O_NONBLOCK) }
        source = pipe[0]
        sink = ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
        val local = onDevice && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        val r = runCatching {
            if (local) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context)
        }.getOrNull()
        if (r == null) {
            fail("Este móvil no tiene reconocimiento de voz disponible.")
            return
        }
        recognizer = r
        ready = false
        sessionStartedAt = SystemClock.uptimeMillis()
        Log.i(TAG, "Sesión $id con el reconocedor ${if (local) "del móvil" else "normal"}")
        r.setRecognitionListener(listener(id))
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, local)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RATE)
            .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        try {
            r.startListening(intent)
        } catch (e: Exception) {
            Log.w(TAG, "No arranca la escucha", e)
            failedSession(id)
            return
        }
        // Si en unos segundos no está escuchando, esta sesión no vale: se prueba otra.
        main.postDelayed({ if (id == session && running && !ready) failedSession(id) }, START_TIMEOUT_MS)
    }

    private fun endSession() {
        recognizer?.let { r ->
            runCatching { r.cancel() }
            runCatching { r.destroy() }
        }
        recognizer = null
        runCatching { sink?.close() }
        sink = null
        runCatching { source?.close() }
        source = null
    }

    /** Se acabó bien (o sin oír nada): otra sesión enseguida, sobre el mismo micrófono. */
    private fun nextSession(id: Int, delayMs: Long = 0) {
        if (id != session) return
        main.postDelayed({ if (id == session && running) startSession() }, delayMs)
    }

    /** No ha llegado a funcionar: tras varias seguidas, se prueba el reconocedor de internet y, si tampoco, se avisa. */
    private fun failedSession(id: Int) {
        if (id != session || !running) return
        val quick = SystemClock.uptimeMillis() - sessionStartedAt < QUICK_MS
        quickFailures = if (quick) quickFailures + 1 else 1
        if (quickFailures >= 3) {
            if (onDevice) {
                Log.i(TAG, "El reconocedor del móvil no escucha seguido; pruebo el normal")
                onDevice = false
                quickFailures = 0
            } else {
                fail("La escucha continua no funciona en este móvil.")
                return
            }
        }
        endSession()
        nextSession(id, 400)
    }

    private fun fail(message: String) {
        if (!running) return
        stop()
        onFailure(message)
    }

    private fun listener(id: Int) = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (id == session) ready = true
            Log.i(TAG, "Escuchando (sesión $id)")
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            if (id != session) return
            ready = true
            text(partialResults)?.let {
                loudMs = 0
                onPartial(it)
            }
        }

        override fun onSegmentResults(segmentResults: Bundle) {
            if (id != session) return
            ready = true
            quickFailures = 0
            text(segmentResults)?.let {
                loudMs = 0
                Log.i(TAG, "Frase oída (${it.length} letras, sesión $id)")
                onSegment(it)
            }
        }

        override fun onEndOfSegmentedSession() {
            nextSession(id)
        }

        /** El reconocedor no hace sesiones por segmentos: da una frase y termina. Se abre otra sesión. */
        override fun onResults(results: Bundle?) {
            if (id != session) return
            quickFailures = 0
            text(results)?.let {
                loudMs = 0
                Log.i(TAG, "Frase oída al cerrar la sesión (${it.length} letras, sesión $id)")
                onSegment(it)
            }
            nextSession(id)
        }

        override fun onError(error: Int) {
            if (id != session || !running) return
            Log.i(TAG, "Error de reconocimiento $error (en el móvil: $onDevice)")
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> nextSession(id)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail("Necesito permiso para usar el micrófono.")
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> nextSession(id, 600)
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                SpeechRecognizer.ERROR_SERVER_DISCONNECTED, SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT,
                -> {
                    if (onDevice) {
                        onDevice = false
                        endSession()
                        nextSession(id, 200)
                    } else {
                        failedSession(id)
                    }
                }
                else -> failedSession(id)
            }
        }
    }

    private fun text(bundle: Bundle?): String? =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    companion object {
        private const val TAG = "MonsoEscucha"
        private const val RATE = 16_000
        private const val START_TIMEOUT_MS = 5_000L
        private const val QUICK_MS = 4_000L
        private const val LOUD_DB = -35.0
        private const val DEAF_CHECK_MS = 2_000L
        private const val DEAF_LOUD_MS = 5_000

        /** La escucha continua necesita Android 13 o más nuevo. */
        val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    }
}
