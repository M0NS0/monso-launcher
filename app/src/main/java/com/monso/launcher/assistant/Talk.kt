package com.monso.launcher.assistant

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.monso.launcher.MonsoApp
import com.monso.launcher.R
import com.monso.launcher.agent.MonsoAccessibility
import com.monso.launcher.assist.AssistActivity
import com.monso.launcher.data.AppGraph
import com.monso.launcher.search.LocalSearch
import com.monso.launcher.wellbeing.Notifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class TalkPhase { Idle, Listening, Thinking, Speaking }

data class TalkState(
    val phase: TalkPhase = TalkPhase.Idle,
    /** Conversación seguida: tras contestar vuelve a escuchar. */
    val active: Boolean = false,
    /** Lo que va entendiendo mientras hablas, o lo último que ha dicho Monso. */
    val partial: String = "",
    val level: Float = 0f,
    val error: String? = null,
    val turns: Int = 0,
)

/**
 * Hablar con Monso: escuchar, pensar, contestar en voz alta y volver a escuchar, hasta que le das
 * las gracias o te quedas callado. Sigue aunque cierres Monso o se ponga a usar otra app: entonces
 * se ve una burbuja encima de lo que estés usando (con el servicio de accesibilidad) y un aviso fijo.
 */
class Talk(private val app: Application, private val graph: AppGraph) {
    private val main = Handler(Looper.getMainLooper())
    private val stateFlow = MutableStateFlow(TalkState())
    val state: StateFlow<TalkState> = stateFlow.asStateFlow()
    private var input: VoiceInput? = null
    private var generation = 0
    private var early: Runnable? = null

    // Escucha continua (Android 13+): un solo micrófono abierto toda la conversación.
    private var live: LiveListener? = null
    /** En este móvil no funciona: se usa la escucha por turnos hasta que se reinicie Monso. */
    @Volatile private var liveBroken = false
    /** Lo que está diciendo Monso, para no tomar su propia voz por la del usuario. */
    private var spokenText = ""
    @Volatile private var spokenUntil = 0L
    /** Lo que dijo el usuario mientras Monso pensaba: se atiende al acabar. */
    private var pending: String? = null
    /** Lo que ya se hizo antes de acabar de oírlo, para no hacerlo dos veces cuando llegue la frase entera. */
    private var committed = ""
    private var lastVoiceAt = 0L

    /** La petición cuya respuesta se espera (las respuestas a otras anteriores ya no se dicen). */
    private var waitingFor = 0L
    /** Aún se está atendiendo esa petición. */
    private var inFlight = false
    /** Ya ha empezado a decir la respuesta mientras el modelo la escribía. */
    private var speakingAhead = false
    /** Le has interrumpido mientras contestaba: lo que quede de esa respuesta ya no se dice. */
    private var interrupted = false

    val busy: Boolean get() = stateFlow.value.phase != TalkPhase.Idle

    private val speaker get() = graph.assistant.speaker

    fun micGranted(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Empieza a escuchar (botón del micrófono, «Oye Monso», abrir Monso hablando…). */
    fun listen() = main.post { startListening(continuing = false) }

    /** Una orden que ya llega dicha («Oye Monso, pon una alarma…»): se hace y la conversación sigue. */
    fun ask(text: String) = main.post {
        val clean = text.trim()
        if (clean.isEmpty()) return@post
        stopInput()
        speaker.stop()
        val conversation = graph.config.current.ai.conversation
        stateFlow.value = TalkState(phase = TalkPhase.Thinking, active = conversation, partial = clean, turns = 1)
        if (conversation) TalkService.start(app)
        refreshBubble()
        startRun(clean)
    }

    fun stop() = main.post {
        stopInput()
        speaker.stop()
        finish()
    }

    private fun startListening(continuing: Boolean) {
        if (!micGranted()) {
            stateFlow.value = TalkState(error = "Necesito permiso para usar el micrófono.")
            refreshBubble()
            return
        }
        speaker.stop()
        stopInput()
        // Si se le ha cortado hablando, su voz solo puede colarse un instante más.
        val now = SystemClock.uptimeMillis()
        if (spokenUntil > now + ECHO_TAIL_MS) spokenUntil = now + ECHO_TAIL_MS
        // Si vuelves a pedir que escuche mientras contestaba, lo que quedaba de esa respuesta ya no se dice.
        if (!continuing) {
            interrupted = inFlight
            speakingAhead = false
        }
        val previous = stateFlow.value
        val conversation = graph.config.current.ai.conversation
        stateFlow.value = TalkState(
            phase = TalkPhase.Listening,
            active = if (continuing) previous.active else conversation,
            turns = if (continuing) previous.turns else 0,
        )
        if (stateFlow.value.active) TalkService.start(app)
        graph.assistant.prepareBrain()
        refreshBubble()
        if (useLive()) {
            lastVoiceAt = SystemClock.uptimeMillis()
            if (live != null || startLive()) {
                scheduleSilenceCheck()
                return
            }
        }
        val id = ++generation
        input = VoiceInput(
            context = app,
            onPartial = { text ->
                if (id == generation) {
                    stateFlow.update { it.copy(partial = text) }
                    refreshBubble()
                    considerEarly(id, text)
                }
            },
            onFinal = { text -> if (id == generation) heard(text) },
            onFailure = { message, silent -> if (id == generation) missed(message, silent) },
            onListening = { },
            onLevel = { level -> if (id == generation) stateFlow.update { it.copy(level = level) } },
        ).also { it.start() }
    }

    /**
     * Si lo que se va oyendo ya es una orden clara de las que se hacen al momento («apaga el wifi») y no
     * cambia en un instante, se hace sin esperar a que el reconocimiento termine (gana casi un segundo).
     */
    private fun considerEarly(id: Int, text: String) {
        early?.let { main.removeCallbacks(it) }
        early = null
        if (!graph.assistant.isInstant(text)) return
        val run = Runnable {
            if (id == generation && stateFlow.value.phase == TalkPhase.Listening) {
                if (live != null) committed = LocalSearch.normalize(text).trim() else stopInput()
                heard(text)
            }
        }
        early = run
        main.postDelayed(run, EARLY_MS)
    }

    private fun heard(text: String) {
        early?.let { main.removeCallbacks(it) }
        early = null
        // Si ya se hizo antes de acabar de oírlo (o se paró), lo que llegue después no cuenta.
        if (stateFlow.value.phase != TalkPhase.Listening) return
        android.util.Log.i("MonsoEscucha", "Atiendo lo oído (${text.length} letras, en curso: $inFlight)")
        input = null
        val s = stateFlow.value
        if (s.turns > 0 && isGoodbye(text)) {
            // «Déjalo», «nada»: tampoco quiere elegir entre los contactos que se le preguntaban.
            graph.assistant.forgetChoice()
            finish(farewellFor(text))
            return
        }
        if (inFlight) {
            // Le has interrumpido mientras aún acababa la respuesta anterior: se atiende en cuanto termine.
            pending = text
            stateFlow.value = s.copy(phase = TalkPhase.Thinking, partial = text, level = 0f, error = null)
            refreshBubble()
            return
        }
        stateFlow.value = s.copy(phase = TalkPhase.Thinking, partial = text, level = 0f, turns = s.turns + 1, error = null)
        refreshBubble()
        startRun(text)
    }

    private fun startRun(text: String) {
        interrupted = false
        speakingAhead = false
        inFlight = true
        waitingFor = graph.assistant.ask(text, viaVoice = true)
    }

    /**
     * Una frase de la respuesta que el modelo aún está escribiendo: se dice ya y lo siguiente se pone
     * detrás, sin esperar a que acabe.
     */
    fun speakAhead(id: Long, sentence: String) = main.post {
        if (id != waitingFor || !inFlight || interrupted) return@post
        val s = stateFlow.value
        if (s.phase != TalkPhase.Thinking && s.phase != TalkPhase.Speaking) return@post
        val first = !speakingAhead
        val said = if (first) sentence else "$spokenText $sentence"
        speakingAhead = true
        stateFlow.value = s.copy(phase = TalkPhase.Speaking, partial = said)
        refreshBubble()
        spokenText = said
        spokenUntil = Long.MAX_VALUE
        speaker.speak(sentence, queue = !first)
    }

    private fun missed(message: String, silent: Boolean) {
        if (stateFlow.value.phase != TalkPhase.Listening) return
        input = null
        // En mitad de una conversación, el silencio la termina sin más.
        if (silent && stateFlow.value.turns > 0) {
            finish()
            return
        }
        stateFlow.value = TalkState(error = message)
        TalkService.stop(app)
        refreshBubble()
        // Si fallaba escuchando desde la burbuja (sin Monso a la vista), se abre Monso para intentarlo ahí.
        if (!silent && graph.assistant.visibleUis == 0) openMonso(voice = true)
    }

    /**
     * El asistente ha terminado algo que se le pidió por voz: dice lo que falte de la respuesta ([ahead] es lo
     * que ya ha dicho mientras se escribía) y, si toca, vuelve a escuchar.
     */
    fun onAnswer(id: Long, answer: String, ok: Boolean, speak: Boolean, ahead: String = "") = main.post {
        // La respuesta a una petición anterior (o de una conversación ya terminada): ya no se dice.
        if (id != waitingFor) return@post
        inFlight = false
        val s = stateFlow.value
        if (s.phase == TalkPhase.Idle) return@post
        if (interrupted) {
            interrupted = false
            speakingAhead = false
            // Ya le estás hablando: sigue escuchando. Si ya le dijiste algo, se atiende ahora.
            if (s.phase != TalkPhase.Listening) afterAnswer(ok)
            return@post
        }
        val gen = generation
        val rest = (if (ahead.isNotEmpty() && answer.startsWith(ahead)) answer.substring(ahead.length) else answer).trim()
        val talking = speakingAhead
        val more = speak && rest.isNotBlank()
        if (more) {
            val said = if (talking) "$spokenText $rest" else rest
            stateFlow.value = s.copy(phase = TalkPhase.Speaking, partial = said)
            refreshBubble()
            spokenText = said
            spokenUntil = Long.MAX_VALUE
            speaker.speak(rest, queue = talking)
        }
        if (talking || more) {
            speaker.afterQueue {
                spokenUntil = SystemClock.uptimeMillis() + ECHO_TAIL_MS
                speakingAhead = false
                if (gen == generation && stateFlow.value.phase == TalkPhase.Speaking) afterAnswer(ok)
            }
        } else {
            afterAnswer(ok)
        }
    }

    private fun afterAnswer(ok: Boolean) {
        val s = stateFlow.value
        if (s.phase == TalkPhase.Idle) return
        // Lo que le dijiste mientras contestaba se atiende ya.
        pending?.let { text ->
            pending = null
            stateFlow.update { it.copy(phase = TalkPhase.Listening) }
            lastVoiceAt = SystemClock.uptimeMillis()
            heard(text)
            return
        }
        val continuous = live != null || useLive()
        // Si ha preguntado «¿a cuál?» (varios contactos parecidos), escucha la respuesta aunque no haya conversación seguida.
        val awaiting = graph.assistant.awaitingChoice
        // Con la escucha continua, un error no corta la conversación: se puede volver a pedir.
        if ((s.active || awaiting) && (ok || continuous || awaiting)) {
            if (continuous && (live != null || startLive())) {
                backToListening()
                return
            }
            val id = generation
            // Un respiro para que el altavoz suelte el audio antes de abrir el micrófono.
            main.postDelayed({ if (id == generation && stateFlow.value.phase != TalkPhase.Idle) startListening(continuing = true) }, 350)
        } else {
            finish()
        }
    }

    // ------------------------------------------------------------ escucha continua

    private fun useLive(): Boolean =
        LiveListener.supported && !liveBroken && graph.config.current.ai.liveListening && stateFlow.value.active && micGranted()

    /** Abre el micrófono para toda la conversación. false si no se puede (se usa la escucha por turnos). */
    private fun startLive(): Boolean {
        if (!LiveListener.supported) return false
        val id = generation
        val listener = LiveListener(
            context = app,
            onPartial = { text -> if (id == generation) livePartial(text) },
            onSegment = { text -> if (id == generation) liveSegment(text) },
            onLevel = { level -> if (id == generation && stateFlow.value.phase == TalkPhase.Listening) stateFlow.update { it.copy(level = level) } },
            onFailure = { message -> if (id == generation) liveFailed(message) },
            selfTalking = { speaker.speaking || SystemClock.uptimeMillis() < spokenUntil },
        )
        if (!listener.start()) {
            liveBroken = true
            return false
        }
        live = listener
        return true
    }

    /** Vuelve a escuchar sin cerrar el micrófono; si dijo algo mientras pensaba, lo atiende ya. */
    private fun backToListening() {
        stateFlow.update { it.copy(phase = TalkPhase.Listening, partial = "", level = 0f) }
        lastVoiceAt = SystemClock.uptimeMillis()
        refreshBubble()
        scheduleSilenceCheck()
        pending?.let { text ->
            pending = null
            heard(text)
        }
    }

    private fun livePartial(text: String) {
        if (isEcho(text)) return
        lastVoiceAt = SystemClock.uptimeMillis()
        when (stateFlow.value.phase) {
            TalkPhase.Listening -> {
                if (committed.isNotEmpty() && LocalSearch.normalize(text).trim().startsWith(committed)) return
                stateFlow.update { it.copy(partial = text) }
                refreshBubble()
                considerEarly(generation, text)
            }
            // Le hablas mientras habla: se calla y te escucha.
            TalkPhase.Speaking -> if (words(text).size >= 2) {
                speaker.stop()
                interrupted = inFlight
                speakingAhead = false
                spokenUntil = SystemClock.uptimeMillis() + ECHO_TAIL_MS
                stateFlow.update { it.copy(phase = TalkPhase.Listening, partial = text, level = 0f) }
                refreshBubble()
            }
            else -> Unit
        }
    }

    private fun liveSegment(text: String) {
        if (isEcho(text)) {
            android.util.Log.i("MonsoEscucha", "Frase descartada: es su propia voz")
            return
        }
        lastVoiceAt = SystemClock.uptimeMillis()
        val normal = LocalSearch.normalize(text).trim()
        if (committed.isNotEmpty()) {
            val done = normal == committed || normal.startsWith(committed)
            committed = ""
            if (done) return
        }
        when (stateFlow.value.phase) {
            TalkPhase.Listening -> heard(text)
            TalkPhase.Speaking -> {
                speaker.stop()
                interrupted = inFlight
                speakingAhead = false
                spokenUntil = SystemClock.uptimeMillis() + ECHO_TAIL_MS
                stateFlow.update { it.copy(phase = TalkPhase.Listening) }
                heard(text)
            }
            TalkPhase.Thinking -> pending = text
            TalkPhase.Idle -> Unit
        }
    }

    private fun liveFailed(message: String) {
        liveBroken = true
        live = null
        if (stateFlow.value.phase == TalkPhase.Listening) startListening(continuing = true)
        android.util.Log.i("MonsoEscucha", message)
    }

    /** ¿Es su propia voz (lo que acaba de decir) colándose por el micrófono? */
    private fun isEcho(text: String): Boolean {
        if (stateFlow.value.phase != TalkPhase.Speaking && SystemClock.uptimeMillis() > spokenUntil) return false
        val heardWords = words(text)
        if (heardWords.isEmpty()) return true
        val said = words(spokenText).toSet()
        val shared = heardWords.count { it in said }
        return shared * 10 >= heardWords.size * 6
    }

    private fun words(text: String): List<String> =
        LocalSearch.normalize(text).split(Regex("[^a-z0-9ñ]+")).filter { it.isNotEmpty() }

    private var silenceCheck: Runnable? = null

    /** Tras un rato sin que le hables, la conversación termina sola. */
    private fun scheduleSilenceCheck() {
        silenceCheck?.let { main.removeCallbacks(it) }
        val id = generation
        val check = Runnable {
            silenceCheck = null
            if (id != generation || live == null) return@Runnable
            val s = stateFlow.value
            if (s.phase == TalkPhase.Listening && SystemClock.uptimeMillis() - lastVoiceAt > LIVE_SILENCE_MS) {
                finish()
            } else if (s.phase != TalkPhase.Idle) {
                scheduleSilenceCheck()
            }
        }
        silenceCheck = check
        main.postDelayed(check, 5_000L)
    }

    private fun finish(farewell: String? = null) {
        generation++
        stopInput()
        live?.stop()
        live = null
        pending = null
        committed = ""
        waitingFor = 0L
        inFlight = false
        interrupted = false
        speakingAhead = false
        spokenText = ""
        spokenUntil = 0L
        early?.let { main.removeCallbacks(it) }
        early = null
        silenceCheck?.let { main.removeCallbacks(it) }
        silenceCheck = null
        stateFlow.value = TalkState()
        TalkService.stop(app)
        refreshBubble()
        if (farewell != null) speaker.speak(farewell)
    }

    private fun stopInput() {
        input?.stop()
        input = null
    }

    /** Burbuja encima de otras apps cuando hay conversación y no se ve ninguna pantalla de Monso. */
    fun refreshBubble() = main.post {
        val service = MonsoAccessibility.instance ?: return@post
        val s = stateFlow.value
        if (s.phase == TalkPhase.Idle || graph.assistant.visibleUis > 0) {
            service.hideTalk()
            return@post
        }
        val text = when (s.phase) {
            TalkPhase.Listening -> s.partial.ifBlank { "Te escucho…" }
            TalkPhase.Thinking -> graph.assistant.runs.value
                .firstOrNull { it.status == RunStatus.Running && it.viaVoice }
                ?.steps?.lastOrNull()?.text?.let { "$it…" } ?: "Pensando…"
            TalkPhase.Speaking -> s.partial
            TalkPhase.Idle -> ""
        }
        service.showTalk(text, listening = s.phase == TalkPhase.Listening, onOpen = { openMonso() }, onStop = { stop() })
    }

    private fun openMonso(voice: Boolean = false) {
        runCatching {
            app.startActivity(
                Intent(app, AssistActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(AssistActivity.EXTRA_VOICE, voice),
            )
        }
    }

    companion object {
        /** Cuánto tiene que quedarse igual una orden clara mientras la oye para hacerla ya. */
        private const val EARLY_MS = 700L
        /** Tras hablar Monso, cuánto tiempo puede aún oírse a sí mismo por el micrófono. */
        private const val ECHO_TAIL_MS = 900L
        /** Con la escucha continua, cuánto silencio termina la conversación. */
        private const val LIVE_SILENCE_MS = 30_000L
        private val GOODBYES = Regex(
            "^(muchas )?gracias( monso)?$|^(vale |ok |perfecto )?gracias$|^nada( mas)?( gracias)?$|^ya esta( gracias)?$|^eso es todo$|" +
                "^adios$|^hasta luego$|^hasta manana$|^para$|^dejalo$|^nada mas$|^listo gracias$|^no gracias$|^no nada$",
        )
        private val THANKS = listOf("¡A ti!", "De nada.", "Aquí estoy para lo que necesites.")

        /** Lo que contesta al despedirse: a las gracias, «de nada»; a «para» o «déjalo», nada. */
        fun farewellFor(text: String): String? {
            val t = LocalSearch.normalize(text)
            return when {
                "gracias" in t -> THANKS.random()
                t.startsWith("adios") || t.startsWith("hasta") -> "¡Hasta luego!"
                t.startsWith("para") || t.startsWith("dejalo") -> null
                else -> "Vale."
            }
        }

        fun isGoodbye(text: String): Boolean = GOODBYES.matches(LocalSearch.normalize(text).trimEnd('.', '!', '?', ',').replace(Regex("[,.!¡¿?]"), "").trim())
    }
}

/**
 * Mantiene el micrófono disponible mientras dura la conversación, aunque Monso no esté en pantalla
 * (Android solo lo permite a un servicio en primer plano que arranca con Monso a la vista).
 */
class TalkService : Service() {
    private val talk get() = (application as MonsoApp).graph.talk

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_END) {
            talk.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        val promoted = runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        }.isSuccess
        if (!promoted || !talk.busy) stopSelf()
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        Notifier.ensureChannels(this)
        val open = PendingIntent.getActivity(
            this,
            11,
            Intent(this, AssistActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val end = PendingIntent.getService(
            this,
            12,
            Intent(this, TalkService::class.java).setAction(ACTION_END),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, Notifier.LISTEN)
            .setSmallIcon(R.drawable.ic_stat_monso)
            .setContentTitle("Hablando con Monso")
            .setContentText("Dile «gracias» o toca Terminar cuando acabes")
            .setContentIntent(open)
            .addAction(0, "Terminar", end)
            .setOngoing(true)
            .setSilent(true)
            .setColor(0xFFE9C857.toInt())
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 4120
        private const val ACTION_END = "com.monso.launcher.TALK_END"

        @Volatile
        var running = false
            private set

        /**
         * Solo se puede arrancar con Monso a la vista; si no (p. ej. tras «Oye Monso» encima de otra app),
         * el servicio de «Oye Monso», que ya está en marcha, mantiene el micrófono disponible.
         */
        fun start(context: Context) {
            if (running) return
            runCatching { context.startService(Intent(context, TalkService::class.java)) }
        }

        fun stop(context: Context) {
            if (!running) return
            runCatching { context.stopService(Intent(context, TalkService::class.java)) }
        }
    }
}
