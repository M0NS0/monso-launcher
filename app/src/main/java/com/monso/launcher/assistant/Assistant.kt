package com.monso.launcher.assistant

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.monso.launcher.agent.MonsoAccessibility
import com.monso.launcher.agent.ScreenCommands
import com.monso.launcher.ai.AiException
import com.monso.launcher.ai.AiProvider
import com.monso.launcher.ai.AnthropicProvider
import com.monso.launcher.ai.GeminiProvider
import com.monso.launcher.ai.Message
import com.monso.launcher.ai.Part
import com.monso.launcher.ai.Role
import com.monso.launcher.ai.argString
import com.monso.launcher.brain.BrainAssets
import com.monso.launcher.brain.LocalBrain
import com.monso.launcher.data.AppGraph
import com.monso.launcher.data.config.AiConfig
import com.monso.launcher.data.config.SecretStore
import com.monso.launcher.data.media.MediaHub
import com.monso.launcher.data.notifications.NotifItem
import com.monso.launcher.data.weather.weatherLabel
import com.monso.launcher.search.LocalSearch
import com.monso.launcher.system.DeviceActions
import com.monso.launcher.wellbeing.Notifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class RunStatus { Running, Done, Stopped, Failed }

enum class StepState { Doing, Done, Failed }

data class RunStep(val text: String, val state: StepState)

data class AssistantRun(
    val id: Long,
    val query: String,
    val status: RunStatus,
    val steps: List<RunStep>,
    val answer: String?,
    val viaVoice: Boolean,
    /** Si la respuesta pregunta «¿a cuál?», las opciones para tocar (los contactos parecidos). */
    val choices: List<String> = emptyList(),
)

@Serializable
data class LogEntry(val time: Long, val text: String)

/** Avisos para la interfaz: cerrar el panel cuando Monso va a usar otras apps. */
sealed interface AssistantEvent {
    data object CloseUi : AssistantEvent
}

/**
 * Monso: entiende lo que pides (con IA o, sin ella, con frases sencillas), hace las acciones
 * por ti y te lo cuenta. Sigue trabajando aunque cierres el panel.
 */
class Assistant(private val context: Context, private val graph: AppGraph) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val tools = ToolBox(context, graph)
    val speaker = Speaker(context)

    private val runsState = MutableStateFlow<List<AssistantRun>>(emptyList())
    val runs: StateFlow<List<AssistantRun>> = runsState.asStateFlow()

    private val eventsFlow = MutableSharedFlow<AssistantEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<AssistantEvent> = eventsFlow.asSharedFlow()

    private val logFile = File(context.filesDir, "assistant_log.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val logSerializer = ListSerializer(LogEntry.serializer())
    private val logState = MutableStateFlow(loadLog())
    val log: StateFlow<List<LogEntry>> = logState.asStateFlow()

    private val summaryState = MutableStateFlow<String?>(null)
    val summary: StateFlow<String?> = summaryState.asStateFlow()

    private val jobs = HashMap<Long, Job>()
    private val history = ArrayList<Message>()
    private var lastAsk = 0L
    /** Las peticiones a la IA van de una en una (comparten la conversación con el modelo). */
    private val turnLock = Mutex()
    /** Lo que ya se ha dicho en voz alta de la respuesta de cada petición mientras se escribía. */
    private val spokenAhead = HashMap<Long, String>()

    /** Cuántas pantallas de Monso hay abiertas (si no hay ninguna, el resultado llega como notificación). */
    @Volatile var visibleUis = 0

    /** Si hay alguna petición en marcha. */
    val working: Boolean get() = jobs.isNotEmpty()

    /** Monso está abierto encima de otra app (no en su pantalla de inicio). */
    @Volatile var overApp = false

    // ------------------------------------------------------------ proveedor de IA

    /** El proveedor elegido en los ajustes (la nube o el móvil), haya o no conexión ahora. */
    fun provider(cfg: AiConfig = graph.config.current.ai): AiProvider? = when (cfg.provider) {
        "local" -> graph.brain.provider()
        "anthropic" -> graph.secrets.get(SecretStore.ANTHROPIC)?.takeIf { it.isNotBlank() }?.let { AnthropicProvider(it) }
        "gemini" -> graph.secrets.get(SecretStore.GEMINI)?.takeIf { it.isNotBlank() }?.let { GeminiProvider(it) }
        else -> null
    }

    /** El cerebro del móvil como reserva de Claude o Gemini (si está descargado y se permite). */
    private fun reserve(cfg: AiConfig): AiProvider? =
        if (cfg.provider in CLOUD && cfg.brainReserve) graph.brain.provider() else null

    /**
     * El proveedor para esta petición: Claude o Gemini si hay conexión (contestan antes, saben más y no ocupan
     * memoria); sin conexión, el cerebro del móvil si está de reserva. Sin clave, también el del móvil.
     */
    private fun providerNow(cfg: AiConfig): AiProvider? {
        val main = provider(cfg) ?: return reserve(cfg)
        if (LocalBrain.isLocal(main)) return main
        return if (online()) main else reserve(cfg) ?: main
    }

    /** Si hay internet de verdad (una red con salida comprobada por Android). */
    private fun online(): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(true)

    private fun fastModel(cfg: AiConfig) = if (cfg.provider == "gemini") cfg.geminiModel else cfg.anthropicModel
    private fun agentModel(cfg: AiConfig) = if (cfg.provider == "gemini") cfg.geminiAgentModel else cfg.anthropicAgentModel

    fun aiReady(): Boolean = provider() != null || reserve(graph.config.current.ai) != null

    /** Cuándo se calentó la nube por última vez (o se le pidió algo): su caché dura 5 minutos. */
    @Volatile private var cloudWarmAt = 0L

    /**
     * Se prepara para contestar antes mientras hablas o escribes. Con Claude o Gemini, abre la conexión y deja leídas
     * sus instrucciones (casi gratis; como mucho una vez cada 4 minutos). Con el cerebro del móvil, lo va cargando;
     * al abrir Monso ([onOpen]) solo si está «siempre listo», para no ocupar la memoria sin necesidad.
     */
    fun prepareBrain(onOpen: Boolean = false) {
        val cfg = graph.config.current.ai
        val now = providerNow(cfg) ?: return
        if (!LocalBrain.isLocal(now)) {
            val at = System.currentTimeMillis()
            if (at - cloudWarmAt < WARM_MS) return
            cloudWarmAt = at
            scope.launch(Dispatchers.IO) {
                runCatching { now.warm(cloudSystem(), availableTools(), fastModel(cfg)) }
                    .onFailure { android.util.Log.i("MonsoNube", "No se ha podido calentar: ${it.message}") }
            }
            return
        }
        if (!graph.brain.model.isReady()) return
        if (onOpen && !(cfg.brainKeep && cfg.provider == "local")) return
        graph.brain.prepare(localSystem(), availableTools())
    }

    /**
     * Cierra el panel de Monso para que una acción vea (o use) la app de debajo. Espera a que se haya ido de verdad:
     * en un móvil ocupado, la animación de cerrar tarda más y, si no, se leería la pantalla del propio Monso.
     */
    suspend fun closeUi() {
        if (visibleUis == 0) return
        val wasOverApp = overApp
        eventsFlow.tryEmit(AssistantEvent.CloseUi)
        delay(300)
        var waited = 300
        while (visibleUis > 0 && waited < 2_000) {
            delay(100)
            waited += 100
        }
        delay(250)
        // Encima de otra app: hasta que esa app vuelve a ser la de delante (encima del inicio de Monso no hay que esperar).
        if (!wasOverApp) return
        repeat(10) {
            val front = runCatching { MonsoAccessibility.instance?.rootInActiveWindow?.packageName?.toString() }.getOrNull()
            if (front == null || front != context.packageName) return
            delay(100)
        }
    }

    /** Las herramientas que se pueden usar ahora (algunas necesitan el servicio de accesibilidad). */
    private fun availableTools(): List<com.monso.launcher.ai.Tool> {
        val canControl = MonsoAccessibility.instance != null
        return tools.definitions.filter { canControl || it.name !in ToolBox.NEEDS_ACCESSIBILITY }
    }

    private fun localSystem(): String = BrainAssets.text(context, BrainAssets.SYSTEM)

    // ------------------------------------------------------------ peticiones

    /** Atiende una petición; devuelve su número (0 si no había nada que atender). */
    fun ask(text: String, viaVoice: Boolean): Long {
        val query = text.trim()
        if (query.isEmpty()) return 0L
        speaker.stop()
        val id = System.currentTimeMillis()
        runsState.update { (listOf(AssistantRun(id, query, RunStatus.Running, emptyList(), null, viaVoice)) + it).take(10) }
        val job = scope.launch {
            try {
                tools.currentRun = id
                val answer = handle(id, query)
                finish(id, RunStatus.Done, answer)
            } catch (e: CancellationException) {
                finish(id, RunStatus.Stopped, "Parado. No he hecho nada más.")
                throw e
            } catch (e: AiException) {
                finish(id, RunStatus.Failed, e.message ?: "La IA no ha respondido.")
            } catch (e: Exception) {
                finish(id, RunStatus.Failed, "Algo ha fallado: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                jobs.remove(id)
                MonsoAccessibility.instance?.hideAgent()
            }
        }
        jobs[id] = job
        return id
    }

    fun stop(id: Long) {
        jobs[id]?.cancel()
        speaker.stop()
    }

    fun stopAll() {
        jobs.values.toList().forEach { it.cancel() }
        speaker.stop()
    }

    fun clearRuns() {
        runsState.update { list -> list.filter { it.status == RunStatus.Running } }
        history.clear()
    }

    private suspend fun handle(id: Long, query: String): String {
        val cfg = graph.config.current.ai
        val provider = providerNow(cfg)
        val onDevice = LocalBrain.isLocal(provider)
        // «¿A cuál de las Lauras?» → «la segunda», «Laura Martín»…: se termina la llamada o el mensaje al momento. Si dice
        // otra cosa, se olvida la pregunta y se atiende lo nuevo.
        tools.pendingContact?.let { pending ->
            tools.pendingContact = null
            // Tocar una de las opciones vale aunque haya pasado un rato; decirlo, solo mientras la pregunta es reciente.
            val fresh = System.currentTimeMillis() - pending.at < CHOICE_MS || query.trim() in pending.labels
            val reply = if (fresh) ContactChoice.reply(query, pending.labels) else null
            if (reply != null) return answerContactChoice(id, query, pending, reply, remember = provider != null)
        }
        // «Mejor a las 8» justo después de poner una alarma: se cambia al momento, sin pasar por el modelo.
        val correction = tools.alarmCorrection(query)
        val local = correction?.let { LocalIntents.Match(false, it, strong = true) }
            ?: LocalIntents.match(query) { name -> graph.findApp(name) != null }
        // Las órdenes claras se hacen al momento con cualquier IA (también con Claude o Gemini): sin esperar a nadie.
        if (local != null && (local.fastPath || provider == null || local.strong)) {
            // Las herramientas miran lo último dicho («mejor a las 8» cambia la alarma de antes).
            tools.userSaid = listOf(query) + tools.userSaid.take(2)
            val answer = local.answer ?: local.call?.let { runLocalCall(id, it) } ?: "No te he entendido."
            // Queda en la conversación con la IA, para que entienda lo que venga después («mejor a las 7 y media»,
            // «y ahora pon algo de música»).
            if (provider != null) {
                freshConversation()
                history += Message(Role.User, listOf(Part.Text(query)))
                // Con el cerebro del móvil, como si lo hubiera hecho él (llamada y resultado): así, después, lo imita y
                // llama a la herramienta en vez de decir solo «pongo la alarma». Claude y Gemini no lo necesitan.
                if (onDevice) {
                    local.call?.let { call ->
                        history += Message(Role.Assistant, listOf(call))
                        history += Message(Role.User, listOf(Part.Result(call.id, call.name, answer)))
                    }
                }
                history += Message(Role.Assistant, listOf(Part.Text(answer)))
            }
            return answer
        }
        // Órdenes para la app de delante («toca Ajustes», «escribe hola», «envía», «baja», «atrás»): al momento,
        // sin modelo, como Voice Access.
        val said = LocalIntents.clean(query)
        ScreenCommands.parse(said, query)?.let { command ->
            // Si Android está reconectando el servicio de accesibilidad justo ahora, se le espera un momento.
            val service = MonsoAccessibility.instance ?: awaitAccessibility()
            if (service != null) {
                // «Entra en el chat de Laura y dile que…» son varias cosas: las hace el modelo. Salvo que lo nombrado esté
                // tal cual en la pantalla («toca Privacidad y seguridad»).
                val plain = command !is ScreenCommands.Command.Tap || LocalIntents.simple(said) || onScreen(service, command.target)
                if (plain) return runScreenCommand(id, service, command)
            }
        }
        if (provider == null) {
            if (cfg.provider == "local") {
                return "Para eso necesito el cerebro del móvil, y aún no está descargado: hazlo en Personalizar › Monso. Mientras, entiendo cosas como «abre Spotify», «alarma a las 7:30», «llama a Laura» o «concentración 1 hora»."
            }
            return "Para eso necesito la IA. Elige «En el móvil» (gratis) o pon tu clave de Claude o Gemini en Personalizar › Monso. Mientras, entiendo cosas como «abre Spotify», «alarma a las 7:30», «llama a Laura» o «concentración 1 hora»."
        }
        return turnLock.withLock { runAi(id, query, provider, cfg) }
    }

    /**
     * Si una frase (aún a medio reconocer) ya es una orden clara de las que se hacen al momento y que no
     * suelen seguir («apaga el wifi», «sube el volumen»): así la conversación no espera al final del reconocimiento.
     * Las que pueden continuar («a las 7…», «dile a Laura que…») esperan.
     */
    fun isInstant(text: String): Boolean {
        val q = LocalSearch.normalize(text).trim().trimEnd('.', '!', '?')
        if (q.isEmpty() || q.last().isDigit() || !LocalIntents.simple(q) || Talk.isGoodbye(text)) return false
        // «Baja», «atrás», «envía»: órdenes de pantalla de una palabra, que no siguen.
        if (MonsoAccessibility.instance != null) {
            when (ScreenCommands.parse(LocalIntents.clean(text), text)) {
                is ScreenCommands.Command.Scroll, ScreenCommands.Command.Back, ScreenCommands.Command.Send -> return true
                else -> Unit
            }
        }
        val match = LocalIntents.match(text) { name -> graph.findApp(name) != null } ?: return false
        if (!match.fastPath && !match.strong) return false
        val call = match.call ?: return false
        // «Pon algo de…» puede seguir con el nombre de un artista.
        if (call.name == "musica" && call.args.argString("accion") == "buscar") return false
        return call.name in INSTANT
    }

    /** El servicio de accesibilidad, si está activado y vuelve en un par de segundos (Android a veces lo reconecta). */
    private suspend fun awaitAccessibility(): MonsoAccessibility? {
        if (!MonsoAccessibility.isEnabled(context)) return null
        repeat(25) {
            delay(100)
            MonsoAccessibility.instance?.let { return it }
        }
        return null
    }

    /**
     * La respuesta a «¿a cuál?»: hace la llamada o el mensaje con el contacto elegido, nada si no quiere ninguno, o vuelve
     * a preguntar si aún valen varios («Laura» otra vez, o dos «Laura Martín»).
     */
    private suspend fun answerContactChoice(id: Long, query: String, pending: PendingContact, reply: ContactChoice.Reply, remember: Boolean): String {
        val answer = when (reply) {
            ContactChoice.Reply.Cancel -> "Vale, no " + (if (pending.action == "llamar") "llamo a nadie." else "lo envío.")
            is ContactChoice.Reply.Narrowed -> {
                val labels = reply.indices.map { pending.labels[it] }
                tools.pendingContact = PendingContact(
                    id, pending.action, pending.said, pending.text, pending.app, reply.indices.map { pending.options[it] }, labels,
                )
                ContactChoice.again(pending.action, labels, same = labels.size == pending.labels.size)
            }
            is ContactChoice.Reply.Chosen -> {
                val name = pending.options[reply.index].name
                val label = if (pending.action == "llamar") "Llamo a $name" else "Escribo a $name: «${pending.text.orEmpty().take(60)}»"
                addStep(id, label)
                val out = withContext(Dispatchers.IO) { tools.completeContact(pending, reply.index) }
                endStep(id, !out.error)
                if (!out.error) addLog(label)
                out.text
            }
        }
        // Queda en la conversación con la IA, para que sepa lo que ha pasado.
        if (remember) {
            freshConversation()
            history += Message(Role.User, listOf(Part.Text(query)))
            history += Message(Role.Assistant, listOf(Part.Text(answer)))
        }
        return answer
    }

    /** Si espera que el usuario elija entre varios contactos (para seguir escuchando, aunque no haya conversación seguida). */
    val awaitingChoice: Boolean get() = tools.pendingContact != null

    /** Se olvida la pregunta «¿a cuál?» (y sus opciones en pantalla): p. ej. si el usuario se despide. */
    fun forgetChoice() {
        val pending = tools.pendingContact ?: return
        tools.pendingContact = null
        runsState.update { list -> list.map { if (it.id == pending.runId) it.copy(choices = emptyList()) else it } }
    }

    /** Si en la app de delante hay algo que se llama tal cual [target] (o empieza así). */
    private suspend fun onScreen(service: MonsoAccessibility, target: String): Boolean {
        // Para ver la app de debajo, Monso se aparta (la orden es para ella de todas formas).
        closeUi()
        val screen = service.readScreen(withImage = false, compact = true)
        val labels = screen.nodes.map { (it.text ?: it.contentDescription ?: it.hintText)?.toString().orEmpty() }
        return ScreenCommands.best(target, labels, minScore = 90) != null
    }

    /** Hace una orden de pantalla sobre la app de delante. Si va bien no dice nada (lo hecho se ve); si no, explica qué pasa. */
    private suspend fun runScreenCommand(id: Long, service: MonsoAccessibility, command: ScreenCommands.Command): String {
        // La orden es para la app de debajo: si Monso está a la vista, se aparta.
        closeUi()
        val label = when (command) {
            is ScreenCommands.Command.Tap -> "Toco «${command.target}»"
            is ScreenCommands.Command.Type -> "Escribo «${command.text.take(40)}»"
            ScreenCommands.Command.Send -> "Envío"
            is ScreenCommands.Command.Scroll -> "Deslizo hacia ${command.direction}"
            ScreenCommands.Command.Back -> "Vuelvo atrás"
        }
        addStep(id, label)
        val problem: String? = when (command) {
            is ScreenCommands.Command.Tap -> {
                val screen = service.readScreen(withImage = false, compact = true)
                if (graph.isProtected(screen.packageName)) {
                    "No toco nada en ${graph.labelFor(screen.packageName)}: es una app protegida."
                } else {
                    val labels = screen.nodes.map { (it.text ?: it.contentDescription ?: it.hintText)?.toString().orEmpty() }
                    val index = ScreenCommands.best(command.target, labels)
                    when {
                        index == null -> "No veo «${command.target}» en la pantalla."
                        PAYMENT.containsMatchIn(labels[index]) -> "Eso es para pagar: lo tocas tú."
                        service.click(screen.nodes[index]) -> null
                        else -> "No he podido tocar «${labels[index].take(40)}»."
                    }
                }
            }
            is ScreenCommands.Command.Type -> {
                val screen = service.readScreen(withImage = false, compact = true)
                val field = screen.nodes.firstOrNull { it.isEditable && it.isFocused } ?: screen.nodes.firstOrNull { it.isEditable }
                when {
                    field == null -> "No veo dónde escribir en esta pantalla."
                    field.isPassword -> "Las contraseñas las escribes tú."
                    !service.type(field, command.text) -> "No he podido escribir ahí."
                    command.send && !(service.clickSendButton(2_500L) || service.pressEnter()) -> "Lo he escrito, pero no encuentro cómo enviarlo."
                    else -> null
                }
            }
            ScreenCommands.Command.Send -> if (service.clickSendButton(2_500L) || service.pressEnter()) null else "No encuentro el botón de enviar."
            is ScreenCommands.Command.Scroll -> if (service.scroll(command.direction)) null else "Aquí no se puede deslizar más."
            ScreenCommands.Command.Back -> if (service.goBack()) null else "No he podido volver atrás."
        }
        endStep(id, problem == null)
        if (problem == null) addLog(label)
        return problem.orEmpty()
    }

    private suspend fun runLocalCall(id: Long, call: Part.Call): String {
        addStep(id, tools.describe(call))
        val out = withContext(Dispatchers.IO) { tools.execute(call) }
        endStep(id, !out.error)
        addLog(tools.describe(call) + if (out.error) " (no se pudo)" else "")
        return out.text
    }

    /**
     * Si hace más de 10 minutos de lo último, la conversación empieza de nuevo. Si es muy larga, se recorta por el
     * principio (y, como Claude solo admite lo que pensó si lo anterior sigue igual, se quita lo pensado).
     */
    private fun freshConversation() {
        val now = System.currentTimeMillis()
        if (now - lastAsk > 10 * 60_000L) {
            history.clear()
            lastContext = null
        }
        lastAsk = now
        if (history.size > MAX_HISTORY) {
            while (history.size > MAX_HISTORY) history.removeAt(0)
            while (history.isNotEmpty() && !(history.first().role == Role.User && history.first().parts.all { it is Part.Text })) history.removeAt(0)
            dropThinking()
        }
    }

    private fun dropThinking() {
        for (i in history.indices) {
            val m = history[i]
            if (m.parts.any { it is Part.Thinking }) history[i] = Message(m.role, m.parts.filter { it !is Part.Thinking })
        }
    }

    /** Instrucciones y herramientas de la última petición a la IA: si cambian, lo pensado antes ya no vale. */
    private var lastPrefix = 0

    private suspend fun runAi(id: Long, query: String, first: AiProvider, cfg: AiConfig): String {
        val now = System.currentTimeMillis()
        freshConversation()
        var provider = first
        var local = LocalBrain.isLocal(provider)
        if (!local) cloudWarmAt = now
        // Las instrucciones van siempre iguales (así no se releen: el móvil mantiene viva la conversación y la nube
        // las tiene en caché) y el contexto del momento va delante de la petición, solo cuando ha cambiado.
        val text = withContext(Dispatchers.IO) { withMoment(query, rich = !local) }
        history += Message(Role.User, listOf(Part.Text(text)))
        val allTools = availableTools()
        // Con el cerebro del móvil, los mensajes solo se envían con palabras que ha dicho el usuario
        // (o tras confirmarlos): un modelo pequeño a veces se los inventa.
        tools.strictMessages = local
        tools.userSaid = listOf(query) + history.asReversed().asSequence()
            .filter { it.role == Role.User && it.parts.all { p -> p is Part.Text } }
            .drop(1).take(2)
            .map { m -> m.parts.joinToString(" ") { (it as Part.Text).text }.substringAfter("Petición: ") }
            .toList()
        var lastResults: List<Part.Result> = emptyList()
        // Las herramientas usadas: si era una orden sencilla, se apunta lo que ha tardado (para el diagnóstico).
        val used = ArrayList<String>()
        // La primera vez (o tras un rato sin usarlo) el cerebro del móvil tarda unos segundos en cargarse.
        var waking = local && !graph.brain.loaded
        if (waking) addStep(id, "Despierto el cerebro del móvil")
        var nudged = false
        // Una sola orden (sin «y…», «luego»…): en cuanto está hecha, se contesta.
        val single = LocalIntents.simple(LocalSearch.normalize(query))
        // En una conversación por voz, la respuesta se empieza a decir en cuanto está escrita la primera frase.
        val aloud = speaksAloud(id)
        var round = 0
        while (round < MAX_ROUNDS) {
            val system = if (local) localSystem() else cloudSystem()
            val prefix = (system + "|" + allTools.joinToString(",") { it.name }).hashCode()
            if (prefix != lastPrefix) {
                if (lastPrefix != 0) dropThinking()
                lastPrefix = prefix
            }
            val maxTokens = if (local) 320 else 1024
            val stream = if (aloud) SentenceStream { sentence -> graph.talk.speakAhead(id, sentence) } else null
            // Lo que va escribiendo se ve ya en Monso (y se va diciendo, si es por voz).
            val reply = try {
                provider.stream(system, history.toList(), allTools, fastModel(cfg), maxTokens) { text ->
                    stream?.update(text)
                    showDraft(id, text)
                }
            } catch (e: AiException) {
                // Sin conexión (o la nube caída) a la primera: contesta el cerebro del móvil, si está de reserva.
                val backup = if (!local && e.unreachable && round == 0 && stream?.spoken.isNullOrBlank()) reserve(cfg) else null
                if (backup == null) throw e
                android.util.Log.i("MonsoNube", "Sin respuesta de la nube (${e.message}): contesta el cerebro del móvil")
                provider = backup
                local = true
                tools.strictMessages = true
                if (!graph.brain.loaded) {
                    waking = true
                    addStep(id, "Sin conexión: despierto el cerebro del móvil")
                }
                continue
            }
            if (stream != null) spokenAhead[id] = stream.spoken.trim()
            if (waking) {
                endStep(id, true)
                waking = false
            }
            history += Message(Role.Assistant, reply.parts)
            val calls = reply.calls
            if (calls.isEmpty()) {
                // Un modelo pequeño a veces dice «Pongo la alarma a las 8» sin hacerlo: se le pide una vez que lo haga.
                if (local && !nudged && lastResults.isEmpty() && LocalIntents.claimsAction(reply.text)) {
                    nudged = true
                    history += Message(Role.User, listOf(Part.Text("Aún no lo has hecho: usa la herramienta que lo hace.")))
                    round++
                    continue
                }
                if (local && single) noteSlow(query, used, now)
                // Si tras usar herramientas no dice nada, se cuenta lo que han hecho («Alarma puesta a las 7:00.»).
                return reply.text.ifBlank { lastResults.joinToString(" ") { it.content }.ifBlank { "Hecho." } }
            }
            val results = ArrayList<Part>()
            // Por si otra petición empezó mientras esta esperaba su turno (la pregunta «¿a cuál?» es de esta).
            tools.currentRun = id
            for (call in calls) {
                used += call.name
                val label = tools.describe(call)
                addStep(id, label)
                val out = if (call.name == ToolBox.SCREEN_TOOL) {
                    runScreenAgent(id, call.args.argString("tarea").orEmpty(), provider, cfg)
                } else {
                    runCatching { withContext(Dispatchers.IO) { tools.execute(call) } }
                        .getOrElse { e -> if (e is CancellationException) throw e else ToolOutput("Error: ${e.message}", true) }
                }
                endStep(id, !out.error)
                if (!out.error) addLog(label)
                results += Part.Result(call.id, call.name, out.text, isError = out.error)
            }
            history += Message(Role.User, results)
            lastResults = results.filterIsInstance<Part.Result>()
            // «¿A cuál de las Lauras?»: la pregunta va directa al usuario, para que el modelo no elija por su cuenta.
            if (tools.pendingContact?.runId == id) {
                val answer = lastResults.joinToString(" ") { it.content.trim() }
                history += Message(Role.Assistant, listOf(Part.Text(answer)))
                return answer
            }
            // Una orden sencilla ya hecha se contesta al momento con lo que ha pasado, sin esperar a que el modelo lo
            // cuente (con cualquier IA: es una vuelta menos). Lo leerá junto con la próxima petición.
            if (single && calls.all { it.name in ToolBox.DIRECT } && lastResults.none { it.isError }) {
                val answer = lastResults.joinToString(" ") { it.content.trim() }.ifBlank { "Hecho." }
                history += Message(Role.Assistant, listOf(Part.Text(answer)))
                if (local) noteSlow(query, used, now)
                return answer
            }
            round++
        }
        return "Lo dejo aquí: me estaba costando terminarlo en pocos pasos."
    }

    /** Una orden sencilla que ha tenido que hacer el cerebro: se apunta, para que la próxima vez vaya al momento. */
    private suspend fun noteSlow(query: String, used: List<String>, started: Long) {
        if (used.isEmpty()) return
        val millis = System.currentTimeMillis() - started
        android.util.Log.i("MonsoLento", "Por el cerebro: ${used.distinct()} en $millis ms")
        withContext(Dispatchers.IO) { SlowOrders.note(context, query, used, millis) }
    }

    private suspend fun runScreenAgent(id: Long, task: String, provider: AiProvider, cfg: AiConfig): ToolOutput {
        if (task.isBlank()) return ToolOutput("Falta describir la tarea.", true)
        val service = MonsoAccessibility.instance
            ?: return ToolOutput("Para usar otras apps necesito el servicio de accesibilidad de Monso; el usuario puede activarlo en Personalizar › Monso.", true)
        closeUi()
        service.showAgent("Monso · empezando") { stop(id) }
        val outcome = graph.agent.run(task, provider, agentModel(cfg), cfg.screenshots) { step ->
            addStep(id, step)
            endStep(id, true)
            service.showAgent("Monso · $step") { stop(id) }
        }
        service.hideAgent()
        if (outcome.ok) addLog("En pantalla: " + outcome.summary)
        return ToolOutput(outcome.summary, !outcome.ok)
    }

    /**
     * Las instrucciones de Claude y Gemini. Van siempre iguales (lo del momento va en el contexto de cada petición),
     * así el servicio las tiene en caché y no las relee: contesta antes y cuesta menos.
     */
    private fun cloudSystem(): String {
        val canControl = MonsoAccessibility.instance != null
        return buildString {
            appendLine("Eres Monso, el asistente que vive en el móvil Android del usuario (un POCO X7 Pro con HyperOS) y lo maneja por él.")
            appendLine("Hablas en español de España, cercano, natural y muy breve: una o dos frases. Lo que dices se lee en voz alta, así que nada de markdown, listas ni emojis salvo que te pidan una lista.")
            appendLine("Actúas con las herramientas directamente, sin pedir confirmación, porque el usuario te deja hacerlo todo menos pagar.")
            appendLine()
            appendLine("Las peticiones pueden empezar con un bloque «Contexto» que añade el móvil (la fecha y la hora, el tiempo, el espacio, los objetivos, la agenda, la música, la app de delante y los avisos numerados) y después la «Petición» del usuario. Usa el contexto cuando haga falta, pero no lo repitas. Si una petición llega sin contexto, sigue valiendo el último.")
            appendLine()
            appendLine("Reglas:")
            appendLine("- Si una herramienta puede hacer lo que pide, úsala enseguida. Para contestar a alguien que tiene un aviso con «se puede responder», usa responder_aviso con el número del aviso.")
            if (canControl) {
                appendLine("- Para tareas dentro de otras apps sin herramienta propia, usa controlar_pantalla con una descripción completa de la tarea.")
            } else {
                appendLine("- controlar_pantalla no está disponible porque el servicio de accesibilidad está apagado; si hace falta, dile al usuario que lo active en Personalizar › Monso.")
            }
            appendLine("- Copia los nombres y el texto de los mensajes tal cual los dice el usuario, sin añadir saludos. Si no ha dicho qué poner, pregúntaselo.")
            appendLine("- No preguntes lo que puedes decidir tú («pon música» es reproducir). Si falta un dato imprescindible (a qué hora, a quién), pregúntalo en una sola frase.")
            appendLine("- Las fechas para las herramientas van en formato AAAA-MM-DD HH:MM y en hora local (la del contexto).")
            appendLine("- Tras usar herramientas, di en una frase lo que has hecho; si algo ha fallado, dilo tal cual.")
            appendLine("- A las preguntas generales y a la charla contesta tú, con lo que sabes y sin herramientas. Busca en internet solo lo que cambia (noticias, resultados, precios, horarios) o si te lo piden.")
            appendLine("- No saludes ni termines con preguntas como «¿algo más?»: el usuario ya te dirá.")
            appendLine("- Nunca hagas pagos, compras, transferencias, Bizum ni suscripciones, y nunca uses apps de banca o pagos: eso lo hace el usuario.")
        }
    }

    private var lastContext: String? = null
    private var lastContextAt = 0L
    private var turnsWithoutContext = 0

    /**
     * «Contexto: …» + «Petición: …», con el mismo formato que prueba tools/cerebro/banco.py. [rich]: más detalle (para
     * Claude y Gemini, que leen rápido): objetivos, más eventos y avisos y el tiempo de mañana.
     */
    private fun withMoment(query: String, rich: Boolean): String {
        val block = momentContext(rich)
        val now = System.currentTimeMillis()
        val withoutClock = block.substringAfter('\n', "")
        val previous = lastContext
        // Si nada importante ha cambiado y es poco después, la petición va sola (pero cada pocas
        // peticiones se repite, porque el historial se recorta y podría perderse).
        if (previous != null && previous == withoutClock && now - lastContextAt < 5 * 60_000L && turnsWithoutContext < 4) {
            turnsWithoutContext++
            return query
        }
        lastContext = withoutClock
        lastContextAt = now
        turnsWithoutContext = 0
        return "$block\n\nPetición: $query"
    }

    private fun momentContext(rich: Boolean): String {
        val c = graph.config.current
        val spanish = Locale.forLanguageTag("es-ES")
        val now = LocalDateTime.now()
        val lines = ArrayList<String>()
        lines += "Ahora es " + now.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy, HH:mm", spanish)) +
            (if (rich) " (zona ${ZoneId.systemDefault().id})" else "") + "."
        c.spaces.getOrNull(c.activeSpace)?.let { space ->
            val others = c.spaces.filter { it !== space }.map { it.name }
            lines += "Espacio de inicio: ${space.name}" + (if (others.isNotEmpty()) " (hay también ${others.joinToString(", ")})" else "") +
                (if (graph.focus.isActive()) ", con la concentración en marcha" else "") + "."
        }
        if (rich) {
            val goals = graph.goalsToday()
            lines += if (goals.isEmpty()) "Objetivos de hoy: ninguno." else "Objetivos de hoy: " + goals.joinToString("; ") { (if (it.done) "hecho: " else "pendiente: ") + it.text } + "."
        }
        val events = graph.calendar.upcoming(if (rich) 4 else 1)
        if (rich && events.size > 1) {
            lines += "Próximos eventos: " + events.joinToString("; ") { e ->
                val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.begin), ZoneId.systemDefault())
                t.format(DateTimeFormatter.ofPattern("EEEE d 'a las' HH:mm", spanish)) + ": ${e.title}"
            } + "."
        } else {
            events.firstOrNull()?.let { e ->
                val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.begin), ZoneId.systemDefault())
                lines += "Próximo evento: " + t.format(DateTimeFormatter.ofPattern("EEEE d 'a las' HH:mm", spanish)) + ": ${e.title}."
            }
        }
        graph.weather.weather.value?.let { w ->
            lines += "Tiempo: ${w.temp}°, ${weatherLabel(w.code).lowercase()} (máx. ${w.max}°, mín. ${w.min}°" +
                (w.rain?.let { ", $it % de lluvia" } ?: "") + ")" + (if (rich) w.place?.let { " en $it" } ?: "" else "") + "."
            if (rich) {
                w.tomorrow?.let { t ->
                    lines += "Mañana: ${weatherLabel(t.code).lowercase().ifBlank { "sin datos" }}, de ${t.min}° a ${t.max}°" + (t.rain?.let { r -> ", $r % de lluvia" } ?: "") + "."
                }
            }
        }
        MediaHub.now.value?.let { m ->
            lines += "Suena: «${m.title}»" + (if (m.artist.isNotBlank()) " de ${m.artist}" else "") + (if (m.playing) "" else " (en pausa)") + "."
        }
        if (DeviceActions.headsetConnected(context)) lines += "Hay auriculares conectados."
        MonsoAccessibility.foreground.value?.takeIf { it != context.packageName }?.let { pkg -> lines += "App delante: ${graph.labelFor(pkg)}." }
        val notifications = tools.notificationLines(if (rich) 8 else 6)
        if (notifications.isEmpty()) {
            lines += "Avisos: ninguno."
        } else {
            lines += if (rich) "Avisos (los de banca y pagos no se muestran):" else "Avisos:"
            lines += notifications
        }
        return "Contexto:\n" + lines.joinToString("\n")
    }

    // ------------------------------------------------------------ estado de las peticiones

    private fun updateRun(id: Long, transform: (AssistantRun) -> AssistantRun) {
        runsState.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    private fun addStep(id: Long, text: String) {
        updateRun(id) { it.copy(steps = it.steps + RunStep(text, StepState.Doing)) }
        // En la burbuja de la conversación se ve qué está haciendo («Miro el tiempo»).
        if (graph.talk.busy) graph.talk.refreshBubble()
    }

    /** La respuesta a medio escribir, mientras el modelo sigue (no si es una llamada escrita como texto). */
    private fun showDraft(id: Long, text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || DRAFT_HIDDEN.containsMatchIn(clean)) return
        updateRun(id) { if (it.status == RunStatus.Running) it.copy(answer = clean) else it }
    }

    private fun endStep(id: Long, ok: Boolean) = updateRun(id) { run ->
        val steps = run.steps.toMutableList()
        val index = steps.indexOfLast { it.state == StepState.Doing }
        if (index >= 0) steps[index] = steps[index].copy(state = if (ok) StepState.Done else StepState.Failed)
        run.copy(steps = steps)
    }

    /** Si la respuesta a esta petición se va a decir en voz alta dentro de una conversación. */
    private fun speaksAloud(id: Long): Boolean {
        val voice = runsState.value.firstOrNull { it.id == id }?.viaVoice == true
        val speakCfg = graph.config.current.ai.speak
        return voice && (speakCfg == "always" || speakCfg == "voice")
    }

    private fun finish(id: Long, status: RunStatus, answer: String) {
        val ahead = spokenAhead.remove(id).orEmpty()
        var voice = false
        // Si ha preguntado «¿a cuál?», las opciones se enseñan en su respuesta para tocarlas.
        val choices = tools.pendingContact?.takeIf { it.runId == id && status == RunStatus.Done }?.labels.orEmpty()
        updateRun(id) { run ->
            voice = run.viaVoice
            run.copy(
                status = status,
                answer = answer,
                choices = choices,
                steps = run.steps.map { if (it.state == StepState.Doing) it.copy(state = if (status == RunStatus.Done) StepState.Done else StepState.Failed) else it },
            )
        }
        val speakCfg = graph.config.current.ai.speak
        val speak = speakCfg == "always" || (speakCfg == "voice" && voice)
        if (status == RunStatus.Stopped) {
            if (voice) graph.talk.stop()
        } else if (voice) {
            graph.talk.onAnswer(id, answer, ok = status == RunStatus.Done, speak = speak, ahead = ahead)
        } else if (speak) {
            speaker.speak(answer)
        }
        // Si no hay ninguna pantalla de Monso ni conversación en marcha, el resultado llega como aviso.
        if (visibleUis == 0 && status != RunStatus.Stopped && !graph.talk.busy && answer.isNotBlank()) {
            Notifier.post(context, Notifier.ASSISTANT, Notifier.ID_ASSISTANT, "Monso", answer)
        }
    }

    // ------------------------------------------------------------ registro

    private fun loadLog(): List<LogEntry> = runCatching {
        if (logFile.exists()) json.decodeFromString(logSerializer, logFile.readText()) else emptyList()
    }.getOrDefault(emptyList())

    private fun addLog(text: String) {
        val list = (listOf(LogEntry(System.currentTimeMillis(), text)) + logState.value).take(120)
        logState.value = list
        scope.launch(Dispatchers.IO) { runCatching { logFile.writeText(json.encodeToString(logSerializer, list)) } }
    }

    fun clearLog() {
        logState.value = emptyList()
        scope.launch(Dispatchers.IO) { runCatching { logFile.delete() } }
    }

    // ------------------------------------------------------------ resumen de avisos

    private var summaryKeys: Set<String> = emptySet()
    private var summaryAt = 0L
    private var summaryJob: Job? = null

    /** Pide a la IA un resumen corto de los avisos cuando cambian (como mucho cada minuto y medio). */
    fun refreshSummary(items: List<NotifItem>) {
        val cfg = graph.config.current.ai
        val provider = provider(cfg)
        if (!cfg.summary || provider == null || LocalBrain.isLocal(provider)) {
            summaryState.value = null
            return
        }
        val relevant = items.filter { !graph.isProtected(it.packageName) }.take(25)
        if (relevant.isEmpty()) {
            summaryJob?.cancel()
            summaryKeys = emptySet()
            summaryState.value = null
            return
        }
        val keys = relevant.map { it.key + "#" + it.text.hashCode() }.toSet()
        if (keys == summaryKeys) return
        // Si ya no está alguno de los avisos de los que habla el resumen (descartado o leído), deja de verse ya: antes
        // seguía hasta minuto y medio hablando de algo que ya no estaba. Mientras, se ven los avisos tal cual.
        val ids = relevant.map { it.key }.toSet()
        if (summaryState.value != null && summaryKeys.any { it.substringBeforeLast('#') !in ids }) summaryState.value = null
        summaryJob?.cancel()
        summaryJob = scope.launch {
            val wait = (summaryAt + 90_000L - System.currentTimeMillis()).coerceAtLeast(1_500L)
            delay(wait)
            val now = System.currentTimeMillis()
            val lines = relevant.joinToString("\n") { n ->
                "• ${graph.labelFor(n.packageName)} — ${n.title}: ${n.text.take(160)} (hace ${((now - n.time) / 60_000L).coerceAtLeast(0)} min)"
            }
            val reply = runCatching {
                provider.complete(SUMMARY_SYSTEM, listOf(Message(Role.User, listOf(Part.Text(lines)))), emptyList(), fastModel(cfg), 200)
            }.getOrNull() ?: return@launch
            summaryAt = System.currentTimeMillis()
            summaryKeys = keys
            val text = reply.text.trim().trim('"')
            summaryState.value = text.takeIf { it.isNotBlank() && !it.startsWith("Nada importante", ignoreCase = true) }
        }
    }

    private companion object {
        private val DRAFT_HIDDEN = Regex("[{}]|<\\||\\|>|```")

        /** Botones de pago, que Monso nunca toca. */
        val PAYMENT = Regex(
            "\\b(pagar|pago|comprar|compra ahora|confirmar (el )?pedido|realizar (el )?pedido|tramitar (el )?pedido|finalizar (la )?compra|" +
                "suscribirme|suscribirse|pay|buy now|checkout|place order|subscribe|bizum|transferir|enviar dinero)\\b",
            RegexOption.IGNORE_CASE,
        )

        /** Órdenes que se hacen sin esperar a que acabe el reconocimiento de voz (ver [isInstant]). */
        val INSTANT = setOf(
            "interruptor", "no_molestar", "modo_sonido", "accion_sistema", "linterna", "musica", "estado_movil", "el_tiempo",
            "leer_avisos", "abrir_app", "brillo", "volumen",
        )
        const val MAX_ROUNDS = 8
        /** Cuánto se espera la respuesta a «¿a cuál?» (después, «la segunda» ya no se toma como respuesta). */
        const val CHOICE_MS = 3 * 60_000L
        const val MAX_HISTORY = 36
        /** Proveedores en la nube (con el cerebro del móvil de reserva). */
        val CLOUD = setOf("anthropic", "gemini")
        /** La caché de Claude dura 5 minutos: se vuelve a calentar como mucho cada 4. */
        const val WARM_MS = 4 * 60_000L
        val SUMMARY_SYSTEM = """
            Resumes los avisos del móvil del usuario para mostrarlos en su pantalla de inicio.
            Responde en español de España, en una o dos frases y como mucho 180 caracteres, sin saludos, sin comillas y sin markdown.
            Empieza por lo más importante o urgente: mensajes de personas, citas, entregas, llamadas perdidas.
            Ignora promociones y novedades de redes sociales, salvo mensajes directos.
            Si no hay nada importante, responde exactamente: Nada importante.
        """.trimIndent()
    }
}
