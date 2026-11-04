package com.monso.launcher.assistant

import com.monso.launcher.ai.Part
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Órdenes claras del día a día que se hacen al momento, sin pasar por ningún modelo: interruptores,
 * sonido, brillo, volumen, capturas, batería, el tiempo, la agenda, avisos, llamadas, mensajes, rutas,
 * búsquedas, concentración, objetivos y espacios.
 *
 * Recibe la frase ya normalizada (minúsculas, sin acentos, sin signos ni muletillas) y la original
 * (para copiar tal cual el texto de un mensaje o de un objetivo). Solo reconoce frases enteras: si la
 * frase dice algo más, no es suya y la entiende el modelo.
 */
object QuickCommands {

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

    private const val ON = "(?:enciende|enciendeme|encender|activa|activame|activar|pon|ponme|conecta|conectar|abre)"
    private const val OFF = "(?:apaga|apagame|apagar|desactiva|desactivame|desactivar|quita|quitame|desconecta|desconectar|corta)"

    /** Cómo se dice cada interruptor de [ToolBox] («wifi», «modo avión»…). */
    private val TOGGLES = listOf(
        "wifi" to "(?:el )?(?:wifi|wi fi|wi-fi|wlan)",
        "bluetooth" to "(?:el )?bluetooth",
        "datos" to "(?:los )?datos(?: moviles)?",
        "modo_avion" to "(?:el )?modo avion",
        "ubicacion" to "(?:la |el )?(?:ubicacion|localizacion|gps)",
        "rotacion" to "(?:la )?(?:rotacion(?: automatica)?(?: de (?:la )?pantalla)?|autorrotacion|giro automatico)",
        "ahorro_bateria" to "(?:el )?(?:ahorro de (?:bateria|energia)|modo ahorro(?: de bateria)?)",
        "punto_acceso" to "(?:el )?(?:punto de acceso|hotspot|zona wifi|compartir (?:internet|datos))",
        "modo_oscuro" to "(?:el )?(?:modo|tema) oscuro",
    ).map { (name, words) -> name to Regex("^(?:($ON)|$OFF) $words$") }

    private val DND = Regex("^(?:($ON)|$OFF) (?:el )?(?:modo )?no molestar$")

    private val SILENT = Regex("^(?:(?:pon|activa|ponme)(?: el (?:movil|telefono))?(?: en)? (?:(?:el )?modo )?silencio|silencia(?: el (?:movil|telefono))?)$")
    private val VIBRATE = Regex("^(?:pon|activa|ponme)(?: el (?:movil|telefono))?(?: en)? (?:(?:el|la) )?(?:modo )?vibracion$")
    private val SOUND_ON = Regex("^(?:quita(?: el)? (?:modo )?(?:silencio|vibracion)|quita la vibracion|(?:pon|activa)(?: el (?:movil|telefono))?(?: en| con)? (?:el )?sonido(?: normal)?)$")

    private val BRIGHT_STEP = Regex("^(sube|subeme|aumenta|baja|bajame|reduce|disminuye)(?: un poco)? (?:el )?brillo(?: de la pantalla)?$")
    private val BRIGHT_LEVEL = Regex("^(?:pon|ponme|ajusta|deja)?(?: el)? ?brillo (?:al|a) (\\d{1,3})(?: ?%| por ciento)?$")
    private val BRIGHT_MAX = Regex("^(?:pon|ponme|sube)?(?: el)? ?brillo (?:al )?(maximo|a tope|minimo)$")
    private val BRIGHT_AUTO = Regex("^(?:pon|activa|ponme)?(?: el)? ?brillo automatico$")

    private val VOLUME_LEVEL = Regex("^(?:pon|ponme|sube|baja|deja)?(?: el)? ?volumen (?:al|a) (\\d{1,3})(?: ?%| por ciento)?$")
    private val VOLUME_MAX = Regex("^(?:pon|ponme|sube)?(?: el)? ?volumen (?:al )?(maximo|a tope|minimo)$")

    private val SCREENSHOT = Regex("^(?:(?:haz|hazme|saca|sacame|toma)(?: una)? captura(?: de pantalla)?|captura(?: de pantalla| la pantalla)?|pantallazo)$")
    private val LOCK = Regex("^bloquea(?: el (?:movil|telefono)| la pantalla)?$")
    private val SHADE = Regex("^(?:abre|ensename|muestrame|baja)(?: las)? notificaciones$")
    private val QUICK_SETTINGS = Regex("^(?:abre|ensename|muestrame)(?: los)? ajustes rapidos$")
    private val RECENTS = Regex("^(?:(?:abre|ensename|muestrame) )?(?:las )?(?:apps|aplicaciones) recientes$|^recientes$")
    private val HOME = Regex("^(?:vuelve|ve|vete|ir) (?:al inicio|a la pantalla de inicio)$")

    private val BATTERY = Regex(
        "^(?:(?:cuanta|que) bateria (?:me queda|tengo|hay|queda|le queda(?: al movil)?)|(?:como|cuanto) (?:esta|va|anda)(?: de)? (?:la )?bateria|(?:nivel de )?bateria|cuanta bateria)$",
    )
    private val PHONE = Regex("^como (?:esta|va) (?:el )?(?:movil|telefono)$")
    private val WEATHER = Regex(
        "^(?:(?:que|como) tiempo (?:hace|va a hacer)(?: hoy| manana)?|(?:va a llover|llovera|llueve)(?: hoy| manana)?|el tiempo(?: de hoy)?|que temperatura hace|cuantos grados hace|necesito paraguas(?: hoy)?)$",
    )
    private val AGENDA = Regex(
        "^(?:que tengo|que hay en (?:mi )?agenda|mi agenda|que eventos tengo|tengo algo|que planes tengo)(?: (hoy|manana|pasado manana|esta semana|la semana que viene|el (?:lunes|martes|miercoles|jueves|viernes|sabado|domingo)))?$",
    )
    private val NOTIFICATIONS = Regex(
        "^(?:(?:leeme|lee|dime|ensename)(?: mis| los| las)? (?:avisos|notificaciones|mensajes)|que (?:avisos|notificaciones|mensajes) tengo|tengo (?:avisos|notificaciones|mensajes)(?: nuevos)?)$",
    )

    private val CALL = Regex("^(?:llama|llamame|llamar) a (.+)$")
    /** «Llama a Laura mañana», «cuando salga del trabajo»: no es para ahora (eso lo entiende el modelo: un recordatorio…). */
    private val NOT_NOW = Regex("\\b(?:manana|luego|despues|mas tarde|esta tarde|esta noche|a las|cuando|si|antes de|en cuanto|dentro de|pasado|el (?:lunes|martes|miercoles|jueves|viernes|sabado|domingo))\\b")
    private val MESSAGE = Regex(
        "^(?:dile|escribele|escribe|mandale|manda|enviale|envia)(?: un (?:mensaje|whatsapp|wasap|sms))? a (\\S+(?: \\S+)?) (?:por (whatsapp|wasap|sms|mensaje) )?(?:que|diciendo) (.+)$",
    )
    private val ROUTE = Regex("^(?:llevame|como (?:llego|voy)|navega|ruta|indicaciones) (?:a|al|hasta|hacia|para ir a) (.+)$")
    private val SEARCH = Regex("^(?:busca|buscame|googlea)(?: en (?:internet|google))? (.+?)(?: en (?:internet|google))?$")
    private val FOCUS = Regex("^(?:(?:activa|empieza|pon|ponme|inicia) )?(?:el )?modo (?:concentracion|foco)(?: (?:durante |de |por )?(.+))?$|^concentrate(?: (?:durante |de |por )?(.+))?$")
    private val FOCUS_END = Regex("^(?:termina|acaba|quita|para|desactiva|sal de)(?: el)? (?:modo )?(?:la )?(?:concentracion|foco)$")
    private val GOAL = Regex(
        "^(?:(?:anade|apunta|pon|mete) (?:en|a) (?:mis|los) objetivos|(?:anade|apunta|pon) (?:un |el )?(?:nuevo )?objetivo|nuevo objetivo)(?: de)? (.+)$",
    )
    private val GOAL_AFTER = Regex(
        "^(?:anade|apunta|pon|mete) (.+) (?:en|a) (?:mis|los) objetivos(?: (?:para |de )?(todos los dias.*|cada dia|a diario|" +
            "(?:de )?entre semana|de lunes a viernes|(?:los|el) fines? de semana|(?:los|cada) (?:lunes|martes|miercoles|jueves|viernes|sabados?|domingos?).*))?$",
    )
    private val SPACE = Regex("^(?:cambia|pasa|ve|vete|cambiame|pon)(?: al| a)? (?:espacio|modo) (?:de )?(\\w+)$")
    private val MUSIC_BY = Regex("^(?:pon|ponme|reproduce)(?: algo de| musica de| canciones de| la musica de) (.+)$")
    private val OPEN_SETTINGS = Regex("^abre (?:los )?ajustes(?: de(?:l| la| los)? (wifi|bluetooth|datos|internet|pantalla|sonido|bateria|ubicacion|notificaciones|apps|aplicaciones|modo avion|no molestar))?$")

    /**
     * [q]: la frase normalizada y sin muletillas. [raw]: la original. [isApp]: si un nombre es una app
     * instalada (para no confundir «busca X en Spotify» con buscar en internet).
     */
    fun match(q: String, raw: String, isApp: (String) -> Boolean): Part.Call? {
        for ((name, rx) in TOGGLES) {
            rx.find(q)?.let { m -> return call("interruptor", "funcion" to name, "encender" to m.groupValues[1].isNotEmpty()) }
        }
        DND.find(q)?.let { m -> return call("no_molestar", "activar" to m.groupValues[1].isNotEmpty()) }
        if (SILENT.matches(q)) return call("modo_sonido", "modo" to "silencio")
        if (VIBRATE.matches(q)) return call("modo_sonido", "modo" to "vibracion")
        if (SOUND_ON.matches(q)) return call("modo_sonido", "modo" to "normal")

        BRIGHT_STEP.find(q)?.let { m ->
            val up = m.groupValues[1].startsWith("sub") || m.groupValues[1] == "aumenta"
            return call("brillo", "accion" to if (up) "subir" else "bajar")
        }
        BRIGHT_LEVEL.find(q)?.let { m -> return call("brillo", "accion" to "nivel", "nivel" to m.groupValues[1].toInt().coerceIn(1, 100)) }
        BRIGHT_MAX.find(q)?.let { m -> return call("brillo", "accion" to "nivel", "nivel" to if (m.groupValues[1] == "minimo") 5 else 100) }
        if (BRIGHT_AUTO.matches(q)) return call("brillo", "accion" to "automatico")

        VOLUME_LEVEL.find(q)?.let { m -> return call("volumen", "accion" to "nivel", "nivel" to m.groupValues[1].toInt().coerceIn(0, 100)) }
        VOLUME_MAX.find(q)?.let { m -> return call("volumen", "accion" to "nivel", "nivel" to if (m.groupValues[1] == "minimo") 5 else 100) }

        if (SCREENSHOT.matches(q)) return call("accion_sistema", "accion" to "captura")
        if (LOCK.matches(q)) return call("accion_sistema", "accion" to "bloquear")
        if (SHADE.matches(q)) return call("accion_sistema", "accion" to "notificaciones")
        if (QUICK_SETTINGS.matches(q)) return call("accion_sistema", "accion" to "ajustes_rapidos")
        if (RECENTS.matches(q)) return call("accion_sistema", "accion" to "recientes")
        if (HOME.matches(q)) return call("accion_sistema", "accion" to "inicio")

        if (BATTERY.matches(q)) return call("estado_movil", "solo" to "bateria")
        if (PHONE.matches(q)) return call("estado_movil")
        if (WEATHER.matches(q)) return call("el_tiempo")
        AGENDA.find(q)?.let { m -> return call("consultar_agenda", "cuando" to m.groupValues[1].ifEmpty { "hoy" }) }
        if (NOTIFICATIONS.matches(q)) return call("leer_avisos")

        CALL.find(q)?.let { m -> if (!NOT_NOW.containsMatchIn(m.groupValues[1])) return call("llamar", "contacto" to m.groupValues[1]) else return null }
        MESSAGE.find(q)?.let { m ->
            if (NOT_NOW.containsMatchIn(m.groupValues[1])) return null
            val via = when (m.groupValues[2]) {
                "whatsapp", "wasap" -> "whatsapp"
                "sms", "mensaje" -> "sms"
                else -> "auto"
            }
            val text = originalTail(raw, m.groupValues[3]) ?: m.groupValues[3]
            return call("enviar_mensaje", "contacto" to m.groupValues[1], "texto" to text.replaceFirstChar { it.uppercaseChar() }, "app" to via)
        }
        ROUTE.find(q)?.let { m -> return call("navegar", "destino" to (originalTail(raw, m.groupValues[1]) ?: m.groupValues[1])) }
        SEARCH.find(q)?.let { m ->
            val what = m.groupValues[1]
            // «Busca Running en Spotify» es para la app, no para internet.
            Regex(" en (\\w+(?: \\w+)?)$").find(what)?.let { inApp -> if (isApp(inApp.groupValues[1])) return null }
            return call("buscar_en_internet", "consulta" to (originalTail(raw, what) ?: what))
        }

        if (FOCUS_END.matches(q)) return call("concentracion", "minutos" to 0)
        FOCUS.find(q)?.let { m ->
            val how = m.groupValues[1].ifEmpty { m.groupValues[2] }
            val minutes = if (how.isEmpty()) 60 else (SpanishWhen.duration(how)?.div(60) ?: return null)
            return call("concentracion", "minutos" to minutes.coerceIn(1, 600))
        }
        GOAL.find(q)?.let { m ->
            val text = originalTail(raw, m.groupValues[1]) ?: m.groupValues[1]
            return call("objetivos", "accion" to "anadir", "texto" to text.replaceFirstChar { it.uppercaseChar() })
        }
        GOAL_AFTER.find(q)?.let { m ->
            // «Añade estudiar a mis objetivos de lunes a viernes»: el objetivo y, detrás, cuándo se repite.
            val what = m.groupValues[1]
            val text = originalWords(raw, what) ?: what
            val repeat = m.groupValues.getOrNull(2).orEmpty()
            return call("objetivos", "accion" to "anadir", "texto" to (text + if (repeat.isNotEmpty()) " $repeat" else "").replaceFirstChar { it.uppercaseChar() })
        }
        SPACE.find(q)?.let { m -> return call("cambiar_espacio", "nombre" to m.groupValues[1]) }
        MUSIC_BY.find(q)?.let { m -> return call("musica", "accion" to "buscar", "consulta" to (originalTail(raw, m.groupValues[1]) ?: m.groupValues[1])) }
        OPEN_SETTINGS.find(q)?.let { m ->
            val which = when (val w = m.groupValues[1]) {
                "" -> "general"
                "aplicaciones" -> "apps"
                "modo avion" -> "modo_avion"
                "no molestar" -> "no_molestar"
                else -> w
            }
            return call("abrir_ajuste", "ajuste" to which)
        }
        return null
    }

    /**
     * El trozo final de la frase original que corresponde a [tail] (ya normalizado), para copiar un
     * mensaje u objetivo con sus mayúsculas, acentos y signos. null si no se encuentra.
     */
    fun originalTail(raw: String, tail: String): String? {
        val words = tail.trim().split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        // Sin «por favor», «porfa»… del final (la frase normalizada ya no los tiene).
        val original = raw.trim().trimEnd('.', '!', '?', ' ')
            .replace(Regex("[,\\s]+(?:por favor|porfa|porfi|anda|gracias)[.!?]*$", RegexOption.IGNORE_CASE), "")
            .trimEnd('.', '!', '?', ' ', ',')
        val tokens = original.split(Regex("\\s+"))
        if (tokens.size < words.size) return null
        val candidate = tokens.takeLast(words.size)
        val normal = candidate.joinToString(" ") { token(it) }
        return if (normal == words.joinToString(" ")) candidate.joinToString(" ").trim(',', ';', ':') else null
    }

    /** Como [originalTail], pero las palabras pueden estar en cualquier parte de la frase («añade «X» a mis objetivos…»). */
    fun originalWords(raw: String, part: String): String? {
        val words = part.trim().split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        val tokens = raw.trim().split(Regex("\\s+"))
        val normal = tokens.map { token(it) }
        for (i in 0..tokens.size - words.size) {
            if (normal.subList(i, i + words.size) == words) return tokens.subList(i, i + words.size).joinToString(" ").trim(',', ';', ':', '.', '!', '?', '¿', '¡')
        }
        return null
    }

    private fun token(word: String): String =
        com.monso.launcher.search.LocalSearch.normalize(word).replace(Regex("[^a-z0-9ñ%:.-]"), "").replace(Regex("[:.](?!\\d)|(?<!\\d)[:.]"), "")
}
