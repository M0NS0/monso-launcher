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
        graph.assistant.ask(clean, viaVoice = true)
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
                stopInput()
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
        input = null
        val s = stateFlow.value
        if (s.turns > 0 && isGoodbye(text)) {
            finish(farewellFor(text))
            return
        }
        stateFlow.value = s.copy(phase = TalkPhase.Thinking, partial = text, level = 0f, turns = s.turns + 1, error = null)
        refreshBubble()
        graph.assistant.ask(text, viaVoice = true)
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

    /** El asistente ha terminado algo que se le pidió por voz: lo dice y, si toca, vuelve a escuchar. */
    fun onAnswer(answer: String, ok: Boolean, speak: Boolean) = main.post {
        val s = stateFlow.value
        if (s.phase != TalkPhase.Thinking) {
            if (speak) speaker.speak(answer)
            return@post
        }
        val id = generation
        if (speak) {
            stateFlow.value = s.copy(phase = TalkPhase.Speaking, partial = answer)
            refreshBubble()
            speaker.speak(answer) { if (id == generation) afterAnswer(ok) }
        } else {
            afterAnswer(ok)
        }
    }

    private fun afterAnswer(ok: Boolean) {
        val s = stateFlow.value
        if (s.phase == TalkPhase.Idle) return
        if (s.active && ok) {
            val id = generation
            // Un respiro para que el altavoz suelte el audio antes de abrir el micrófono.
            main.postDelayed({ if (id == generation && stateFlow.value.phase != TalkPhase.Idle) startListening(continuing = true) }, 350)
        } else {
            finish()
        }
    }

    private fun finish(farewell: String? = null) {
        generation++
        stopInput()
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
