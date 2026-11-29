package com.monso.launcher.brain

import android.content.Context
import com.monso.launcher.ai.AiJson
import com.monso.launcher.ai.Tool
import com.monso.launcher.ai.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Las herramientas del asistente (lo que Claude y Gemini pueden hacer en el móvil) viven en assets/cerebro, en un
 * archivo que se comprueba en las pruebas unitarias.
 */
object BrainAssets {
    const val TOOLS = "cerebro/herramientas.json"

    private val cache = HashMap<String, Any>()

    fun text(context: Context, path: String): String = synchronized(cache) {
        cache.getOrPut(path) { context.assets.open(path).use { it.readBytes().toString(Charsets.UTF_8).trim() } } as String
    }

    @Suppress("UNCHECKED_CAST")
    fun tools(context: Context, path: String): List<Tool> = synchronized(cache) {
        cache.getOrPut(path) { parseTools(context.assets.open(path).use { it.readBytes().toString(Charsets.UTF_8) }) } as List<Tool>
    }

    fun parseTools(json: String): List<Tool> = AiJson.parseToJsonElement(json).jsonArray.map { element ->
        val o = element.jsonObject
        Tool(o.str("name"), o.str("description"), o["parameters"] as? JsonObject ?: JsonObject(emptyMap()))
    }
}
