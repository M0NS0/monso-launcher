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

    /**
     * [fastPath]: se hace al momento con cualquier IA. [strong]: orden clara y sencilla que, con el
     * cerebro del móvil, también se hace al momento (más rápido y sin margen de error).
     */
    class Match(val fastPath: Boolean, val call: Part.Call?, val answer: String? = null, val strong: Boolean = false)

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
        val said = LocalSearch.normalize(raw).trimEnd('.', '!', '?')
        if (said.isEmpty()) return null

        // ---- rápidas
        // Mover dinero no lo hace nunca, con IA o sin ella (ni manda mensajes por el camino).
        if (MONEY.containsMatchIn(said)) return Match(true, null, "Los pagos, los Bizum y las transferencias los haces tú: yo no muevo dinero.")
        LocalSearch.calc(raw)?.let { return Match(true, null, "${raw.trim()} = ${LocalSearch.format(it)}") }
        LocalSearch.convert(said)?.let { return Match(true, null, it) }
        // Otras formas de decir lo mismo («¿me pones una alarma…?», «más volumen», «pásala»), a la forma de siempre.
        val q = Paraphrase.canonical(cleanNormalized(said))
        (clock(said, LocalDateTime.now()) ?: clock(q, LocalDateTime.now()))?.let { return Match(true, null, it) }
        Regex("^(?:enciende|activa|pon|apaga|desactiva|quita)?\\s*(?:la\\s+)?linterna$").find(q)?.let {
            val off = q.startsWith("apaga") || q.startsWith("desactiva") || q.startsWith("quita")
            return Match(true, call("linterna", "encender" to !off))
        }
        Regex("^(?:abre|abrir|abreme|lanza|inicia|open)\\s+(?:la\\s+app\\s+|el\\s+|la\\s+)?(.+)$").find(q)?.let { m ->
            val name = m.groupValues[1]
            if (isApp(name)) return Match(true, call("abrir_app", "app" to name))
        }
        if (q.split(' ').size <= 3 && isApp(q)) return Match(true, call("abrir_app", "app" to q))
        // «Pon Spotify», «ponme la radio»: si es una app, se abre.
        Regex("^(?:pon|ponme)\\s+(?:el\\s+|la\\s+)?(.+)$").find(q)?.let { m -> if (isApp(m.groupValues[1])) return Match(true, call("abrir_app", "app" to m.groupValues[1])) }

        // ---- claras: al momento también con el cerebro del móvil
        strong(q, raw, isApp)?.let { return it }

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

    private val ASK_TIME = Regex("^(?:que hora es|que horas son|dime la hora|me dices la hora|la hora)$")
    private val ASK_DATE = Regex("^(?:que dia es hoy|que dia es|a que dia estamos|a cuanto estamos|a cuantos estamos|que fecha es hoy|que fecha es)(?: hoy)?$")
    private val DAYS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
    private val MONTHS = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    /** «¿Qué hora es?» y «¿qué día es hoy?» se contestan al momento, sin IA. */
    fun clock(q: String, now: LocalDateTime): String? {
        val plain = q.replace(Regex("[¿¡,]"), " ").replace(Regex("\\s+"), " ").trim()
            .replace(Regex("^(?:oye monso |oye |monso )"), "")
        return when {
            ASK_TIME.matches(plain) -> (if (now.hour == 1) "Es la " else "Son las ") + "%d:%02d.".format(now.hour, now.minute)
            ASK_DATE.matches(plain) -> "Hoy es ${DAYS[now.dayOfWeek.value - 1]}, ${now.dayOfMonth} de ${MONTHS[now.monthValue - 1]}."
            else -> null
        }
    }

    private val CLAIM = Regex(
        "^(?:(?:vale|perfecto|de acuerdo|hecho|listo|claro)[,.!]?\\s+)?(?:ahora\\s+)?(?:pongo|he puesto|activo|he activado|desactivo|he desactivado|" +
            "enciendo|he encendido|apago|he apagado|envio|he enviado|mando|he mandado|llamo|cambio|he cambiado|subo|he subido|" +
            "bajo|he bajado|abro|he abierto|creo|he creado|anado|he anadido|quito|he quitado|programo|he programado)\\b",
    )

    /** «Pongo la alarma a las 8.»: la respuesta dice que hace algo (sirve para ver si lo dice sin haberlo hecho). */
    fun claimsAction(text: String): Boolean = CLAIM.containsMatchIn(LocalSearch.normalize(text))

    /** Una sola orden, sin «y luego…» ni otra petición encadenada. */
    fun simple(q: String): Boolean =
        !Regex("\\by (?!media\\b|cuarto\\b|\\d)|\\b(luego|despues|tambien|ademas)\\b").containsMatchIn(q)

    /** La frase sin acentos, signos ni muletillas («Vale, ahora para la música, por favor» → «para la musica»). */
    fun clean(raw: String): String = cleanNormalized(LocalSearch.normalize(raw).trimEnd('.', '!', '?'))

    private fun cleanNormalized(said: String): String {
        // Los dos puntos y el punto entre cifras se quedan («a las 7:30», «3.5»): el reconocedor de voz escribe así las horas.
        var q = said.replace(Regex("[,;¡!¿?]|[:.](?!\\d)|(?<!\\d)[:.]"), " ").replace(Regex("\\s+"), " ").trim().replace(Regex("\\s+por favor$"), "")
        while (true) {
            val next = q.replace(Regex("^(ahora|oye|vale|venga|bueno|pues|y|monso|por favor)\\s+"), "")
            if (next == q) break
            q = next
        }
        return q
    }

    private fun strong(said: String, raw: String, isApp: (String) -> Boolean): Match? {
        // «Ahora pon algo de música», «vale, para la música por favor»…
        val q = cleanNormalized(said)
        if (!simple(q)) return null
        Regex("^(?:(?:pon|ponme|crea|programa|activa)\\s+)?(?:una |la |otra )?alarma(?:\\s+(.*))?$|^despiertame(?:\\s+(.*))?$").find(q)?.let { m ->
            val rest = m.groupValues[1].ifEmpty { m.groupValues[2] }
            if (rest.isBlank()) return Match(false, null, "¿A qué hora pongo la alarma?", strong = true)
            val (h, min) = SpanishWhen.timeOfDay(rest) ?: return null
            return Match(false, call("poner_alarma", "hora" to h, "minutos" to min), strong = true)
        }
        Regex("^(?:(?:pon|ponme|crea|activa)\\s+)?(?:un )?temporizador\\s+(?:de\\s+)?(.+)$").find(q)?.let { m ->
            val seconds = SpanishWhen.duration(m.groupValues[1]) ?: return null
            val label = Regex("\\bpara (?:el |la |los |las )?(.+)$").find(m.groupValues[1])?.groupValues?.get(1)
            return Match(false, call("poner_temporizador", "segundos" to seconds, "etiqueta" to label), strong = true)
        }
        if (Regex("^(?:pausa|para|quita|deten|apaga)(?: la)? musica$|^pausa$|^pausala$").containsMatchIn(q)) {
            return Match(false, call("musica", "accion" to "pausar"), strong = true)
        }
        if (Regex("^(?:pon |reproduce |ponme )?(?:la )?siguiente(?: cancion)?$|^pasa(?: de)? cancion$").containsMatchIn(q)) {
            return Match(false, call("musica", "accion" to "siguiente"), strong = true)
        }
        if (Regex("^(?:pon |vuelve a )?(?:la )?cancion anterior$|^anterior$").containsMatchIn(q)) {
            return Match(false, call("musica", "accion" to "anterior"), strong = true)
        }
        if (Regex("^(?:pon|ponme|reproduce)(?: algo de| la| un poco de)? musica$|^(?:sigue|continua) con la musica$").containsMatchIn(q)) {
            return Match(false, call("musica", "accion" to "reproducir"), strong = true)
        }
        Regex("^(sube|baja)(?: el)? volumen$").find(q)?.let { m ->
            return Match(false, call("volumen", "accion" to if (m.groupValues[1] == "sube") "subir" else "bajar"), strong = true)
        }
        QuickCommands.match(q, raw, isApp)?.let { return Match(false, it, strong = true) }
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
