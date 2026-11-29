package com.monso.launcher.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException

/** Trozos de un mensaje: texto, imagen, llamada a herramienta, su resultado o lo que el modelo pensó. */
sealed interface Part {
    data class Text(val text: String, val raw: JsonObject? = null) : Part
    data class Image(val mime: String, val base64: String) : Part
    data class Call(val id: String, val name: String, val args: JsonObject, val raw: JsonObject? = null) : Part
    data class Result(
        val callId: String,
        val name: String,
        val content: String,
        val image: Image? = null,
        val isError: Boolean = false,
    ) : Part

    /**
     * Lo que Claude pensó antes de responder (un bloque «thinking» o «redacted_thinking», tal cual): no se enseña,
     * pero hay que devolvérselo sin tocar en la conversación. Los demás proveedores lo ignoran.
     */
    data class Thinking(val raw: JsonObject) : Part
}

enum class Role { User, Assistant }

data class Message(val role: Role, val parts: List<Part>)

data class Tool(val name: String, val description: String, val parameters: JsonObject)

data class Reply(val parts: List<Part>, val stopReason: String?) {
    val text: String get() = parts.filterIsInstance<Part.Text>().joinToString("\n") { it.text }.trim()
    val calls: List<Part.Call> get() = parts.filterIsInstance<Part.Call>()
}

/** [unreachable]: no se ha podido hablar con el servicio (sin conexión, caído o saturado): solo quedan las órdenes al momento. */
class AiException(message: String, val unreachable: Boolean = false) : Exception(message)

interface AiProvider {
    val name: String
    suspend fun complete(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int): Reply

    /**
     * Como [complete], pero pasa a [onText] todo el texto escrito hasta el momento según lo va escribiendo
     * (para empezar a decirlo en voz alta antes de que acabe). Si el proveedor no sabe, lo da al final.
     */
    suspend fun stream(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int, onText: (String) -> Unit): Reply =
        complete(system, messages, tools, model, maxTokens)

    /** Se prepara para contestar antes (abre la conexión y deja leídas las instrucciones). Si falla, no pasa nada. */
    suspend fun warm(system: String, tools: List<Tool>, model: String) = Unit

    suspend fun models(): List<String>
}

internal val AiJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

internal fun JsonObject.str(key: String): String = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

internal fun friendlyError(provider: String, e: HttpError): AiException {
    val message = runCatching {
        val root = AiJson.parseToJsonElement(e.body).jsonObject
        root["error"]?.jsonObject?.str("message")
    }.getOrNull()
    val hint = when (e.code) {
        400 -> "la petición no es válida"
        401, 403 -> "la clave no es válida o no tiene permiso"
        404 -> "ese modelo no existe; elige otro en Personalizar › Monso"
        429 -> "has llegado al límite de uso; prueba en un rato"
        529 -> "está saturado; prueba en un rato"
        in 500..599 -> "el servicio está caído; prueba en un rato"
        else -> "error ${e.code}"
    }
    // Caído o saturado: se trata como sin conexión (solo las órdenes al momento).
    val unreachable = e.code >= 500
    return AiException("$provider: $hint" + if (!message.isNullOrBlank()) " ($message)" else "", unreachable)
}

/** Llama al servicio y traduce sus errores (y la falta de conexión) a [AiException]. */
internal suspend fun <T> calling(provider: String, block: suspend () -> T): T = try {
    block()
} catch (e: HttpError) {
    throw friendlyError(provider, e)
} catch (e: IOException) {
    throw AiException("$provider: no hay conexión (${e.javaClass.simpleName}).", unreachable = true)
}

// ------------------------------------------------------------------ Anthropic (Claude)

class AnthropicProvider(private val key: String) : AiProvider {
    override val name = "Claude"
    private val headers get() = mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01")

    override suspend fun complete(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int): Reply {
        val body = AnthropicApi.body(system, messages, tools, model, maxTokens, stream = false)
        val response = calling(name) { Http.post(URL, body.toString(), headers) }
        return AnthropicApi.parse(AiJson.parseToJsonElement(response).jsonObject)
    }

    override suspend fun stream(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int, onText: (String) -> Unit): Reply {
        val body = AnthropicApi.body(system, messages, tools, model, maxTokens, stream = true)
        val reader = AnthropicStream()
        calling(name) {
            Http.stream(URL, body.toString(), headers) { _, data ->
                if (reader.feed(data)) runCatching { onText(reader.text) }
            }
        }
        return reader.reply()
    }

    /** Escribe en la caché las instrucciones y las herramientas (sin generar nada) y deja abierta la conexión. */
    override suspend fun warm(system: String, tools: List<Tool>, model: String) {
        val body = AnthropicApi.body(system, listOf(Message(Role.User, listOf(Part.Text("Hola")))), tools, model, 0, stream = false, warm = true)
        calling(name) { Http.post(URL, body.toString(), headers, readTimeoutMs = 20_000) }
    }

    override suspend fun models(): List<String> {
        val response = calling(name) { Http.get("https://api.anthropic.com/v1/models?limit=100", headers) }
        return AiJson.parseToJsonElement(response).jsonObject["data"]?.jsonArray.orEmpty()
            .mapNotNull { it.jsonObject.str("id").takeIf { id -> id.isNotBlank() } }
    }

    private companion object {
        const val URL = "https://api.anthropic.com/v1/messages"
    }
}

/** Cómo se pide y se lee una respuesta de Claude (aparte, para probarlo sin red). */
object AnthropicApi {
    /** Cuánto piensa cada modelo: nada en el rápido (para contestar al momento) y poco en el resto. */
    data class Thinking(val config: JsonObject?, val effort: String?, val adaptive: Boolean)

    private val DISABLED = buildJsonObject { put("type", "disabled") }
    private val EPHEMERAL = buildJsonObject { put("type", "ephemeral") }

    fun thinkingFor(model: String): Thinking {
        val m = model.lowercase()
        return when {
            // Haiku 5.5 piensa de serie: apagado contesta antes (para la voz), y con «low» se puede apagar.
            m.startsWith("claude-haiku-5") -> Thinking(DISABLED, "low", adaptive = false)
            // Sonnet 5.5 no deja apagarlo: piensa poco, solo si lo necesita.
            m.startsWith("claude-sonnet-5-5") -> Thinking(null, "low", adaptive = true)
            m.startsWith("claude-sonnet-5") -> Thinking(DISABLED, "low", adaptive = false)
            m.startsWith("claude-opus-5") || m.startsWith("claude-fable") || m.startsWith("claude-mythos") ->
                Thinking(null, "low", adaptive = true)
            m.startsWith("claude-opus-4-8") || m.startsWith("claude-opus-4-7") -> Thinking(null, "low", adaptive = false)
            else -> Thinking(null, null, adaptive = false)
        }
    }

    /**
     * La petición. Las instrucciones y herramientas van siempre igual y con marca de caché (así no se releen en cada
     * petición: contesta antes y cuesta menos); el final de la conversación lleva otra marca, para que la siguiente
     * petición de la misma conversación tampoco la relea. [warm]: solo escribe la caché (max_tokens 0).
     */
    fun body(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int, stream: Boolean, warm: Boolean = false): JsonObject {
        val thinking = thinkingFor(model)
        return buildJsonObject {
            put("model", model)
            put("max_tokens", if (warm) 0 else if (thinking.adaptive) maxOf(maxTokens, 2048) else maxTokens)
            if (stream && !warm) put("stream", true)
            thinking.config?.let { put("thinking", it) }
            thinking.effort?.let { effort -> putJsonObject("output_config") { put("effort", effort) } }
            if (system.isNotBlank()) {
                putJsonArray("system") {
                    addJsonObject {
                        put("type", "text")
                        put("text", system)
                        put("cache_control", EPHEMERAL)
                    }
                }
            }
            if (tools.isNotEmpty()) {
                putJsonArray("tools") {
                    for (t in tools) {
                        addJsonObject {
                            put("name", t.name)
                            put("description", t.description)
                            put("input_schema", t.parameters)
                        }
                    }
                }
            }
            val list = messages.filter { it.parts.any { p -> encodable(p) } }
            putJsonArray("messages") {
                list.forEachIndexed { i, m ->
                    val blocks = m.parts.filter { encodable(it) }.map { encode(it) }.toMutableList()
                    // La marca de caché, en el último trozo que la admite (no en lo pensado).
                    if (!warm && i == list.lastIndex) {
                        val at = blocks.indexOfLast { it.str("type") != "thinking" && it.str("type") != "redacted_thinking" }
                        if (at >= 0) blocks[at] = JsonObject(blocks[at] + ("cache_control" to EPHEMERAL))
                    }
                    addJsonObject {
                        put("role", if (m.role == Role.User) "user" else "assistant")
                        put("content", JsonArray(blocks))
                    }
                }
            }
        }
    }

    private fun encodable(p: Part): Boolean = p !is Part.Text || p.text.isNotBlank()

    fun encode(part: Part): JsonObject = when (part) {
        is Part.Text -> buildJsonObject {
            put("type", "text")
            put("text", part.text.ifBlank { "…" })
        }
        is Part.Image -> buildJsonObject {
            put("type", "image")
            putJsonObject("source") {
                put("type", "base64")
                put("media_type", part.mime)
                put("data", part.base64)
            }
        }
        is Part.Call -> buildJsonObject {
            put("type", "tool_use")
            put("id", part.id)
            put("name", part.name)
            put("input", part.args)
        }
        is Part.Result -> buildJsonObject {
            put("type", "tool_result")
            put("tool_use_id", part.callId)
            if (part.isError) put("is_error", true)
            putJsonArray("content") {
                addJsonObject {
                    put("type", "text")
                    put("text", part.content.ifBlank { "Hecho." })
                }
                part.image?.let { add(encode(it)) }
            }
        }
        is Part.Thinking -> part.raw
    }

    /** Una respuesta entera (sin ir por partes). */
    fun parse(root: JsonObject): Reply {
        val parts = root["content"]?.jsonArray.orEmpty().mapNotNull { block -> block(block.jsonObject) }
        return finish(parts, root["stop_reason"]?.jsonPrimitive?.contentOrNull)
    }

    internal fun block(o: JsonObject): Part? = when (o.str("type")) {
        "text" -> o.str("text").takeIf { it.isNotBlank() }?.let { Part.Text(it) }
        "tool_use" -> Part.Call(o.str("id"), o.str("name"), o["input"] as? JsonObject ?: JsonObject(emptyMap()))
        "thinking", "redacted_thinking" -> Part.Thinking(o)
        else -> null
    }

    /** Si se niega (por seguridad), se dice con una frase en vez de quedarse callado. */
    internal fun finish(parts: List<Part>, stop: String?): Reply {
        if (stop == "refusal" && parts.none { it is Part.Text || it is Part.Call }) {
            return Reply(listOf(Part.Text("Eso no puedo hacerlo.")), stop)
        }
        return Reply(parts, stop)
    }
}

/**
 * Lee la respuesta de Claude según llega (eventos de streaming): el texto va creciendo en [text] y, al acabar,
 * [reply] da la respuesta completa con sus llamadas a herramientas y lo pensado, en el mismo orden.
 */
class AnthropicStream {
    private class Block(val start: JsonObject) {
        val text = StringBuilder()
        val json = StringBuilder()
        val thinking = StringBuilder()
        var signature: String? = null
        var done: Part? = null
    }

    private val blocks = sortedMapOf<Int, Block>()
    private var stop: String? = null
    private var shown = 0

    /** Todo el texto escrito hasta ahora. */
    val text: String get() = blocks.values.filter { it.start.str("type") == "text" }.joinToString("") { it.text }

    /** Lee un evento; devuelve si ha crecido el texto. Si el servicio manda un error, lo lanza. */
    fun feed(data: String): Boolean {
        val o = runCatching { AiJson.parseToJsonElement(data).jsonObject }.getOrNull() ?: return false
        when (o.str("type")) {
            "content_block_start" -> {
                val index = o["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: return false
                val start = o["content_block"] as? JsonObject ?: return false
                blocks[index] = Block(start).also { b ->
                    if (start.str("type") == "text") b.text.append(start.str("text"))
                }
            }
            "content_block_delta" -> {
                val index = o["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: return false
                val b = blocks[index] ?: return false
                val delta = o["delta"] as? JsonObject ?: return false
                when (delta.str("type")) {
                    "text_delta" -> b.text.append(delta.str("text"))
                    "input_json_delta" -> b.json.append(delta.str("partial_json"))
                    "thinking_delta" -> b.thinking.append(delta.str("thinking"))
                    "signature_delta" -> b.signature = delta.str("signature")
                }
            }
            "content_block_stop" -> {
                val index = o["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: return false
                blocks[index]?.let { it.done = close(it) }
            }
            "message_delta" -> (o["delta"] as? JsonObject)?.str("stop_reason")?.takeIf { it.isNotBlank() }?.let { stop = it }
            "error" -> {
                val error = o["error"] as? JsonObject
                val kind = error?.str("type").orEmpty()
                val unreachable = kind == "overloaded_error" || kind == "api_error"
                throw AiException("Claude: " + (error?.str("message")?.ifBlank { null } ?: kind.ifBlank { "error" }), unreachable)
            }
        }
        val now = text.length
        if (now == shown) return false
        shown = now
        return true
    }

    private fun close(b: Block): Part? {
        val start = b.start
        return when (start.str("type")) {
            "text" -> b.text.toString().takeIf { it.isNotBlank() }?.let { Part.Text(it) }
            "tool_use" -> {
                val raw = b.json.toString().trim()
                val input = if (raw.isEmpty()) {
                    start["input"] as? JsonObject ?: JsonObject(emptyMap())
                } else {
                    runCatching { AiJson.parseToJsonElement(raw).jsonObject }.getOrElse { JsonObject(emptyMap()) }
                }
                Part.Call(start.str("id"), start.str("name"), input)
            }
            "thinking" -> Part.Thinking(
                buildJsonObject {
                    put("type", "thinking")
                    put("thinking", b.thinking.toString())
                    put("signature", b.signature ?: start.str("signature"))
                },
            )
            "redacted_thinking" -> Part.Thinking(start)
            else -> null
        }
    }

    fun reply(): Reply {
        // Si se cortó sin cerrar algún trozo, se cierra ahora.
        val parts = blocks.values.mapNotNull { it.done ?: close(it) }
        return AnthropicApi.finish(parts, stop)
    }
}

// ------------------------------------------------------------------ Google (Gemini)

class GeminiProvider(private val key: String) : AiProvider {
    override val name = "Gemini"
    private val headers get() = mapOf("x-goog-api-key" to key)

    override suspend fun complete(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int): Reply {
        val body = GeminiApi.body(system, messages, tools, model, maxTokens)
        val response = calling(name) { Http.post(url(model, "generateContent"), body.toString(), headers) }
        val root = AiJson.parseToJsonElement(response).jsonObject
        return GeminiStream().also { it.feed(root) }.reply()
    }

    override suspend fun stream(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int, onText: (String) -> Unit): Reply {
        val body = GeminiApi.body(system, messages, tools, model, maxTokens)
        val reader = GeminiStream()
        calling(name) {
            Http.stream(url(model, "streamGenerateContent") + "?alt=sse", body.toString(), headers) { _, data ->
                val chunk = runCatching { AiJson.parseToJsonElement(data).jsonObject }.getOrNull()
                if (chunk != null && reader.feed(chunk)) runCatching { onText(reader.text) }
            }
        }
        return reader.reply()
    }

    /** Deja abierta la conexión (Gemini guarda solo en caché lo que se repite al principio de las peticiones). */
    override suspend fun warm(system: String, tools: List<Tool>, model: String) {
        calling(name) { Http.get("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1", headers) }
    }

    private fun url(model: String, method: String) =
        "https://generativelanguage.googleapis.com/v1beta/models/${model.removePrefix("models/")}:$method"

    override suspend fun models(): List<String> {
        val response = calling(name) { Http.get("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200", headers) }
        return AiJson.parseToJsonElement(response).jsonObject["models"]?.jsonArray.orEmpty()
            .map { it.jsonObject }
            .filter { m -> m["supportedGenerationMethods"]?.jsonArray?.any { it.jsonPrimitive.contentOrNull == "generateContent" } == true }
            .map { it.str("name").removePrefix("models/") }
            .filter { it.startsWith("gemini") }
    }
}

/** Cómo se pide una respuesta a Gemini (aparte, para probarlo sin red). */
object GeminiApi {
    /** Pensar poco (o nada, si el modelo lo deja) para contestar antes. */
    fun thinkingFor(model: String): JsonObject? {
        val m = model.lowercase().removePrefix("models/")
        return when {
            m.startsWith("gemini-3") -> buildJsonObject { put("thinkingLevel", "low") }
            m.startsWith("gemini-2.5-flash") -> buildJsonObject { put("thinkingBudget", 0) }
            else -> null
        }
    }

    fun body(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int): JsonObject = buildJsonObject {
        putJsonObject("systemInstruction") {
            putJsonArray("parts") { addJsonObject { put("text", system) } }
        }
        putJsonArray("contents") {
            for (m in messages) {
                val parts = m.parts.flatMap { encode(it) }
                if (parts.isEmpty()) continue
                addJsonObject {
                    put("role", if (m.role == Role.User) "user" else "model")
                    put("parts", JsonArray(parts))
                }
            }
        }
        if (tools.isNotEmpty()) {
            putJsonArray("tools") {
                addJsonObject {
                    putJsonArray("functionDeclarations") {
                        for (t in tools) {
                            addJsonObject {
                                put("name", t.name)
                                put("description", t.description)
                                put("parameters", upperTypes(t.parameters))
                            }
                        }
                    }
                }
            }
        }
        putJsonObject("generationConfig") {
            put("maxOutputTokens", maxTokens)
            thinkingFor(model)?.let { put("thinkingConfig", it) }
        }
    }

    private fun encode(part: Part): List<JsonObject> = when (part) {
        is Part.Text -> if (part.raw == null && part.text.isBlank()) emptyList() else listOf(part.raw ?: buildJsonObject { put("text", part.text) })
        is Part.Image -> listOf(
            buildJsonObject {
                putJsonObject("inlineData") {
                    put("mimeType", part.mime)
                    put("data", part.base64)
                }
            },
        )
        is Part.Call -> listOf(
            part.raw ?: buildJsonObject {
                putJsonObject("functionCall") {
                    put("name", part.name)
                    put("args", part.args)
                }
            },
        )
        is Part.Result -> buildList {
            add(
                buildJsonObject {
                    putJsonObject("functionResponse") {
                        if (!part.callId.startsWith("call_")) put("id", part.callId)
                        put("name", part.name)
                        putJsonObject("response") {
                            put(if (part.isError) "error" else "result", part.content.ifBlank { "Hecho." })
                        }
                    }
                },
            )
            part.image?.let { addAll(encode(it)) }
        }
        is Part.Thinking -> emptyList()
    }

    /** Gemini espera los tipos del esquema en mayúsculas (OBJECT, STRING…). */
    private fun upperTypes(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(
            element.mapValues { (k, v) ->
                if (k == "type" && v is JsonPrimitive) JsonPrimitive(v.content.uppercase()) else upperTypes(v)
            },
        )
        is JsonArray -> JsonArray(element.map { upperTypes(it) })
        else -> element
    }
}

/**
 * Lee la respuesta de Gemini por trozos (o entera, como un solo trozo): junta el texto (sin lo pensado) y guarda
 * las llamadas tal cual llegan, con su firma, para devolvérselas.
 */
class GeminiStream {
    private val texts = StringBuilder()
    private var signature: String? = null
    private val calls = ArrayList<Part.Call>()
    private var finish: String? = null
    private var blocked: String? = null
    private var any = false

    val text: String get() = texts.toString()

    /** Lee un trozo; devuelve si ha crecido el texto. */
    fun feed(chunk: JsonObject): Boolean {
        val candidate = chunk["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
        if (candidate == null) {
            chunk["promptFeedback"]?.jsonObject?.str("blockReason")?.takeIf { it.isNotBlank() }?.let { blocked = it }
            return false
        }
        any = true
        candidate.str("finishReason").takeIf { it.isNotBlank() }?.let { finish = it }
        val before = texts.length
        candidate["content"]?.jsonObject?.get("parts")?.jsonArray.orEmpty().forEach { element ->
            val o = element.jsonObject
            val call = o["functionCall"] as? JsonObject
            when {
                call != null -> calls += Part.Call(
                    id = call.str("id").ifBlank { "call_${calls.size}" },
                    name = call.str("name"),
                    args = call["args"] as? JsonObject ?: JsonObject(emptyMap()),
                    raw = o,
                )
                o["thought"]?.jsonPrimitive?.booleanOrNull == true -> Unit
                o.containsKey("text") -> {
                    texts.append(o.str("text"))
                    o.str("thoughtSignature").takeIf { it.isNotBlank() }?.let { signature = it }
                }
            }
        }
        return texts.length > before
    }

    fun reply(): Reply {
        if (!any) throw AiException("Gemini no ha respondido" + (blocked?.let { " ($it)" } ?: ""))
        val parts = ArrayList<Part>()
        val all = texts.toString()
        if (all.isNotBlank()) {
            val raw = signature?.let { s -> buildJsonObject { put("text", all); put("thoughtSignature", s) } }
            parts += Part.Text(all, raw)
        }
        parts += calls
        return Reply(parts, finish)
    }
}

// ------------------------------------------------------------------ Esquemas de herramientas

/** Constructor de esquemas JSON para las herramientas. */
class SchemaBuilder {
    private val props = LinkedHashMap<String, JsonObject>()
    private val required = ArrayList<String>()

    fun string(name: String, description: String, optional: Boolean = false, options: List<String>? = null) {
        props[name] = buildJsonObject {
            put("type", "string")
            put("description", description)
            if (options != null) put("enum", JsonArray(options.map { JsonPrimitive(it) }))
        }
        if (!optional) required += name
    }

    fun integer(name: String, description: String, optional: Boolean = false) {
        props[name] = buildJsonObject {
            put("type", "integer")
            put("description", description)
        }
        if (!optional) required += name
    }

    fun boolean(name: String, description: String, optional: Boolean = false) {
        props[name] = buildJsonObject {
            put("type", "boolean")
            put("description", description)
        }
        if (!optional) required += name
    }

    fun stringList(name: String, description: String, optional: Boolean = false) {
        props[name] = buildJsonObject {
            put("type", "array")
            put("description", description)
            putJsonObject("items") { put("type", "string") }
        }
        if (!optional) required += name
    }

    fun build(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", JsonObject(props))
        if (required.isNotEmpty()) put("required", JsonArray(required.map { JsonPrimitive(it) }))
    }
}

fun tool(name: String, description: String, params: SchemaBuilder.() -> Unit = {}): Tool =
    Tool(name, description, SchemaBuilder().apply(params).build())

fun JsonObject.argString(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

fun JsonObject.argInt(key: String): Int? = (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt()

fun JsonObject.argBool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.let { p ->
    p.booleanOrNull ?: p.contentOrNull?.lowercase()?.let { it == "true" || it == "si" || it == "sí" }
}

fun JsonObject.argStrings(key: String): List<String> = (this[key] as? JsonArray)?.mapNotNull {
    (it as? JsonPrimitive)?.contentOrNull
}.orEmpty()
