package com.monso.launcher.voice

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.monso.launcher.MonsoApp
import com.monso.launcher.R
import com.monso.launcher.agent.MonsoAccessibility
import com.monso.launcher.assist.AssistActivity
import com.monso.launcher.wellbeing.Notifier
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Escucha «Oye Monso» con un reconocedor de voz que funciona dentro del móvil (Vosk).
 * Para no gastar, solo reconoce cuando hay sonido, y deja el micrófono libre con la pantalla
 * apagada, durante las llamadas y mientras Monso ya está abierto.
 */
class WakeWordService : Service() {
    private val graph get() = (application as MonsoApp).graph
    private val wake get() = graph.wake

    @Volatile private var active = true
    @Volatile private var screenOn = true
    private var worker: Thread? = null
    /** Despierta al hilo de escucha cuando cambia algo (pantalla, ajustes, parar). */
    private val wakeup = Semaphore(0)
    private var receiver: BroadcastReceiver? = null
    private var cooldownUntil = 0L
    private var awaitingUiSince = 0L
    private var slowCheckAt = 0L
    private var slowReason: String? = null
    private val audio by lazy { getSystemService(AudioManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        screenOn = getSystemService(PowerManager::class.java)?.isInteractive ?: true
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                screenOn = intent.action != Intent.ACTION_SCREEN_OFF
                poke()
            }
        }
        receiver = r
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(this, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TURN_OFF) {
            graph.config.update { it.copy(ai = it.ai.copy(wakeWord = false)) }
            stopSelf()
            return START_NOT_STICKY
        }
        if (!wake.wanted()) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Android solo deja usar el micrófono en segundo plano a un servicio en primer plano
        // que arranca mientras Monso está a la vista. Si no se puede, se espera a la próxima vez.
        val promoted = runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        }.isSuccess
        if (!promoted) {
            wake.statusState.value = WakeStatus.Waiting
            stopSelf()
            return START_NOT_STICKY
        }
        if (worker?.isAlive != true) {
            active = true
            worker = Thread(::listen, "monso-oye").apply {
                priority = Thread.NORM_PRIORITY - 1
                start()
            }
        } else {
            poke()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        active = false
        poke()
        receiver?.let { runCatching { unregisterReceiver(it) } }
        receiver = null
        running = false
        // Si se ha parado por un error, se deja el mensaje para verlo en los ajustes.
        if (wake.statusState.value !is WakeStatus.Failed) wake.statusState.value = WakeStatus.Off
        super.onDestroy()
    }

    private fun poke() = wakeup.release()

    private fun pause(millis: Long) {
        if (active) wakeup.tryAcquire(millis, TimeUnit.MILLISECONDS)
    }

    private fun listen() {
        wake.statusState.value = WakeStatus.Loading
        val model = try {
            runCatching { LibVosk.setLogLevel(LogLevel.WARNINGS) }
            Model(wake.model.dir.absolutePath)
        } catch (t: Throwable) {
            fail("No se ha podido cargar el modelo de voz. Bórralo y descárgalo otra vez.")
            return
        }
        val recognizer = try {
            Recognizer(model, RATE.toFloat()).apply {
                setWords(true)
                setMaxAlternatives(ALTERNATIVES)
            }
        } catch (t: Throwable) {
            runCatching { model.close() }
            fail("El reconocedor de voz no ha arrancado.")
            return
        }
        val chunk = ShortArray(RATE / 10)
        val utterances = Utterances()
        var fed = 0
        var callSeen = false
        var recorder: AudioRecord? = null
        var shown: WakeStatus? = null
        fun show(s: WakeStatus) {
            if (s != shown) {
                shown = s
                wake.statusState.value = s
            }
        }
        try {
            while (active) {
                val reason = pauseReason()
                if (reason != null) {
                    if (recorder != null) {
                        release(recorder)
                        recorder = null
                        utterances.reset()
                        recognizer.reset()
                        fed = 0
                        callSeen = false
                    }
                    show(WakeStatus.Paused(reason))
                    pause(1500)
                    continue
                }
                if (recorder == null) {
                    recorder = openRecorder()
                    utterances.reset()
                    recognizer.reset()
                    fed = 0
                    callSeen = false
                    if (recorder == null) {
                        show(WakeStatus.Paused("El micrófono está ocupado"))
                        pause(3000)
                        continue
                    }
                }
                show(WakeStatus.Listening)
                val n = recorder.read(chunk, 0, chunk.size)
                if (n <= 0) {
                    release(recorder)
                    recorder = null
                    pause(300)
                    continue
                }
                val triggered = when (val step = utterances.push(chunk, n)) {
                    Utterances.Step.Silence -> false
                    is Utterances.Step.Speech -> {
                        var hit = false
                        for (c in step.chunks) {
                            // Si en los primeros segundos no ha sonado nada parecido a la frase,
                            // el resto de esa charla (o de la tele) no se reconoce: ahorra batería.
                            if (fed >= MAX_CHUNKS_WITHOUT_CALL && !callSeen) break
                            fed++
                            if (recognizer.acceptWaveForm(c, c.size)) {
                                if (heard(recognizer.result)) {
                                    hit = true
                                    break
                                }
                            } else if (fed % 3 == 0 && !callSeen) {
                                callSeen = WakePhrase.mayStart(recognizer.partialResult)
                            }
                        }
                        hit
                    }
                    is Utterances.Step.End -> {
                        if (fed < MAX_CHUNKS_WITHOUT_CALL || callSeen) step.chunks.forEach { c -> recognizer.acceptWaveForm(c, c.size) }
                        val final = heard(recognizer.finalResult)
                        recognizer.reset()
                        fed = 0
                        callSeen = false
                        final
                    }
                }
                if (triggered) {
                    // Micrófono libre enseguida para que el asistente pueda escucharte.
                    release(recorder)
                    recorder = null
                    utterances.reset()
                    recognizer.reset()
                    fed = 0
                    callSeen = false
                }
            }
        } catch (t: Throwable) {
            fail("La escucha se ha detenido: ${t.message ?: t.javaClass.simpleName}")
        } finally {
            release(recorder)
            runCatching { recognizer.close() }
            runCatching { model.close() }
        }
    }

    /** null si se puede escuchar; si no, el motivo para enseñarlo en los ajustes. */
    private fun pauseReason(): String? {
        val ai = graph.config.current.ai
        if (!screenOn && !ai.wakeScreenOff) return "Pantalla apagada"
        // En plena conversación el micrófono es de Monso.
        if (graph.talk.busy) return "Hablando con Monso"
        if (wake.assistantVisible()) {
            awaitingUiSince = 0L
            return "Monso está abierto"
        }
        if (awaitingUiSince > 0L) {
            if (SystemClock.elapsedRealtime() - awaitingUiSince < 6_000L) return "Monso está abierto"
            awaitingUiSince = 0L
        }
        // Lo que pregunta al sistema se comprueba como mucho una vez por segundo.
        val now = SystemClock.elapsedRealtime()
        if (now - slowCheckAt > 1_000L) {
            slowCheckAt = now
            val mode = audio?.mode ?: AudioManager.MODE_NORMAL
            slowReason = when {
                mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE -> "Llamada en curso"
                !wake.micGranted() -> "Falta el permiso del micrófono"
                else -> null
            }
        }
        return slowReason
    }

    private fun heard(json: String): Boolean {
        val options = WakePhrase.parseAll(json).filter { it.words.isNotEmpty() }
        val best = options.firstOrNull() ?: return false
        // Enseñándole la frase: se guarda la muestra y no se abre nada.
        if (wake.onUtterance(best.text)) return false
        val learned = graph.config.current.ai.wakeLearned
        val match = options.firstNotNullOfOrNull { WakePhrase.find(it, learned) } ?: return false
        val now = SystemClock.elapsedRealtime()
        if (now < cooldownUntil) return false
        cooldownUntil = now + 4_000L
        awaitingUiSince = now
        // «Oye Monso, pon una alarma…» dicho de corrido: la orden va directa al asistente,
        // pero solo si la frase se ha oído con claridad.
        val command = match.command.trim()
        val usable = match.strong && (command.split(' ').count { it.length > 1 } >= 2 || command.length >= 6)
        openAssistant(if (usable) command else null)
        return true
    }

    private fun openAssistant(command: String?) {
        runCatching {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
                ?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
        }
        // Encima de otra app y con el móvil desbloqueado, la conversación empieza en una burbuja,
        // sin tapar lo que estás usando (este servicio mantiene el micrófono disponible).
        if (bubbleAllowed()) {
            if (command != null) graph.talk.ask(command) else graph.talk.listen()
            return
        }
        val intent = Intent(this, AssistActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(AssistActivity.EXTRA_VOICE, command == null)
            .putExtra(AssistActivity.EXTRA_WAKE, true)
        wake.offerCommand(command)
        // Abrir una pantalla desde segundo plano solo se permite con el servicio de accesibilidad
        // activo o con permiso para mostrarse encima; si no, queda el aviso para tocarlo.
        val canOpen = MonsoAccessibility.running.value || Settings.canDrawOverlays(this)
        runCatching { startActivity(intent) }
        if (!canOpen && Notifier.canPost(this)) {
            Notifier.ensureChannels(this)
            val tap = PendingIntent.getActivity(this, 3, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(this, Notifier.VOICE)
                .setSmallIcon(R.drawable.ic_stat_monso)
                .setContentTitle("Te he oído")
                .setContentText("Toca para hablar con Monso")
                .setContentIntent(tap)
                .setAutoCancel(true)
                .setTimeoutAfter(15_000L)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setColor(0xFFE9C857.toInt())
                .build()
            runCatching { NotificationManagerCompat.from(this).notify(TAP_NOTIFICATION_ID, n) }
        }
    }

    private fun bubbleAllowed(): Boolean {
        if (!graph.config.current.ai.wakeBubble || !MonsoAccessibility.running.value || !screenOn) return false
        if (getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return false
        val front = MonsoAccessibility.foreground.value ?: return false
        // En la pantalla de inicio de Monso se abre Monso entero.
        return front != packageName
    }

    @SuppressLint("MissingPermission")
    private fun openRecorder(): AudioRecord? = try {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            max(min, RATE * 2),
        )
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            r.release()
            null
        } else {
            r.startRecording()
            if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                r.release()
                null
            } else {
                r
            }
        }
    } catch (e: Exception) {
        null
    }

    private fun release(recorder: AudioRecord?) {
        if (recorder == null) return
        runCatching { recorder.stop() }
        runCatching { recorder.release() }
    }

    private fun fail(message: String) {
        wake.statusState.value = WakeStatus.Failed(message)
        active = false
        stopSelf()
    }

    private fun notification(): Notification {
        Notifier.ensureChannels(this)
        val talk = PendingIntent.getActivity(
            this,
            1,
            Intent(this, AssistActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(AssistActivity.EXTRA_VOICE, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val off = PendingIntent.getService(
            this,
            2,
            Intent(this, WakeWordService::class.java).setAction(ACTION_TURN_OFF),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, Notifier.LISTEN)
            .setSmallIcon(R.drawable.ic_stat_monso)
            .setContentTitle("Monso te escucha")
            .setContentText("Di «Oye Monso». El audio no sale del móvil.")
            .setContentIntent(talk)
            .addAction(0, "Apagar", off)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setColor(0xFFE9C857.toInt())
            .build()
    }

    companion object {
        const val RATE = 16_000
        const val ACTION_TURN_OFF = "com.monso.launcher.voice.APAGAR"
        /** 2,5 s de sonido sin nada parecido a «oye» y se deja de reconocer hasta el siguiente silencio. */
        private const val MAX_CHUNKS_WITHOUT_CALL = 25
        /** Lecturas que se miran de cada frase (ver tools/voz/evaluar.py). */
        private const val ALTERNATIVES = 5
        private const val NOTIFICATION_ID = 7400
        private const val TAP_NOTIFICATION_ID = 7401

        @Volatile
        var running = false
            private set
    }
}

/**
 * La frase y cómo se decide que la has dicho. «Monso» no está en el vocabulario del modelo,
 * así que el reconocedor lo escribe de muchas formas («manso», «monzón», «mons o»…): se compara
 * cómo suena, no cómo se escribe. Ajustado con tools/voz/evaluar.py; si cambia, cambiar los dos.
 */
internal object WakePhrase {
    /** Lo que suena como «oye». */
    private val CALL = Regex("o[yl]?e|oy")

    /**
     * Cómo escribe el reconocedor «Monso» (ya en sonido, con hasta dos palabras pegadas:
     * «mons o» → «monso»). «mozo» no está: sale a veces, pero «oye, mozo» se dice de verdad.
     */
    private val NAME = Regex("monso|monson|manso|mansos|mons|monsa|monto|marso|monja")

    /**
     * Lecturas que casi solo salen al decir «Monso» («monzón», «mons o»…). Con las que son
     * palabras corrientes («manso», «mozo») se abre Monso, pero no se hace la orden que venga
     * detrás sin volver a oírla: así una falsa alarma nunca llama ni escribe a nadie.
     */
    private val STRONG_NAME = Regex("monso|monson|mons|monsa")
    private const val MAX_NAME_WORDS = 2

    /** Confianza mínima de las palabras de la frase (0 a 1). */
    private const val MIN_CONF = 0.0

    data class Heard(val command: String, val strong: Boolean = false)

    /** Una frase entendida: palabras y confianza de cada una. */
    data class Utterance(val words: List<String>, val confs: List<Double>) {
        val text: String get() = words.joinToString(" ")
    }

    /**
     * Lee un resultado del reconocedor: la mejor lectura primero y, si las hay, las alternativas
     * (el reconocedor duda entre varias y «Monso» suele estar en alguna).
     */
    fun parseAll(json: String): List<Utterance> {
        val result = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val alternatives = result.optJSONArray("alternatives") ?: return listOfNotNull(parse(result))
        return (0 until alternatives.length()).mapNotNull { i -> alternatives.optJSONObject(i)?.let(::parse) }
    }

    /** Lee un resultado del reconocedor (JSON con «result» o «text»). */
    fun parse(json: String): Utterance? = runCatching { JSONObject(json) }.getOrNull()?.let(::parse)

    private fun parse(result: JSONObject): Utterance {
        val words = ArrayList<String>()
        val confs = ArrayList<Double>()
        val list = result.optJSONArray("result")
        if (list != null && list.length() > 0) {
            for (i in 0 until list.length()) {
                val w = list.optJSONObject(i) ?: continue
                words += w.optString("word")
                confs += w.optDouble("conf", 1.0)
            }
        } else {
            result.optString("text").split(' ').filter { it.isNotBlank() }.forEach {
                words += it
                confs += 1.0
            }
        }
        return Utterance(words, confs)
    }

    /**
     * ¿Está la frase? Vale la regla general («oye» + algo que suene a «Monso») o, si se la has
     * enseñado, cómo la entiende con tu voz (entonces la frase tiene que ir sola).
     */
    fun find(utterance: Utterance, learned: Collection<String> = emptyList()): Heard? {
        find(utterance.words, utterance.confs)?.let { return it }
        if (learned.isEmpty() || utterance.words.isEmpty()) return null
        val whole = template(utterance.text) ?: return null
        return if (learned.any { it == whole || (it.length >= 8 && distance(it, whole) <= 1) }) Heard("") else null
    }

    fun find(words: List<String>, confs: List<Double>): Heard? {
        val sounds = words.map(::sound)
        for (i in sounds.indices) {
            if (!CALL.matches(sounds[i])) continue
            // Primero la lectura más larga: «mons o» es «monso», no «mons» y una «o» suelta.
            for (k in MAX_NAME_WORDS downTo 1) {
                if (i + 1 + k > sounds.size) continue
                val joined = sounds.subList(i + 1, i + 1 + k).joinToString("")
                if (!NAME.matches(joined)) continue
                if (MIN_CONF > 0 && confs.subList(i, i + 1 + k).any { it < MIN_CONF }) continue
                return Heard(words.drop(i + 1 + k).joinToString(" "), strong = STRONG_NAME.matches(joined))
            }
        }
        return null
    }

    /** En un resultado parcial ({"partial": "…"}), ¿ha sonado ya algo como «oye»? */
    fun mayStart(json: String): Boolean {
        val text = runCatching { JSONObject(json).optString("partial") }.getOrNull() ?: return false
        return text.split(' ').any { it.isNotBlank() && CALL.matches(sound(it)) }
    }

    /** Huella de una frase entera: cómo suena, todo junto. Null si es demasiado corta para fiarse. */
    fun template(text: String): String? =
        text.split(' ').filter { it.isNotBlank() }.joinToString("") { sound(it) }.takeIf { it.length >= 6 }

    /** Distancia de edición (letras que cambiar, quitar o poner). */
    fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }

    /** Cómo suena una palabra en español, simplificado (z y c suaves → s, v → b, sin h…). */
    fun sound(word: String): String {
        var s = java.text.Normalizer.normalize(word.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        s = s.replace("ch", "ç").replace("ll", "y").replace("qu", "k")
            .replace(Regex("c(?=[ei])"), "s")
            .replace("c", "k").replace("z", "s").replace("v", "b").replace("h", "").replace("x", "ks").replace("w", "u")
            .replace(Regex("[^a-zç]"), "")
            .replace(Regex("(.)\\1+"), "$1")
        return s
    }
}

/**
 * Separa el sonido del silencio. Mientras no suena nada, no se reconoce (ahorra batería);
 * al empezar a sonar, se pasa también un poco de lo anterior para no comerse el «Oye».
 */
internal class Utterances(
    private val preChunks: Int = 3,
    private val endQuiet: Int = 5,
    private val maxChunks: Int = 45,
) {
    sealed interface Step {
        data object Silence : Step
        class Speech(val chunks: List<ShortArray>) : Step
        class End(val chunks: List<ShortArray>) : Step
    }

    private var floor = 150.0
    private var speaking = false
    private var quiet = 0
    private var length = 0
    private var levelSum = 0.0
    private val pre = ArrayDeque<ShortArray>()

    fun reset() {
        speaking = false
        quiet = 0
        length = 0
        levelSum = 0.0
        pre.clear()
    }

    fun push(buf: ShortArray, n: Int): Step {
        val level = rms(buf, n)
        val copy = buf.copyOf(n)
        if (!speaking) {
            if (level > max(floor * 2.5, MIN_LEVEL)) {
                speaking = true
                quiet = 0
                length = 1
                levelSum = level
                val out = ArrayList<ShortArray>(pre.size + 1)
                out.addAll(pre)
                out.add(copy)
                pre.clear()
                return Step.Speech(out)
            }
            floor = (floor * 0.97 + level * 0.03).coerceIn(30.0, 4000.0)
            pre.addLast(copy)
            while (pre.size > preChunks) pre.removeFirst()
            return Step.Silence
        }
        length++
        levelSum += level
        quiet = if (level > max(floor * 1.8, MIN_LEVEL * 0.8)) 0 else quiet + 1
        if (quiet >= endQuiet || length >= maxChunks) {
            // Un ruido que no para (tele, calle) pasa a ser el nuevo «silencio».
            if (length >= maxChunks) floor = max(floor, levelSum / length * 0.6).coerceAtMost(4000.0)
            speaking = false
            quiet = 0
            return Step.End(listOf(copy))
        }
        return Step.Speech(listOf(copy))
    }

    private fun rms(buf: ShortArray, n: Int): Double {
        var sum = 0.0
        for (i in 0 until n) {
            val s = buf[i].toDouble()
            sum += s * s
        }
        return sqrt(sum / max(1, n))
    }

    private companion object {
        const val MIN_LEVEL = 200.0
    }
}
