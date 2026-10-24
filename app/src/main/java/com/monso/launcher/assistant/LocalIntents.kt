package com.monso.launcher.assistant

import com.monso.launcher.ai.Part
import com.monso.launcher.search.LocalSearch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDateTime

/**
 * Peticiones que Monso entiende sin IA. Las «rápidas» (abrir una app, calcular, la linterna)
 * se resuelven al momento aunque haya IA; el resto solo cuando no hay IA configurada.
 */
object LocalIntents {

    class Match(val fastPath: Boolean, val call: Part.Call?, val answer: String? = null)

    private fun call(name: String, vararg args: Pair<String, Any?>): Part.Call = Part.Call(
        id = "local_" + System.nanoTime(),
        name = name,
        args = JsonObject(
            args.filter { it.second != null }.associate { (k, v) ->
                k to when (v) {
                    is Number -> JsonPrimitive(v)
                    is Boolean -> JsonPrimitive(v)
                    else -> JsonPrimitive(v.toString())
                }
            },
        ),
    )

    fun match(raw: String, isApp: (String) -> Boolean): Match? {
        val q = LocalSearch.normalize(raw).trimEnd('.', '!', '?')
        if (q.isEmpty()) return null

        // ---- rápidas
        // Mover dinero no lo hace nunca, con IA o sin ella (ni manda mensajes por el camino).
        if (MONEY.containsMatchIn(q)) return Match(true, null, "Los pagos, los Bizum y las transferencias los haces tú: yo no muevo dinero.")
        LocalSearch.calc(raw)?.let { return Match(true, null, "${raw.trim()} = ${LocalSearch.format(it)}") }
        LocalSearch.convert(q)?.let { return Match(true, null, it) }
        Regex("^(?:enciende|activa|pon|apaga|desactiva|quita)?\\s*(?:la\\s+)?linterna$").find(q)?.let {
            val off = q.startsWith("apaga") || q.startsWith("desactiva") || q.startsWith("quita")
            return Match(true, call("linterna", "encender" to !off))
        }
        Regex("^(?:abre|abrir|abreme|lanza|inicia|open)\\s+(?:la\\s+app\\s+|el\\s+|la\\s+)?(.+)$").find(q)?.let { m ->
            val name = m.groupValues[1]
            if (isApp(name)) return Match(true, call("abrir_app", "app" to name))
        }
        if (q.split(' ').size <= 3 && isApp(q)) return Match(true, call("abrir_app", "app" to q))

        // ---- solo sin IA
        Regex("^(?:escribele|escribe|mandale|manda|enviale|envia|dile)\\s+(?:un\\s+(?:mensaje|whatsapp|sms)\\s+)?a\\s+(\\S+(?:\\s+\\S+)?)\\s+(?:que\\s+|diciendo\\s+)(.+)$").find(q)?.let { m ->
            val original = raw.trim()
            val textStart = original.lowercase().let { lower ->
                listOf(" que ", " diciendo ").map { lower.indexOf(it) }.filter { it >= 0 }.minOrNull()
            }
            val text = textStart?.let { original.substring(it).trim().removePrefix("que").removePrefix("diciendo").trim() } ?: m.groupValues[2]
            val viaSms = q.contains(" sms ")
            return Match(false, call("enviar_mensaje", "contacto" to m.groupValues[1], "texto" to text.replaceFirstChar { it.uppercaseChar() }, "app" to if (viaSms) "sms" else "auto"))
        }
        Regex("^llam(?:a|ar|ame)\\s+a\\s+(.+)$").find(q)?.let { m -> return Match(false, call("llamar", "contacto" to m.groupValues[1])) }
        if (q.contains("alarma") || q.startsWith("despiertame")) {
            val time = parseTime(q) ?: return Match(false, null, "¿A qué hora? Por ejemplo: «alarma a las 7:30».")
            return Match(false, call("poner_alarma", "hora" to time.first, "minutos" to time.second))
        }
        Regex("temporizador\\s+(?:de\\s+)?(\\d+)\\s*(h|hora|horas|min|minuto|minutos|s|seg|segundo|segundos)").find(q)?.let { m ->
            val n = m.groupValues[1].toInt()
            val seconds = when {
                m.groupValues[2].startsWith("h") -> n * 3600
                m.groupValues[2].startsWith("s") -> n
                else -> n * 60
            }
            return Match(false, call("poner_temporizador", "segundos" to seconds))
        }
        if (Regex("^(que tengo|mi agenda|mis eventos|que hay en (mi )?agenda)").containsMatchIn(q)) {
            return Match(false, call("consultar_agenda", "dias" to if (q.contains("manana")) 2 else 1))
        }
        if (q.startsWith("concentra") || q.contains("modo concentracion") || q.startsWith("modo foco")) {
            val m = Regex("(\\d+)\\s*(h|hora|horas|min|minutos)").find(q)
            val minutes = m?.let { if (it.groupValues[2].startsWith("h")) it.groupValues[1].toInt() * 60 else it.groupValues[1].toInt() }
            return Match(false, call("concentracion", "minutos" to (minutes ?: 60)))
        }
        if (q.contains("termina") && q.contains("concentracion")) return Match(false, call("concentracion", "minutos" to 0))
        Regex("^(?:anade|apunta|pon|nuevo)\\s+(?:el\\s+|un\\s+)?objetivo(?:\\s+de)?\\s*:?\\s*(.+)$").find(q)?.let { m ->
            val text = raw.trim().trimEnd('.', '!', '?').let { original -> original.substring((original.length - m.groupValues[1].length).coerceAtLeast(0)) }
            return Match(false, call("objetivos", "accion" to "anadir", "texto" to text))
        }
        when {
            q == "pausa" || q.startsWith("para la musica") || q.startsWith("pausa la musica") -> return Match(false, call("musica", "accion" to "pausar"))
            q.startsWith("siguiente cancion") || q == "siguiente" -> return Match(false, call("musica", "accion" to "siguiente"))
            q.startsWith("cancion anterior") || q == "anterior" -> return Match(false, call("musica", "accion" to "anterior"))
        }
        Regex("^(?:pon|ponme|reproduce)\\s+(.+)$").find(q)?.let { m ->
            val what = m.groupValues[1]
            return if (what == "musica" || what == "algo de musica" || what == "la musica") {
                Match(false, call("musica", "accion" to "reproducir"))
            } else {
                Match(false, call("musica", "accion" to "buscar", "consulta" to what))
            }
        }
        if (q.contains("tiempo hace") || q == "el tiempo" || q.contains("va a llover") || q.startsWith("temperatura")) {
            return Match(false, call("el_tiempo"))
        }
        if (q.contains("cuanto he usado") || q.contains("uso del movil") || q.contains("tiempo de pantalla")) return Match(false, call("uso_del_movil"))
        Regex("^(?:busca|buscar|googlea)\\s+(.+)$").find(q)?.let { m -> return Match(false, call("buscar_en_internet", "consulta" to m.groupValues[1])) }
        Regex("^(?:llevame|como llego|navega)\\s+(?:a|al|hasta)\\s+(.+)$").find(q)?.let { m -> return Match(false, call("navegar", "destino" to m.groupValues[1])) }
        return null
    }

    private val MONEY = Regex(
        "\\bbizum\\b|\\btransferencia\\b|\\btransfier[ea](le|me)?\\b|\\b(paga|pagale|pagame|pagar)\\s+(\\d|el |la |los |las |a |le )|" +
            "\\b(manda|mandale|envia|enviale|pasa|pasale|ingresa|ingresale)\\s+(\\d+|un|una|dos|tres|cinco|diez|veinte|cincuenta|cien)\\s*(euros?|€|pavos|dolares)",
    )

    /** «a las 7», «7:30», «las 8 y media», «las 6 de la tarde», «mañana a las 7». */
    fun parseTime(q: String): Pair<Int, Int>? {
        val m = Regex("(\\d{1,2})(?:[:.h]\\s?(\\d{2}))?").find(q) ?: return null
        var h = m.groupValues[1].toInt()
        var min = m.groupValues[2].toIntOrNull() ?: 0
        when {
            q.contains("y media") -> min = 30
            q.contains("y cuarto") -> min = 15
            q.contains("menos cuarto") -> {
                min = 45
                h -= 1
            }
        }
        if ((q.contains("de la tarde") || q.contains("de la noche")) && h < 12) h += 12
        if (h !in 0..23 || min !in 0..59) return null
        return h to min
    }

    fun isTomorrow(q: String): Boolean = Regex("\\bmanana\\b").containsMatchIn(q) && !q.contains("de la manana") ||
        LocalDateTime.now().hour >= 22 && q.contains("alarma")
}
