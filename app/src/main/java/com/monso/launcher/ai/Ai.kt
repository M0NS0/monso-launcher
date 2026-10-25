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

/** Trozos de un mensaje: texto, imagen, llamada a herramienta o su resultado. */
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
}

enum class Role { User, Assistant }

data class Message(val role: Role, val parts: List<Part>)

data class Tool(val name: String, val description: String, val parameters: JsonObject)

data class Reply(val parts: List<Part>, val stopReason: String?) {
    val text: String get() = parts.filterIsInstance<Part.Text>().joinToString("\n") { it.text }.trim()
    val calls: List<Part.Call> get() = parts.filterIsInstance<Part.Call>()
}

class AiException(message: String) : Exception(message)

interface AiProvider {
    val name: String
    suspend fun complete(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int): Reply

    /**
     * Como [complete], pero pasa a [onText] todo el texto escrito hasta el momento según lo va escribiendo
     * (para empezar a decirlo en voz alta antes de que acabe). Si el proveedor no sabe, lo da al final.
     */
    suspend fun stream(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int, onText: (String) -> Unit): Reply =
        complete(system, messages, tools, model, maxTokens)

    suspend fun models(): List<String>
}

internal val AiJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

internal fun JsonObject.str(key: String): String = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

private fun friendlyError(provider: String, e: HttpError): AiException {
    val message = runCatching {
        val root = AiJson.parseToJsonElement(e.body).jsonObject
        root["error"]?.jsonObject?.str("message")
    }.getOrNull()
    val hint = when (e.code) {
        400 -> "la petición no es válida"
        401, 403 -> "la clave no es válida o no tiene permiso"
        404 -> "ese modelo no existe; elige otro en Personalizar › Monso"
        429 -> "has llegado al límite de uso; prueba en un rato"
        in 500..599 -> "el servicio está caído; prueba en un rato"
        else -> "error ${e.code}"
    }
    return AiException("$provider: $hint" + if (!message.isNullOrBlank()) " ($message)" else "")
}

// ------------------------------------------------------------------ Anthropic (Claude)

class AnthropicProvider(private val key: String) : AiProvider {
    override val name = "Claude"
    private val headers get() = mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01")

    override suspend fun complete(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int): Reply {
        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", maxTokens)
            put("system", system)
            putJsonArray("messages") {
                for (m in messages) {
                    if (m.parts.isEmpty()) continue
                    addJsonObject {
                        put("role", if (m.role == Role.User) "user" else "assistant")
                        put("content", JsonArray(m.parts.map { encode(it) }))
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
        }
        val response = try {
            Http.post("https://api.anthropic.com/v1/messages", body.toString(), headers)
        } catch (e: HttpError) {
            throw friendlyError(name, e)
        }
        val root = AiJson.parseToJsonElement(response).jsonObject
        val parts = root["content"]?.jsonArray.orEmpty().mapNotNull { block ->
            val o = block.jsonObject
            when (o.str("type")) {
                "text" -> o.str("text").takeIf { it.isNotBlank() }?.let { Part.Text(it) }
                "tool_use" -> Part.Call(o.str("id"), o.str("name"), o["input"] as? JsonObject ?: JsonObject(emptyMap()))
                else -> null
            }
        }
        return Reply(parts, root["stop_reason"]?.jsonPrimitive?.contentOrNull)
    }

    private fun encode(part: Part): JsonObject = when (part) {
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
    }

    override suspend fun models(): List<String> {
        val response = try {
            Http.get("https://api.anthropic.com/v1/models?limit=100", headers)
        } catch (e: HttpError) {
            throw friendlyError(name, e)
        }
        return AiJson.parseToJsonElement(response).jsonObject["data"]?.jsonArray.orEmpty()
            .mapNotNull { it.jsonObject.str("id").takeIf { id -> id.isNotBlank() } }
    }
}

// ------------------------------------------------------------------ Google (Gemini)

class GeminiProvider(private val key: String) : AiProvider {
    override val name = "Gemini"
    private val headers get() = mapOf("x-goog-api-key" to key)

    override suspend fun complete(system: String, messages: List<Message>, tools: List<Tool>, model: String, maxTokens: Int): Reply {
        val body = buildJsonObject {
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
            putJsonObject("generationConfig") { put("maxOutputTokens", maxTokens) }
        }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/${model.removePrefix("models/")}:generateContent"
        val response = try {
            Http.post(url, body.toString(), headers)
        } catch (e: HttpError) {
            throw friendlyError(name, e)
        }
        val root = AiJson.parseToJsonElement(response).jsonObject
        val candidate = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
        if (candidate == null) {
            val reason = root["promptFeedback"]?.jsonObject?.str("blockReason")
            throw AiException("Gemini no ha respondido" + if (!reason.isNullOrBlank()) " ($reason)" else "")
        }
        val parts = candidate["content"]?.jsonObject?.get("parts")?.jsonArray.orEmpty().mapIndexedNotNull { i, element ->
            val o = element.jsonObject
            val call = o["functionCall"] as? JsonObject
            when {
                call != null -> Part.Call(
                    id = call.str("id").ifBlank { "call_$i" },
                    name = call.str("name"),
                    args = call["args"] as? JsonObject ?: JsonObject(emptyMap()),
                    raw = o,
                )
                o["thought"]?.jsonPrimitive?.booleanOrNull == true -> null
                o.containsKey("text") -> Part.Text(o.str("text"), raw = o)
                else -> null
            }
        }
        return Reply(parts, candidate.str("finishReason"))
    }

    private fun encode(part: Part): List<JsonObject> = when (part) {
        is Part.Text -> listOf(part.raw ?: buildJsonObject { put("text", part.text.ifBlank { "…" }) })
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

    override suspend fun models(): List<String> {
        val response = try {
            Http.get("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200", headers)
        } catch (e: HttpError) {
            throw friendlyError(name, e)
        }
        return AiJson.parseToJsonElement(response).jsonObject["models"]?.jsonArray.orEmpty()
            .map { it.jsonObject }
            .filter { m -> m["supportedGenerationMethods"]?.jsonArray?.any { it.jsonPrimitive.contentOrNull == "generateContent" } == true }
            .map { it.str("name").removePrefix("models/") }
            .filter { it.startsWith("gemini") }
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
