package com.monso.launcher.bridge

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.roundToInt

/**
 * Lo que Muse puede pedir que se haga en el móvil. Las coordenadas son las de la descripción y la captura
 * (las de [com.monso.launcher.agent.ScreenState.scale]), no las de la pantalla real.
 */
sealed class BridgeAction(val tipo: String) {
    data class Tocar(val id: Int) : BridgeAction("tocar")
    data class TocarEn(val x: Int, val y: Int) : BridgeAction("tocar_en")
    data class Escribir(val texto: String, val id: Int?, val enviar: Boolean) : BridgeAction("escribir")
    data class Desplazar(val direccion: String) : BridgeAction("desplazar")
    data class Deslizar(val x1: Int, val y1: Int, val x2: Int, val y2: Int, val duracionMs: Long) : BridgeAction("deslizar")
    data object Volver : BridgeAction("volver")
    data object Inicio : BridgeAction("inicio")
    data object Recientes : BridgeAction("recientes")
    data object Notificaciones : BridgeAction("notificaciones")
    data class AbrirApp(val app: String) : BridgeAction("abrir_app")
    data class Esperar(val millis: Long) : BridgeAction("esperar")
    data object Bloquear : BridgeAction("bloquear")
}

/** Una macro: acciones seguidas y si se quiere la captura de la pantalla final. */
data class BridgeMacro(val acciones: List<BridgeAction>, val imagen: Boolean)

/** La petición está mal: el mensaje se le devuelve a Muse tal cual. */
class ActionError(message: String) : IllegalArgumentException(message)

/** Lee y valida las acciones del puente, sin Android (se prueba en BridgeActionsTest). */
object BridgeActions {
    const val MAX_MACRO = 30
    const val MAX_TEXT = 4_000
    const val MAX_COORD = 10_000
    const val MAX_WAIT_SECONDS = 8
    val TYPES = listOf(
        "tocar", "tocar_en", "escribir", "desplazar", "deslizar", "volver", "inicio",
        "recientes", "notificaciones", "abrir_app", "esperar", "bloquear",
    )
    val DIRECTIONS = listOf("abajo", "arriba", "izquierda", "derecha")

    private val json = Json { ignoreUnknownKeys = true }

    fun parseBody(text: String): JsonElement {
        if (text.isBlank()) throw ActionError("Falta el cuerpo JSON.")
        return try {
            json.parseToJsonElement(text)
        } catch (e: Exception) {
            throw ActionError("El cuerpo no es JSON válido.")
        }
    }

    fun parse(element: JsonElement): BridgeAction {
        val obj = element as? JsonObject ?: throw ActionError("Cada acción es un objeto con «tipo».")
        val tipo = string(obj, "tipo") ?: throw ActionError("Falta «tipo». Tipos: ${TYPES.joinToString(", ")}.")
        return when (tipo) {
            "tocar" -> BridgeAction.Tocar(int(obj, "id", min = 1, max = 100_000) ?: missing("id"))
            "tocar_en" -> BridgeAction.TocarEn(coord(obj, "x"), coord(obj, "y"))
            "escribir" -> {
                val texto = string(obj, "texto") ?: missing("texto")
                if (texto.length > MAX_TEXT) throw ActionError("El texto pasa de $MAX_TEXT caracteres.")
                BridgeAction.Escribir(texto, int(obj, "id", min = 1, max = 100_000), bool(obj, "enviar") ?: false)
            }
            "desplazar" -> {
                val dir = (string(obj, "direccion") ?: "abajo").trim().lowercase()
                if (dir !in DIRECTIONS) throw ActionError("«direccion» es una de: ${DIRECTIONS.joinToString(", ")}.")
                BridgeAction.Desplazar(dir)
            }
            "deslizar" -> BridgeAction.Deslizar(
                coord(obj, "x1"),
                coord(obj, "y1"),
                coord(obj, "x2"),
                coord(obj, "y2"),
                (int(obj, "duracion_ms", min = 1, max = 60_000) ?: 380).coerceIn(50, 5_000).toLong(),
            )
            "volver" -> BridgeAction.Volver
            "inicio" -> BridgeAction.Inicio
            "recientes" -> BridgeAction.Recientes
            "notificaciones" -> BridgeAction.Notificaciones
            "abrir_app" -> BridgeAction.AbrirApp(string(obj, "app")?.trim()?.ifEmpty { null } ?: missing("app"))
            "esperar" -> {
                val s = number(obj, "segundos") ?: 2.0
                if (s < 0 || s > MAX_WAIT_SECONDS) throw ActionError("«segundos» va de 0 a $MAX_WAIT_SECONDS.")
                BridgeAction.Esperar((s * 1_000).roundToInt().toLong())
            }
            "bloquear" -> BridgeAction.Bloquear
            else -> throw ActionError("Tipo «$tipo» desconocido. Tipos: ${TYPES.joinToString(", ")}.")
        }
    }

    /** {"acciones": [...], "imagen": false}. Se validan todas antes de hacer ninguna. */
    fun parseMacro(element: JsonElement): BridgeMacro {
        val obj = element as? JsonObject ?: throw ActionError("Manda {\"acciones\": [...]}.")
        val list = obj["acciones"] as? JsonArray ?: throw ActionError("Falta la lista «acciones».")
        if (list.isEmpty()) throw ActionError("La lista «acciones» está vacía.")
        if (list.size > MAX_MACRO) throw ActionError("Como mucho $MAX_MACRO acciones por macro.")
        val actions = list.mapIndexed { i, a ->
            try {
                parse(a)
            } catch (e: ActionError) {
                throw ActionError("Acción ${i + 1}: ${e.message}")
            }
        }
        return BridgeMacro(actions, bool(obj, "imagen") ?: false)
    }

    /** El campo «imagen» de un cuerpo (si se pide la captura con la respuesta). */
    fun wantsImage(element: JsonElement): Boolean = (element as? JsonObject)?.let { bool(it, "imagen") } ?: false

    // ------------------------------------------------------------ campos

    private fun missing(name: String): Nothing = throw ActionError("Falta «$name».")

    private fun primitive(obj: JsonObject, name: String): JsonPrimitive? {
        val e = obj[name] ?: return null
        if (e is JsonNull) return null
        return e as? JsonPrimitive ?: throw ActionError("«$name» no puede ser una lista ni un objeto.")
    }

    private fun string(obj: JsonObject, name: String): String? {
        val p = primitive(obj, name) ?: return null
        if (!p.isString) throw ActionError("«$name» tiene que ser texto.")
        return p.content
    }

    private fun number(obj: JsonObject, name: String): Double? {
        val p = primitive(obj, name) ?: return null
        val d = if (p.isString) null else p.doubleOrNull
        if (d == null || d.isNaN() || d.isInfinite()) throw ActionError("«$name» tiene que ser un número.")
        return d
    }

    private fun int(obj: JsonObject, name: String, min: Int, max: Int): Int? {
        val d = number(obj, name) ?: return null
        val v = d.roundToInt()
        if (v < min || v > max) throw ActionError("«$name» va de $min a $max.")
        return v
    }

    private fun coord(obj: JsonObject, name: String): Int = int(obj, name, min = 0, max = MAX_COORD) ?: missing(name)

    private fun bool(obj: JsonObject, name: String): Boolean? {
        val p = primitive(obj, name) ?: return null
        return (if (p.isString) null else p.booleanOrNull) ?: throw ActionError("«$name» tiene que ser true o false.")
    }
}
