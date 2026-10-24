package com.monso.launcher.brain

import android.content.Context
import android.os.Build
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.google.ai.edge.litertlm.ToolCall
import com.monso.launcher.BuildConfig
import com.monso.launcher.ai.AiException
import com.monso.launcher.ai.AiProvider
import com.monso.launcher.ai.Message
import com.monso.launcher.ai.Part
import com.monso.launcher.ai.Reply
import com.monso.launcher.ai.Role
import com.monso.launcher.ai.Tool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import com.google.ai.edge.litertlm.Message as LiteMessage
import com.google.ai.edge.litertlm.tool as liteTool

/** Cómo está el cerebro del móvil ahora mismo. */
sealed interface BrainStatus {
    data object Off : BrainStatus
    data object Loading : BrainStatus
    data class Ready(val gpu: Boolean) : BrainStatus
    data class Failed(val message: String) : BrainStatus
}

/**
 * El cerebro de Monso dentro del móvil, sin internet ni IA de pago: Gemma 4 con LiteRT-LM.
 *
 * Se carga cuando hace falta (con la GPU si se puede), mantiene viva la conversación para no
 * releer lo ya dicho y se descarga de la memoria tras unos minutos sin uso.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LocalBrain(private val context: Context, private val scope: CoroutineScope) {
    val model = BrainModel(context, scope)

    private val status = MutableStateFlow<BrainStatus>(BrainStatus.Off)
    val statuses: StateFlow<BrainStatus> = status.asStateFlow()

    /** Todo lo del motor pasa por un único hilo: LiteRT-LM no admite dos peticiones a la vez. */
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val lock = Mutex()
    private val prefs = context.getSharedPreferences("cerebro", Context.MODE_PRIVATE)
    @Volatile private var engine: Engine? = null
    @Volatile private var onGpu = false
    /** Forzar el formato de las llamadas a herramientas (se apaga si da problemas en este móvil). */
    @Volatile private var constrained = true
    /** Conversaciones vivas por instrucciones (la del asistente y la del agente que usa apps). */
    private val chats = LinkedHashMap<String, Chat>(4, 0.75f, true)
    private var idle: Job? = null
    private val ids = AtomicLong()

    /** Una conversación del motor y los mensajes que ya ha leído (para mandarle solo lo nuevo). */
    private class Chat(
        val conversation: Conversation,
        val key: String,
        var sent: List<Message>,
        val toolNames: Set<String>,
        var dirty: Boolean = false,
    )

    fun provider(): AiProvider? = if (model.isReady()) Provider(this) else null

    /** Carga el motor y lee las instrucciones por adelantado, para que la primera respuesta llegue antes. */
    fun prepare(system: String, tools: List<Tool>) {
        if (!model.isReady()) return
        scope.launch {
            runCatching {
                lock.withLock {
                    withContext(worker) {
                        val key = keyOf(system, tools)
                        val current = chats[key]
                        if (current != null && !current.dirty) return@withContext
                        val e = ensureEngine()
                        current?.let { closeChat(key) }
                        newChat(e, key, system, tools, emptyList(), prefill = true)
                    }
                }
            }.onFailure { Log.w(TAG, "No se ha podido preparar el cerebro", it) }
            scheduleIdle()
        }
    }

    /**
     * [thinking]: si no es null, piensa antes de responder (más lento, más acertado), con ese máximo de
     * fichas para pensar (-1: sin máximo propio, solo el de [maxTokens], que lo incluye).
     */
    suspend fun complete(system: String, messages: List<Message>, tools: List<Tool>, maxTokens: Int, thinking: Int? = null): Reply {
        if (messages.isEmpty()) return Reply(emptyList(), null)
        idle?.cancel()
        try {
            return lock.withLock {
                withContext(worker) {
                    var attempt = 0
                    var result: Reply? = null
                    while (result == null) {
                        attempt++
                        val e = ensureEngine()
                        val key = keyOf(system, tools) + (thinking?.let { "|piensa$it" } ?: "")
                        val existing = chats[key]
                        val fits = existing != null && !existing.dirty &&
                            messages.size == existing.sent.size + 1 && messages.subList(0, existing.sent.size) == existing.sent &&
                            existing.conversation.getTokenCount() < MAX_TOKENS * 3 / 4
                        val chatNow = if (fits) {
                            existing
                        } else {
                            if (existing != null) closeChat(key)
                            newChat(e, key, system, tools, trim(messages.dropLast(1)), prefill = false, thinking = thinking)
                        }
                        try {
                            val reply = send(chatNow, toLite(messages.last()), maxTokens)
                            chatNow.sent = messages + Message(Role.Assistant, reply.parts)
                            result = reply
                        } catch (failure: AiException) {
                            // Si falla pensando, se reintenta: primero con el procesador en vez de la GPU,
                            // y después sin forzar el formato de las llamadas a herramientas.
                            Log.w(TAG, "Fallo pensando (intento $attempt, gpu=$onGpu, restringido=$constrained)", failure)
                            when {
                                attempt >= 3 -> throw failure
                                onGpu -> {
                                    markGpuFailed()
                                    closeAll()
                                }
                                constrained -> {
                                    constrained = false
                                    chats.keys.toList().forEach { closeChat(it) }
                                }
                                else -> throw failure
                            }
                        }
                    }
                    result ?: throw AiException("El cerebro del móvil no ha respondido.")
                }
            }
        } finally {
            scheduleIdle()
        }
    }

    /** Libera la memoria (unos 2 GB). Espera a que termine lo que esté haciendo. */
    fun release() {
        idle?.cancel()
        scope.launch {
            lock.withLock { withContext(worker) { closeAll() } }
        }
    }

    /** Libera la memoria solo si ahora mismo no está pensando. */
    fun releaseIfIdle() {
        if (engine == null || lock.isLocked) return
        release()
    }

    val loaded: Boolean get() = engine != null

    // ------------------------------------------------------------ motor

    private fun ensureEngine(): Engine {
        engine?.let { return it }
        if (!model.isReady()) throw AiException("El cerebro del móvil no está descargado: descárgalo en Personalizar › Monso.")
        status.value = BrainStatus.Loading
        model.cacheDir.mkdirs()
        // Si la última vez el móvil se cerró mientras cargaba con la GPU, esta vez se usa el procesador.
        if (prefs.getBoolean(KEY_GPU_LOADING, false)) {
            prefs.edit().putBoolean(KEY_GPU_LOADING, false).commit()
            markGpuFailed()
        }
        val speculative = SPECULATIVE && runCatching {
            ModelInfo.from(model.file.absolutePath).use { (it as? ModelInfo.Llm)?.hasSpeculativeDecodingSupport() == true }
        }.getOrDefault(false)
        var created: Engine? = null
        var gpu = false
        // En el emulador no hay GPU de verdad (sería un WebGPU por software, lentísimo).
        if (!gpuFailed() && !isEmulator()) {
            prefs.edit().putBoolean(KEY_GPU_LOADING, true).commit()
            try {
                created = create(Backend.GPU(), speculative)
                gpu = true
            } catch (e: Throwable) {
                Log.w(TAG, "La GPU no ha podido con el modelo; uso el procesador", e)
                markGpuFailed()
            } finally {
                prefs.edit().putBoolean(KEY_GPU_LOADING, false).commit()
            }
        }
        if (created == null) {
            created = try {
                create(Backend.CPU(threadCount = CPU_THREADS), speculative)
            } catch (e: Throwable) {
                status.value = BrainStatus.Failed("No se ha podido cargar: ${e.message ?: e.javaClass.simpleName}")
                throw AiException("El cerebro del móvil no ha podido arrancar: ${e.message ?: e.javaClass.simpleName}")
            }
        }
        engine = created
        onGpu = gpu
        status.value = BrainStatus.Ready(gpu)
        return created
    }

    /** La GPU falló con esta versión de Monso: se usa el procesador hasta la siguiente versión. */
    private fun gpuFailed(): Boolean = prefs.getInt(KEY_GPU_FAILED_AT, -1) == BuildConfig.VERSION_CODE

    private fun markGpuFailed() {
        prefs.edit().putInt(KEY_GPU_FAILED_AT, BuildConfig.VERSION_CODE).commit()
    }

    private fun isEmulator(): Boolean =
        Build.FINGERPRINT.startsWith("generic") || Build.FINGERPRINT.contains("emulator") ||
            Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish") || Build.PRODUCT.contains("sdk")

    @OptIn(ExperimentalApi::class)
    private fun create(backend: Backend, speculative: Boolean): Engine {
        val config = EngineConfig(
            modelPath = model.file.absolutePath,
            backend = backend,
            maxNumTokens = MAX_TOKENS,
            cacheDir = model.cacheDir.absolutePath,
        )
        ExperimentalFlags.enableSpeculativeDecoding = speculative
        try {
            return Engine(config).also { it.initialize() }
        } finally {
            ExperimentalFlags.enableSpeculativeDecoding = null
        }
    }

    @OptIn(ExperimentalApi::class)
    private fun config(system: String, tools: List<Tool>, history: List<Message>, prefill: Boolean, thinking: Int? = null): ConversationConfig {
        // Obliga al modelo a escribir llamadas a herramientas válidas (nombres y datos que existen).
        ExperimentalFlags.enableConversationConstrainedDecoding = constrained
        return ConversationConfig(
            systemInstruction = Contents.of(system),
            initialMessages = history.map(::toLite),
            tools = tools.map { liteTool(JsonTool(it)) },
            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
            automaticToolCalling = false,
            prefillPrefaceOnInit = prefill,
            thinkingConfig = thinking?.let { ThinkingConfig(enableThinking = true, thinkingTokenBudget = it) },
        )
    }

    private suspend fun send(chat: Chat, message: LiteMessage, maxTokens: Int): Reply = suspendCancellableCoroutine { cont ->
        val text = StringBuilder()
        val calls = ArrayList<ToolCall>()
        cont.invokeOnCancellation {
            chat.dirty = true
            runCatching { chat.conversation.cancelProcess() }
        }
        try {
            chat.conversation.sendMessageAsync(
                message,
                object : MessageCallback {
                    override fun onMessage(message: LiteMessage) {
                        message.contents.contents.forEach { if (it is Content.Text) text.append(it.text) }
                        calls += message.toolCalls
                    }

                    override fun onDone() {
                        if (cont.isActive) cont.resume(toReply(text.toString(), calls, chat.toolNames))
                    }

                    override fun onError(throwable: Throwable) {
                        chat.dirty = true
                        Log.w(TAG, "Error del motor", throwable)
                        if (cont.isActive) cont.resumeWithException(AiException("El cerebro del móvil ha fallado (${short(throwable)})."))
                    }
                },
                maxOutputToken = maxTokens.coerceIn(32, MAX_OUTPUT),
            )
        } catch (e: Exception) {
            chat.dirty = true
            Log.w(TAG, "Error del motor", e)
            if (cont.isActive) cont.resumeWithException(AiException("El cerebro del móvil ha fallado (${short(e)})."))
        }
    }

    /** Lo esencial de un error del motor, sin las rutas de su código («Status Code: 4» → «código 4»). */
    private fun short(e: Throwable): String {
        val text = e.message.orEmpty()
        Regex("Status Code: (\\d+)").find(text)?.let { return "código " + it.groupValues[1] }
        return text.lineSequence().firstOrNull()?.take(80)?.ifBlank { null } ?: e.javaClass.simpleName
    }

    private fun scheduleIdle() {
        idle?.cancel()
        idle = scope.launch {
            delay(IDLE_MS)
            lock.withLock { withContext(worker) { closeAll() } }
        }
    }

    private fun newChat(e: Engine, key: String, system: String, tools: List<Tool>, history: List<Message>, prefill: Boolean, thinking: Int? = null): Chat {
        while (chats.size >= MAX_CHATS) closeChat(chats.keys.first())
        val conversation = try {
            e.createConversation(config(system, tools, history, prefill, thinking))
        } catch (first: Exception) {
            // Por si el motor no admite otra conversación a la vez: se cierran las demás y se reintenta.
            if (chats.isEmpty()) throw first
            chats.keys.toList().forEach { closeChat(it) }
            e.createConversation(config(system, tools, history, prefill, thinking))
        }
        return Chat(conversation, key, history, tools.map { it.name }.toSet()).also { chats[key] = it }
    }

    private fun closeChat(key: String) {
        val c = chats.remove(key) ?: return
        // Si se paró a medias, se da un momento al motor para soltarla antes de borrarla.
        if (c.dirty) Thread.sleep(200)
        runCatching { c.conversation.close() }
    }

    private fun closeAll() {
        chats.keys.toList().forEach { closeChat(it) }
        engine?.let { runCatching { it.close() } }
        engine = null
        status.value = BrainStatus.Off
    }

    // ------------------------------------------------------------ conversiones

    private fun keyOf(system: String, tools: List<Tool>) = system.hashCode().toString() + "|" + tools.joinToString(",") { it.name }

    /** Si hay que empezar de nuevo, solo se queda lo último y siempre desde una petición del usuario. */
    private fun trim(history: List<Message>): List<Message> {
        if (history.size <= KEEP_MESSAGES) return history
        var list = history.takeLast(KEEP_MESSAGES)
        while (list.isNotEmpty() && !(list.first().role == Role.User && list.first().parts.all { it is Part.Text })) list = list.drop(1)
        return list
    }

    private fun toLite(m: Message): LiteMessage = when (m.role) {
        Role.User -> {
            val results = m.parts.filterIsInstance<Part.Result>()
            if (results.isNotEmpty()) {
                LiteMessage.tool(
                    Contents.of(
                        results.map { r -> Content.ToolResponse(r.name, mapOf((if (r.isError) "error" else "resultado") to r.content.ifBlank { "Hecho." })) },
                    ),
                )
            } else {
                LiteMessage.user(m.parts.filterIsInstance<Part.Text>().joinToString("\n") { it.text })
            }
        }
        Role.Assistant -> {
            val text = m.parts.filterIsInstance<Part.Text>().joinToString("\n") { it.text }
            val calls = m.parts.filterIsInstance<Part.Call>().map { ToolCall(it.name, toMap(it.args)) }
            if (text.isBlank()) LiteMessage.model(toolCalls = calls) else LiteMessage.model(Contents.of(text), calls)
        }
    }

    private fun toReply(text: String, rawCalls: List<ToolCall>, toolNames: Set<String>): Reply {
        val parts = ArrayList<Part>()
        var clean = text.trim()
        var calls = rawCalls
        // Llamada escrita como texto («tocar{elemento:3}»): se rescata.
        if (calls.isEmpty()) {
            GemmaCalls.parse(clean, toolNames)?.let { (name, args) ->
                calls = listOf(ToolCall(name, args))
                clean = ""
            }
        }
        if (clean.isNotEmpty()) parts += Part.Text(clean)
        calls.forEach { c -> parts += Part.Call("monso_${ids.incrementAndGet()}", c.name, toJson(c.arguments) as? JsonObject ?: JsonObject(emptyMap())) }
        return Reply(parts, if (calls.isEmpty()) "end_turn" else "tool_use")
    }

    private fun toMap(o: JsonObject): Map<String, Any?> = o.mapValues { (_, v) -> fromJson(v) }

    private fun fromJson(v: JsonElement): Any? = when (v) {
        is JsonNull -> null
        is JsonPrimitive -> if (v.isString) v.content else v.booleanOrNull ?: v.longOrNull ?: v.doubleOrNull ?: v.content
        is JsonObject -> toMap(v)
        is JsonArray -> v.map { fromJson(it) }
    }

    private fun toJson(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is String -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Int, is Long -> JsonPrimitive((v as Number).toLong())
        is Number -> v.toDouble().let { d -> if (d == Math.floor(d) && !d.isInfinite()) JsonPrimitive(d.toLong()) else JsonPrimitive(d) }
        is Map<*, *> -> JsonObject(v.entries.associate { (k, value) -> k.toString() to toJson(value) })
        is Iterable<*> -> JsonArray(v.map { toJson(it) })
        is com.google.gson.JsonElement -> toJson(gson(v))
        else -> JsonPrimitive(v.toString())
    }

    private fun gson(v: com.google.gson.JsonElement): Any? = when {
        v.isJsonNull -> null
        v.isJsonPrimitive -> v.asJsonPrimitive.let { p -> if (p.isBoolean) p.asBoolean else if (p.isNumber) p.asNumber else p.asString }
        v.isJsonArray -> v.asJsonArray.map { gson(it) }
        else -> v.asJsonObject.entrySet().associate { it.key to gson(it.value) }
    }

    /** Una herramienta de Monso tal como la ve LiteRT-LM. La ejecuta Monso, no el motor. */
    private class JsonTool(private val tool: Tool) : OpenApiTool {
        override fun getToolDescriptionJsonString(): String = JsonObject(
            mapOf(
                "name" to JsonPrimitive(tool.name),
                "description" to JsonPrimitive(tool.description),
                "parameters" to tool.parameters,
            ),
        ).toString()

        override fun execute(paramsJsonString: String): String = "{}"
    }

    private class Provider(private val brain: LocalBrain) : AiProvider {
        override val name = "Monso en el móvil"
        /** model «pensar:256» pide pensar antes de responder (lo usa el agente que maneja apps). */
        override suspend fun complete(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int): Reply =
            brain.complete(system, messages, tools, maxTokens, model.takeIf { it.startsWith(THINK) }?.removePrefix(THINK)?.toIntOrNull())
        override suspend fun models(): List<String> = listOf(BrainModel.FILE_NAME)
    }

    companion object {
        private const val TAG = "MonsoCerebro"
        const val MAX_TOKENS = 8192
        private const val MAX_OUTPUT = 640
        private const val KEEP_MESSAGES = 12
        private const val MAX_CHATS = 2
        private const val CPU_THREADS = 4
        private const val IDLE_MS = 4 * 60_000L
        private const val KEY_GPU_LOADING = "gpu_loading"
        private const val KEY_GPU_FAILED_AT = "gpu_failed_at"
        /** Decodificación especulativa (más rápida): apagada hasta probarla con las herramientas. */
        private const val SPECULATIVE = false

        fun isLocal(provider: AiProvider?): Boolean = provider is Provider

        /** Prefijo del «modelo» para pedir que piense: «pensar:256». */
        const val THINK = "pensar:"
    }
}
