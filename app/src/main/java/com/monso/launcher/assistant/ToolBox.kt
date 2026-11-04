package com.monso.launcher.assistant

import android.Manifest
import android.content.Context
import com.monso.launcher.agent.MonsoAccessibility
import com.monso.launcher.ai.Part
import com.monso.launcher.ai.Tool
import com.monso.launcher.ai.argBool
import com.monso.launcher.ai.argInt
import com.monso.launcher.ai.argString
import com.monso.launcher.ai.argStrings
import com.monso.launcher.brain.BrainAssets
import com.monso.launcher.data.AppGraph
import com.monso.launcher.data.contacts.ContactCandidate
import com.monso.launcher.data.media.MediaHub
import com.monso.launcher.data.notifications.NotifItem
import com.monso.launcher.data.notifications.NotificationsHub
import com.monso.launcher.data.weather.weatherReport
import com.monso.launcher.search.LocalSearch
import com.monso.launcher.system.DeviceActions
import com.monso.launcher.system.SystemActions
import com.monso.launcher.wellbeing.Scheduler
import com.monso.launcher.wellbeing.formatMinutes
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class ToolOutput(val text: String, val error: Boolean = false)

/**
 * Una llamada o un mensaje esperando a que el usuario diga a cuál de varios contactos parecidos ([options], con su
 * nombre para elegir). [runId]: la petición que lo preguntó (para enseñar las opciones en ella).
 */
class PendingContact(
    val runId: Long,
    val action: String,
    val said: String,
    val text: String?,
    val app: String?,
    val options: List<ContactCandidate>,
    val labels: List<String>,
    val at: Long = System.currentTimeMillis(),
)

/** Las acciones que la IA puede hacer en el móvil, y cómo se hacen. */
class ToolBox(private val context: Context, private val graph: AppGraph) {
    private val spanish = Locale.forLanguageTag("es-ES")

    /** Números de aviso que ve la IA → clave real de la notificación. */
    private val notifIds = HashMap<Int, String>()

    /** Con el cerebro del móvil: los mensajes tienen que salir de lo que ha dicho el usuario. */
    @Volatile var strictMessages = false

    /** Lo último que ha dicho el usuario (lo de ahora primero), para comprobar los mensajes. */
    @Volatile var userSaid: List<String> = emptyList()

    /** Mensaje pendiente de confirmar («¿le digo «…»?»). */
    private var pendingText: String? = null

    /** La petición que se está atendiendo (la pone el asistente antes de usar las herramientas). */
    @Volatile var currentRun: Long = 0L

    /** «¿A cuál de estas Lauras?»: la llamada o el mensaje que espera respuesta. */
    @Volatile var pendingContact: PendingContact? = null

    /** La última alarma que ha puesto Monso (hora, minutos y cuándo la puso), por si el usuario la corrige. */
    @Volatile private var lastAlarm: Triple<Int, Int, Long>? = null

    /**
     * null si se puede enviar; si no, la pregunta para confirmarlo. Si el usuario acaba de decir «sí»
     * a ese mismo texto, se envía.
     */
    private fun checkMessage(to: String, text: String): String? {
        if (!strictMessages) return null
        val wanted = contentWords(text)
        if (wanted.isEmpty()) return null
        val said = contentWords(userSaid.joinToString(" "))
        if (wanted.count { it in said } * 2 >= wanted.size) return null
        val now = LocalSearch.normalize(userSaid.firstOrNull().orEmpty())
        if (pendingText == LocalSearch.normalize(text) && Regex("^(si|vale|venga|dale|claro|envialo|mandalo|ok|de acuerdo|perfecto|correcto|eso)\\b").containsMatchIn(now)) {
            pendingText = null
            return null
        }
        pendingText = LocalSearch.normalize(text)
        return "No lo he enviado: el usuario no ha dicho ese texto. Pregúntale si quiere que le diga a $to «$text»."
    }

    private fun contentWords(text: String): Set<String> =
        LocalSearch.normalize(text).split(Regex("[^a-z0-9ñ]+")).filter { it.length >= 3 && it !in STOPWORDS }.toSet()

    /** Las herramientas, compartidas con el banco de pruebas del cerebro (assets/cerebro/herramientas.json). */
    val definitions: List<Tool> by lazy { BrainAssets.tools(context, BrainAssets.TOOLS) }

    // ------------------------------------------------------------ contexto para la IA

    private fun visibleNotifications(): List<NotifItem> =
        NotificationsHub.items.value.filter { !graph.isProtected(it.packageName) }

    /** Avisos numerados para la IA. Los de banca y pagos no se incluyen. */
    fun notificationLines(max: Int): List<String> {
        notifIds.clear()
        val now = System.currentTimeMillis()
        return visibleNotifications().take(max).mapIndexed { i, n ->
            val number = i + 1
            notifIds[number] = n.key
            val minutes = ((now - n.time) / 60_000L).coerceAtLeast(0)
            val reply = if (n.reply != null) " · se puede responder" else ""
            "[$number] ${graph.labelFor(n.packageName)} · ${n.title}: ${n.text.take(140)} (hace $minutes min$reply)"
        }
    }

    private fun notifByNumber(number: Int?): NotifItem? {
        val key = number?.let { notifIds[it] } ?: return null
        return NotificationsHub.items.value.firstOrNull { it.key == key }
    }

    // ------------------------------------------------------------ descripción de cada paso

    fun describe(call: Part.Call): String {
        val a = call.args
        return when (call.name) {
            "abrir_app" -> "Abro ${a.argString("app").orEmpty()}"
            "llamar" -> "Llamo a ${a.argString("contacto").orEmpty()}"
            "enviar_mensaje" -> "Escribo a ${a.argString("contacto").orEmpty()}: «${a.argString("texto").orEmpty().take(60)}»"
            "leer_avisos" -> "Miro tus avisos"
            "responder_aviso" -> "Respondo: «${a.argString("texto").orEmpty().take(60)}»"
            "descartar_avisos" -> "Quito avisos"
            "poner_alarma" -> alarmTime(a)?.let { (h, m) -> "Alarma a las %d:%02d".format(h, m) } ?: "Pongo una alarma"
            "poner_temporizador" -> timerSeconds(a)?.let { "Temporizador de ${formatDuration(it)}" } ?: "Pongo un temporizador"
            "crear_evento" -> "Creo el evento «${a.argString("titulo").orEmpty()}»"
            "crear_recordatorio" -> "Te lo recuerdo: «${a.argString("texto").orEmpty().take(50)}»"
            "consultar_agenda" -> "Miro tu agenda"
            "buscar_en_internet" -> "Busco «${a.argString("consulta").orEmpty()}»"
            "navegar" -> "Navegación a ${a.argString("destino").orEmpty()}"
            "linterna" -> if (a.argBool("encender") == false) "Apago la linterna" else "Enciendo la linterna"
            "volumen" -> "Ajusto el volumen"
            "no_molestar" -> if (a.argBool("activar") == false) "Quito No molestar" else "Activo No molestar"
            "musica" -> when (a.argString("accion")) {
                "pausar" -> "Pauso la música"
                "siguiente" -> "Siguiente canción"
                "anterior" -> "Canción anterior"
                "buscar" -> "Pongo «${a.argString("consulta").orEmpty()}»"
                else -> "Reproduzco la música"
            }
            "objetivos" -> when (a.argString("accion")) {
                "anadir" -> "Añado el objetivo «${a.argString("texto").orEmpty()}»"
                "completar" -> "Marco como hecho «${a.argString("texto").orEmpty()}»"
                "quitar" -> "Quito el objetivo «${a.argString("texto").orEmpty()}»"
                else -> "Miro tus objetivos"
            }
            "cambiar_espacio" -> "Paso al espacio ${a.argString("nombre").orEmpty()}"
            "concentracion" -> if ((a.argInt("minutos") ?: 0) == 0) "Termino la concentración" else "Concentración durante ${a.argInt("minutos")} min"
            "limite_app" -> "Límite para ${a.argString("app").orEmpty()}"
            "el_tiempo" -> "Miro el tiempo"
            "uso_del_movil" -> "Miro tu uso de hoy"
            "abrir_ajuste" -> "Abro los ajustes"
            "modo_sonido" -> when (a.argString("modo")) {
                "silencio" -> "Pongo el móvil en silencio"
                "vibracion" -> "Pongo el móvil en vibración"
                else -> "Pongo el sonido normal"
            }
            "brillo" -> when (a.argString("accion")) {
                "subir" -> "Subo el brillo"
                "bajar" -> "Bajo el brillo"
                "automatico" -> "Brillo automático"
                else -> "Brillo al ${a.argInt("nivel") ?: 50} %"
            }
            "interruptor" -> (if (a.argBool("encender") == false) "Apago " else "Enciendo ") + (TOGGLE_NAMES[a.argString("funcion")] ?: a.argString("funcion").orEmpty())
            "accion_sistema" -> when (a.argString("accion")) {
                "bloquear" -> "Bloqueo la pantalla"
                "captura" -> "Hago una captura"
                "notificaciones" -> "Abro las notificaciones"
                "ajustes_rapidos" -> "Abro los ajustes rápidos"
                "recientes" -> "Abro las apps recientes"
                "inicio" -> "Vuelvo al inicio"
                else -> "Vuelvo atrás"
            }
            "estado_movil" -> if (a.argString("solo") == "bateria") "Miro la batería" else "Miro cómo está el móvil"
            "leer_pantalla" -> "Leo la pantalla"
            "controlar_pantalla" -> "Uso las apps por ti"
            else -> call.name
        }
    }

    // ------------------------------------------------------------ ejecución

    /** La última herramienta que se ha usado, para saber a qué se refiere una corrección. */
    @Volatile var lastTool: String? = null
        private set

    /**
     * «Mejor a las 8» (o «no, a las 8») justo después de poner una alarma: la orden para cambiarla, sin
     * pasar por el modelo. null si no es eso.
     */
    fun alarmCorrection(query: String): Part.Call? {
        val (_, _, at) = lastAlarm ?: return null
        if (lastTool != "poner_alarma" || System.currentTimeMillis() - at > 30 * 60_000L || !isCorrection(query)) return null
        val (h, m) = SpanishWhen.timeOfDay(LocalSearch.normalize(query)) ?: return null
        return Part.Call(
            id = "local_" + System.nanoTime(),
            name = "poner_alarma",
            args = JsonObject(mapOf("hora" to JsonPrimitive(h), "minutos" to JsonPrimitive(m))),
        )
    }

    suspend fun execute(call: Part.Call): ToolOutput {
        lastTool = call.name
        val a = call.args
        return when (call.name) {
            "abrir_app" -> {
                val app = graph.findApp(a.argString("app").orEmpty()) ?: return ToolOutput("No encuentro esa app.", true)
                if (graph.apps.launch(app, null, null)) ToolOutput("Abierta ${app.label}.") else ToolOutput("No he podido abrir ${app.label}.", true)
            }
            "llamar" -> call(a.argString("contacto").orEmpty())
            "enviar_mensaje" -> sendMessage(a.argString("contacto").orEmpty(), a.argString("texto").orEmpty(), a.argString("app") ?: "auto")
            "leer_avisos" -> {
                val lines = notificationLines(15)
                ToolOutput(if (lines.isEmpty()) "No hay avisos." else lines.joinToString("\n"))
            }
            "responder_aviso" -> {
                val item = notifByNumber(a.argInt("aviso")) ?: return ToolOutput("Ese aviso ya no está.", true)
                val text = a.argString("texto") ?: return ToolOutput("Falta el texto.", true)
                checkMessage(item.title, text)?.let { return ToolOutput(it, true) }
                if (item.reply == null) return ToolOutput("Ese aviso no deja responder desde fuera de la app.", true)
                if (NotificationsHub.reply(context, item, text)) ToolOutput("Respondido a ${item.title}.") else ToolOutput("La app no ha aceptado la respuesta.", true)
            }
            "descartar_avisos" -> {
                if (a.argBool("todos") == true) {
                    val all = visibleNotifications()
                    NotificationsHub.dismissAll(all)
                    ToolOutput("Quitados ${all.size} avisos.")
                } else {
                    val items = a.argStrings("avisos").mapNotNull { notifByNumber(it.toIntOrNull()) }
                    NotificationsHub.dismissAll(items)
                    ToolOutput("Quitados ${items.size} avisos.")
                }
            }
            "poner_alarma" -> {
                val (h, m) = alarmTime(a) ?: return ToolOutput("No entiendo a qué hora; dímela como «a las 7 y media».", true)
                // «Pon una alarma a las 7» → «mejor a las 8»: se cambia la que acaba de poner, no se añade otra.
                val previous = lastAlarm?.takeIf { (ph, pm, at) ->
                    (ph != h || pm != m) && System.currentTimeMillis() - at < 30 * 60_000L && isCorrection(userSaid.firstOrNull())
                }
                val removed = previous?.let { (ph, pm, _) -> DeviceActions.dismissAlarm(context, ph, pm).also { ok -> if (ok) Thread.sleep(500) } }
                if (!DeviceActions.setAlarm(context, h, m, a.argString("etiqueta"))) return ToolOutput("La app de reloj no ha aceptado la alarma.", true)
                lastAlarm = Triple(h, m, System.currentTimeMillis())
                // Sin esperar: la respuesta sale ya y el Reloj se cierra en cuanto aparezca.
                if (removed == true) graph.scope.launch(kotlinx.coroutines.Dispatchers.Default) { leaveClock() }
                val time = "%d:%02d".format(h, m)
                val before = previous?.let { (ph, pm, _) -> "%d:%02d".format(ph, pm) }
                when {
                    before == null -> ToolOutput("Alarma puesta a las $time.")
                    removed == true -> ToolOutput("Cambiada: la alarma de las $before pasa a las $time.")
                    else -> ToolOutput("Alarma puesta a las $time. La de las $before sigue puesta: quítala en el Reloj si ya no la quieres.")
                }
            }
            "poner_temporizador" -> {
                val seconds = timerSeconds(a) ?: 0
                if (seconds <= 0) return ToolOutput("Falta cuánto dura; dímelo como «10 minutos».", true)
                if (DeviceActions.setTimer(context, seconds, a.argString("etiqueta"))) ToolOutput("Temporizador de ${formatDuration(seconds)} en marcha.") else ToolOutput("La app de reloj no ha aceptado el temporizador.", true)
            }
            "crear_evento" -> createEvent(a.argString("titulo").orEmpty(), a.argString("inicio"), a.argInt("duracion_minutos") ?: 60, a.argString("lugar"))
            "crear_recordatorio" -> {
                val at = parseDateTime(a.argString("cuando")) ?: return ToolOutput("No entiendo cuándo; dímelo como «mañana a las 9» o «dentro de 20 minutos».", true)
                if (at <= System.currentTimeMillis()) return ToolOutput("Esa hora ya ha pasado.", true)
                val text = a.argString("texto") ?: return ToolOutput("Falta qué recordar.", true)
                Scheduler.addReminder(context, at, text)
                ToolOutput("Te lo recordaré ${formatWhen(at)}.")
            }
            "consultar_agenda" -> {
                val (from, to) = a.argInt("dias")?.takeIf { (a["dias"] as? JsonPrimitive)?.isString != true }
                    ?.let { LocalDate.now() to LocalDate.now().plusDays(it.coerceIn(1, 14).toLong()) }
                    ?: SpanishWhen.dayRange(a.argString("cuando"))
                agenda(from, to)
            }
            "buscar_en_internet" -> {
                val q = a.argString("consulta") ?: return ToolOutput("Falta qué buscar.", true)
                // El cerebro del móvil a veces busca en internet lo que sabe contestar («¿cuál es la capital de Francia?»).
                if (strictMessages && !wantsWebSearch(userSaid.firstOrNull())) {
                    return ToolOutput("No lo busques en internet: contesta tú, en una frase, con lo que sepas.", true)
                }
                SystemActions.webSearch(context, q)
                ToolOutput("Abierta la búsqueda.")
            }
            "navegar" -> {
                val dest = a.argString("destino") ?: return ToolOutput("Falta el destino.", true)
                if (DeviceActions.navigate(context, dest, a.argString("modo"))) ToolOutput("Navegación abierta.") else ToolOutput("No he podido abrir el mapa.", true)
            }
            "linterna" -> {
                val on = a.argBool("encender") ?: true
                if (DeviceActions.setTorch(context, on)) ToolOutput(if (on) "Linterna encendida." else "Linterna apagada.") else ToolOutput("No puedo usar la linterna ahora.", true)
            }
            "volumen" -> ToolOutput(DeviceActions.volume(context, a.argString("accion") ?: "nivel", a.argInt("nivel")))
            "no_molestar" -> {
                val on = a.argBool("activar") ?: true
                if (DeviceActions.setDnd(context, on) != null) {
                    ToolOutput(if (on) "No molestar activado." else "No molestar desactivado.")
                } else {
                    ToolOutput("Necesito permiso para No molestar: actívalo en Personalizar › Monso.", true)
                }
            }
            "musica" -> music(a.argString("accion") ?: "reproducir", a.argString("consulta"))
            "objetivos" -> goals(a.argString("accion") ?: "listar", a.argString("texto"))
            "cambiar_espacio" -> {
                val q = LocalSearch.normalize(a.argString("nombre").orEmpty())
                val spaces = graph.config.current.spaces
                val index = spaces.indexOfFirst { LocalSearch.normalize(it.name) == q }.takeIf { it >= 0 }
                    ?: spaces.indexOfFirst { LocalSearch.normalize(it.name).contains(q) || q.contains(LocalSearch.normalize(it.name)) }
                if (index < 0) return ToolOutput("No hay ningún espacio con ese nombre. Hay: ${spaces.joinToString { it.name }}.", true)
                graph.goToSpace(index)
                ToolOutput("Ahora estás en ${spaces[index].name}.")
            }
            "concentracion" -> {
                val minutes = a.argInt("minutos") ?: graph.config.current.wellbeing.focusMinutes
                if (minutes <= 0) {
                    graph.focus.end(notify = false)
                    ToolOutput("Concentración terminada.")
                } else if (graph.focus.focusIndex() < 0) {
                    ToolOutput("No tienes un espacio de concentración.", true)
                } else {
                    graph.focus.start(minutes)
                    val end = LocalDateTime.now().plusMinutes(minutes.toLong())
                    ToolOutput("Concentración hasta las %02d:%02d.".format(end.hour, end.minute))
                }
            }
            "limite_app" -> {
                val app = graph.findApp(a.argString("app").orEmpty()) ?: return ToolOutput("No encuentro esa app.", true)
                val said = a.argString("tiempo")
                val minutes = when {
                    said != null && Regex("sin|quit|ningun|nada|^0").containsMatchIn(LocalSearch.normalize(said)) -> 0
                    said != null -> SpanishWhen.duration(said)?.let { (it + 59) / 60 } ?: return ToolOutput("No entiendo cuánto tiempo; dímelo como «media hora».", true)
                    else -> a.argInt("minutos") ?: 0
                }
                graph.config.update { c -> c.copy(limits = if (minutes <= 0) c.limits - app.packageName else c.limits + (app.packageName to minutes)) }
                val warn = if (!MonsoAccessibility.isEnabled(context)) " Para que funcione, activa el servicio de accesibilidad de Monso." else ""
                ToolOutput((if (minutes <= 0) "Quitado el límite de ${app.label}." else "Límite de ${formatMinutes(minutes)} al día para ${app.label}.") + warn)
            }
            "el_tiempo" -> {
                graph.weather.refresh(graph.config.current.weather)
                val w = graph.weather.weather.value ?: return ToolOutput("No sé el tiempo ahora: revisa la ubicación en Personalizar › Inicio.", true)
                ToolOutput(weatherReport(w))
            }
            "uso_del_movil" -> usage()
            "abrir_ajuste" -> {
                DeviceActions.openSetting(context, a.argString("ajuste") ?: "general")
                ToolOutput("Abiertos los ajustes.")
            }
            "modo_sonido" -> DeviceActions.setRinger(context, a.argString("modo") ?: "normal").let { (ok, text) -> ToolOutput(text, !ok) }
            "brillo" -> DeviceActions.brightness(context, a.argString("accion") ?: "nivel", a.argInt("nivel")).let { (ok, text) -> ToolOutput(text, !ok) }
            "interruptor" -> toggle(a.argString("funcion").orEmpty(), a.argBool("encender") ?: true)
            "accion_sistema" -> systemAction(a.argString("accion").orEmpty())
            "estado_movil" -> ToolOutput(if (a.argString("solo") == "bateria") DeviceActions.batteryLine(context) else DeviceActions.phoneStatus(context))
            "leer_pantalla" -> readScreen()
            else -> ToolOutput("No conozco esa herramienta.", true)
        }
    }

    // ------------------------------------------------------------ detalles

    /** A quién se refiere: un contacto claro, una pregunta («¿a cuál?») o que no está. */
    private sealed interface Who {
        data class Found(val name: String, val number: String) : Who
        data class Answer(val output: ToolOutput) : Who
    }

    /**
     * El contacto al que se refiere [who]. Si varios se parecen igual («Laura» con cuatro Lauras), no se elige a ciegas:
     * se pregunta a cuál, y la llamada o el mensaje quedan esperando la respuesta ([pendingContact]).
     */
    private fun resolveContact(who: String, action: String, text: String?, app: String?): Who {
        if (!DeviceActions.has(context, Manifest.permission.READ_CONTACTS)) {
            return Who.Answer(ToolOutput("Necesito permiso de contactos: actívalo en Personalizar › Permisos.", true))
        }
        var term = who.trim()
        var hits = graph.contacts.candidates(term)
        if (hits.isEmpty()) {
            for (alternative in ContactChoice.alternatives(term)) {
                hits = graph.contacts.candidates(alternative)
                if (hits.isNotEmpty()) {
                    term = alternative
                    break
                }
            }
        }
        if (hits.isEmpty()) return Who.Answer(ToolOutput("No encuentro a «$who» en tus contactos (con teléfono).", true))
        return when (val decision = ContactChoice.decide(term, hits.map { it.name }, hits.map { it.starred })) {
            is ContactChoice.Decision.One -> hits[decision.index].let { Who.Found(it.name, it.number) }
            is ContactChoice.Decision.Several -> {
                val options = decision.indices.take(ContactChoice.MAX_OPTIONS).map { hits[it] }
                val labels = ContactChoice.labels(options.map { it.name }, options.map { it.number })
                pendingContact = PendingContact(currentRun, action, who, text, app, options, labels)
                Who.Answer(ToolOutput(ContactChoice.question(action, who, labels, decision.indices.size)))
            }
            ContactChoice.Decision.None -> Who.Answer(ToolOutput("No encuentro a «$who» en tus contactos.", true))
        }
    }

    /** Hace la llamada o el mensaje que esperaban a que el usuario eligiera el contacto. */
    suspend fun completeContact(pending: PendingContact, index: Int): ToolOutput {
        val chosen = pending.options.getOrNull(index) ?: return ToolOutput("No sé a cuál te refieres.", true)
        return if (pending.action == "llamar") {
            callNumber(chosen.name, chosen.number)
        } else {
            deliverMessage(chosen.name, chosen.number, pending.text.orEmpty(), pending.app ?: "auto")
        }
    }

    private fun call(who: String): ToolOutput {
        if (who.isBlank()) return ToolOutput("Falta a quién llamar.", true)
        val digits = who.filter { it.isDigit() }
        if (digits.length >= 6) {
            return if (DeviceActions.call(context, who)) ToolOutput("Llamando al $who.") else ToolOutput("No he podido llamar.", true)
        }
        return when (val found = resolveContact(who, "llamar", null, null)) {
            is Who.Answer -> found.output
            is Who.Found -> callNumber(found.name, found.number)
        }
    }

    private fun callNumber(name: String, number: String): ToolOutput {
        val direct = DeviceActions.has(context, Manifest.permission.CALL_PHONE)
        return if (DeviceActions.call(context, number)) {
            ToolOutput(if (direct) "Llamando a $name." else "He abierto el teléfono con el número de $name; pulsa llamar.")
        } else {
            ToolOutput("No he podido llamar a $name.", true)
        }
    }

    private suspend fun sendMessage(who: String, text: String, app: String): ToolOutput {
        if (who.isBlank() || text.isBlank()) return ToolOutput("Faltan el contacto o el texto.", true)
        checkMessage(who, text)?.let { return ToolOutput(it, true) }
        val q = LocalSearch.normalize(who)
        // Si esa persona (y solo una) tiene un aviso al que se puede responder, es lo más rápido y no abre nada.
        if (app != "sms") {
            val notifs = NotificationsHub.items.value.filter { n ->
                n.reply != null && !graph.isProtected(n.packageName) && LocalSearch.normalize(n.title).let { it == q || it.startsWith("$q ") || it.contains(q) }
            }.distinctBy { LocalSearch.normalize(it.title) }
            val notif = notifs.singleOrNull()
            if (notif != null && NotificationsHub.reply(context, notif, text)) {
                return ToolOutput("Enviado a ${notif.title} respondiendo a su aviso de ${graph.labelFor(notif.packageName)}.")
            }
        }
        val digits = who.filter { it.isDigit() }
        if (digits.length >= 6) return deliverMessage(who, who, text, app)
        return when (val found = resolveContact(who, "enviar_mensaje", text, app)) {
            is Who.Answer -> found.output
            is Who.Found -> deliverMessage(found.name, found.number, text, app)
        }
    }

    private suspend fun deliverMessage(name: String, number: String, text: String, app: String): ToolOutput {
        val accessibility = MonsoAccessibility.instance
        if (app == "sms") {
            if (DeviceActions.sendSms(context, number, text)) return ToolOutput("SMS enviado a $name.")
            DeviceActions.openSmsComposer(context, number, text)
            if (accessibility != null && accessibility.clickSendButton()) return ToolOutput("SMS enviado a $name.")
            return ToolOutput("Te he dejado el SMS escrito para $name; pulsa enviar.")
        }
        if (DeviceActions.openWhatsAppChat(context, number, text)) {
            if (accessibility != null && accessibility.clickSendButton()) {
                kotlinx.coroutines.delay(600)
                accessibility.goHome()
                return ToolOutput("Enviado a $name por WhatsApp.")
            }
            return ToolOutput("Te he dejado el mensaje escrito en WhatsApp para $name; pulsa enviar. (Con el servicio de accesibilidad activo, lo envío yo.)")
        }
        if (DeviceActions.sendSms(context, number, text)) return ToolOutput("No tienes WhatsApp, así que se lo he enviado por SMS a $name.")
        DeviceActions.openSmsComposer(context, number, text)
        return ToolOutput("Te he dejado el SMS escrito para $name; pulsa enviar.")
    }

    private fun createEvent(title: String, start: String?, minutes: Int, place: String?): ToolOutput {
        if (title.isBlank()) return ToolOutput("Falta el título.", true)
        val begin = parseDateTime(start) ?: return ToolOutput("No entiendo cuándo es; dímelo como «el martes a las 17:00».", true)
        val end = begin + minutes.coerceIn(5, 24 * 60) * 60_000L
        val id = DeviceActions.insertEvent(context, title, begin, end, place)
        return if (id != null) {
            ToolOutput("Evento «$title» creado para ${formatWhen(begin)}.")
        } else {
            DeviceActions.openNewEvent(context, title, begin, end, place)
            ToolOutput("He abierto el calendario con el evento listo; guárdalo tú (o dame permiso para escribir en el calendario).")
        }
    }

    private fun agenda(fromDay: LocalDate, toDay: LocalDate): ToolOutput {
        if (!graph.calendar.granted()) return ToolOutput("Necesito permiso de calendario: actívalo en Personalizar › Permisos.", true)
        val zone = ZoneId.systemDefault()
        val from = fromDay.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = toDay.atStartOfDay(zone).toInstant().toEpochMilli()
        val events = graph.calendar.between(from, to, 25)
        if (events.isEmpty()) return ToolOutput("No hay eventos en ese periodo.")
        val day = DateTimeFormatter.ofPattern("EEEE d", spanish)
        val lines = events.map { (e, allDay) ->
            val start = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.begin), if (allDay) ZoneId.of("UTC") else zone)
            val time = if (allDay) "todo el día" else "%02d:%02d".format(start.hour, start.minute)
            "${start.format(day)} · $time · ${e.title}" + (e.location?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
        }
        return ToolOutput(lines.joinToString("\n"))
    }

    /**
     * Al quitar una alarma, el Reloj se abre encima de lo que hubiera: se cierra para volver a donde estabas
     * (necesita el servicio de accesibilidad; si no, el Reloj se queda a la vista).
     */
    private suspend fun leaveClock() {
        if (MonsoAccessibility.instance == null) return
        // El servicio se pide cada vez: Android puede reconectarlo mientras tanto (y el de antes ya no ve nada).
        fun clockInFront(): Boolean {
            val service = MonsoAccessibility.instance ?: return false
            val root = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull()
            return (root ?: MonsoAccessibility.foreground.value.orEmpty()).contains("clock")
        }
        // Tarda un poco en salir (y antes pasan sus pantallas de paso; la primera vez, más): se espera a verlo y a
        // que se asiente.
        var seen = false
        for (i in 0 until 60) {
            kotlinx.coroutines.delay(250)
            if (clockInFront()) {
                seen = true
                break
            }
        }
        if (!seen) return
        repeat(3) {
            kotlinx.coroutines.delay(900)
            if (!clockInFront()) return
            android.util.Log.i("MonsoHerramientas", "Cierro el Reloj tras quitar la alarma")
            MonsoAccessibility.instance?.goBack()
        }
    }

    /** «a las 7 y media», «18:15»… (o, por compatibilidad, hora y minutos como números). */
    private fun alarmTime(a: JsonObject): Pair<Int, Int>? {
        val hora = a["hora"] as? JsonPrimitive ?: return null
        if (!hora.isString) return a.argInt("hora")?.takeIf { it in 0..23 }?.let { it to (a.argInt("minutos") ?: 0).coerceIn(0, 59) }
        return SpanishWhen.timeOfDay(hora.content)?.takeIf { (h, m) -> h in 0..23 && m in 0..59 }
    }

    private fun timerSeconds(a: JsonObject): Int? =
        SpanishWhen.duration(a.argString("duracion"))
            ?: ((a.argInt("minutos") ?: 0) * 60 + (a.argInt("segundos") ?: 0)).takeIf { it > 0 }

    private fun music(action: String, query: String?): ToolOutput = when (if (action == "reproducir" && !query.isNullOrBlank()) "buscar" else action) {
        "pausar" -> if (MediaHub.pause()) ToolOutput("Pausado.") else ToolOutput("No hay nada sonando.", true)
        "siguiente" -> if (MediaHub.next()) ToolOutput("Siguiente.") else ToolOutput("No hay nada sonando.", true)
        "anterior" -> if (MediaHub.previous()) ToolOutput("Anterior.") else ToolOutput("No hay nada sonando.", true)
        "buscar" -> {
            if (query.isNullOrBlank()) {
                ToolOutput("Falta qué poner.", true)
            } else if (DeviceActions.playFromSearch(context, query, MediaHub.lastPackage())) {
                ToolOutput("Le he pedido a la app de música que ponga «$query».")
            } else {
                ToolOutput("No encuentro una app de música que lo acepte.", true)
            }
        }
        else -> if (MediaHub.play()) ToolOutput("Reproduciendo.") else if (DeviceActions.playFromSearch(context, "mi música", MediaHub.lastPackage())) ToolOutput("Abierta la música.") else ToolOutput("No hay ninguna app de música activa.", true)
    }

    private fun goals(action: String, text: String?): ToolOutput = when (action) {
        "anadir" -> graph.addGoal(text.orEmpty())?.let { added ->
            // «Estudiar (de lunes a viernes)» → «Añadido: «Estudiar», de lunes a viernes.»
            val repeat = Regex("^(.*) \\((.+)\\)$").find(added)
            ToolOutput(if (repeat != null) "Añadido: «${repeat.groupValues[1]}», ${repeat.groupValues[2]}." else "Añadido: «$added».")
        } ?: ToolOutput("Falta el objetivo.", true)
        "completar" -> graph.completeGoal(text.orEmpty())?.let { ToolOutput("Hecho: «$it».") } ?: ToolOutput("No encuentro ese objetivo.", true)
        "quitar" -> graph.removeGoal(text.orEmpty())?.let { ToolOutput("Quitado: «$it».") } ?: ToolOutput("No encuentro ese objetivo.", true)
        else -> {
            val goals = graph.goalsToday()
            if (goals.isEmpty()) ToolOutput("No hay objetivos para hoy.") else ToolOutput(goals.joinToString("\n") { (if (it.done) "✓ " else "· ") + it.text })
        }
    }

    private fun usage(): ToolOutput {
        val usage = graph.wellbeing.usage
        if (!usage.hasAccess()) return ToolOutput("Necesito el acceso al uso: actívalo en Personalizar › Bienestar.", true)
        val day = usage.today()
        val top = day.apps.take(5).joinToString("; ") { "${graph.labelFor(it.packageName)} ${formatMinutes(it.minutes)} (${it.opens} veces)" }
        return ToolOutput("Hoy: ${formatMinutes(day.totalMinutes)} de pantalla y ${day.unlocks} desbloqueos. Más usadas: $top.")
    }

    // ------------------------------------------------------------ el móvil en segundo plano

    /** Wifi, bluetooth, datos…: Android no deja tocarlos a las apps, así que se usan los ajustes rápidos. */
    private suspend fun toggle(function: String, on: Boolean): ToolOutput {
        val name = TOGGLE_NAMES[function] ?: return ToolOutput("No sé encender o apagar eso.", true)
        if (function == "rotacion") return DeviceActions.setAutoRotate(context, on).let { (ok, text) -> ToolOutput(text, !ok) }
        val service = MonsoAccessibility.instance
        if (service != null) {
            graph.assistant.closeUi()
            when (service.toggleQuickSetting(TOGGLE_LABELS[function].orEmpty(), on)) {
                MonsoAccessibility.QuickToggle.Done -> return ToolOutput((if (on) "Encendido: " else "Apagado: ") + name + ".")
                MonsoAccessibility.QuickToggle.Already -> return ToolOutput("${name.replaceFirstChar { it.uppercaseChar() }} ya estaba ${if (on) "encendido" else "apagado"}.")
                MonsoAccessibility.QuickToggle.NotFound -> Unit
            }
        }
        DeviceActions.openToggleSettings(context, function)
        return ToolOutput(
            "Android no deja a las apps cambiar $name directamente, así que he abierto sus ajustes para que lo cambies tú" +
                if (service == null) " (con el servicio de accesibilidad de Monso lo haría yo)." else ".",
        )
    }

    private suspend fun systemAction(action: String): ToolOutput {
        val service = MonsoAccessibility.instance
            ?: return ToolOutput("Para eso necesito el servicio de accesibilidad de Monso: actívalo en Personalizar › Monso.", true)
        if (action != "bloquear") graph.assistant.closeUi()
        val ok = when (action) {
            "bloquear" -> service.lockScreen()
            "captura" -> service.takeScreenshotNow()
            "notificaciones" -> service.openNotificationShade()
            "ajustes_rapidos" -> service.openQuickSettings()
            "recientes" -> service.openRecents()
            "inicio" -> service.goHome()
            else -> service.goBack()
        }
        return if (ok) ToolOutput("Hecho.") else ToolOutput("Android no me ha dejado hacerlo.", true)
    }

    private suspend fun readScreen(): ToolOutput {
        val service = MonsoAccessibility.instance
            ?: return ToolOutput("Para leer la pantalla necesito el servicio de accesibilidad de Monso: actívalo en Personalizar › Monso.", true)
        graph.assistant.closeUi()
        val (pkg, text) = service.screenText() ?: return ToolOutput("Ahora no puedo leer la pantalla.", true)
        if (pkg.isNotBlank() && graph.isProtected(pkg)) return ToolOutput("Delante está ${graph.labelFor(pkg)}, que es una app protegida: no la leo.", true)
        if (text.isBlank()) return ToolOutput("En la pantalla de ${graph.labelFor(pkg)} no hay texto que pueda leer.")
        return ToolOutput("App delante: ${graph.labelFor(pkg)}. Textos: $text")
    }

    // ------------------------------------------------------------ fechas

    /** «2026-10-27 17:00», «mañana a las 5 de la tarde», «dentro de 20 minutos»… */
    fun parseDateTime(value: String?): Long? {
        val dt = SpanishWhen.parse(value) ?: return null
        return dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    /** «hoy a las 9:30», «mañana a las 18:00» o «el viernes 24 de octubre a las 10:00». */
    private fun formatWhen(at: Long): String {
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault())
        val today = LocalDate.now()
        val day = when (dt.toLocalDate()) {
            today -> "hoy"
            today.plusDays(1) -> "mañana"
            else -> "el " + dt.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", spanish))
        }
        return "%s a las %d:%02d".format(day, dt.hour, dt.minute)
    }

    private fun formatDuration(seconds: Int): String = when {
        seconds < 60 -> "$seconds s"
        seconds % 60 == 0 -> formatMinutes(seconds / 60)
        else -> "${seconds / 60} min ${seconds % 60} s"
    }

    companion object {
        const val SCREEN_TOOL = "controlar_pantalla"

        private val STOPWORDS = setOf(
            "que", "los", "las", "una", "uno", "unos", "unas", "del", "por", "para", "con", "sin", "pero", "como", "muy",
            "hola", "dile", "decirle", "mandale", "escribele", "enviale", "contestale", "respondele", "mensaje", "whatsapp", "sms",
            "ella", "ellos", "este", "esta", "eso", "esto", "ese", "esa", "mas", "les", "nos", "tus", "sus", "mis",
        )

        private val CORRECTION = Regex(
            "\\b(mejor|cambia\\w*|cambiar\\w*|en vez de|en lugar de|mueve\\w*|mover\\w*|retrasa\\w*|adelanta\\w*|corrige\\w*|que sea)\\b|^no\\b",
        )

        private val WEB_SEARCH = Regex(
            "\\b(busca\\w*|googlea\\w*|google|internet|en la web|navegador|noticias?|hoy|ayer|ultim[oa]s?|resultados?|partido|marcador|" +
                "precio|cuesta|cotiza\\w*|gano|gana|juega|horario|abierto|cierra|estreno|cartelera)\\b",
        )

        /** Si el usuario quiere buscar en internet o pregunta algo de actualidad que el modelo no puede saber. */
        fun wantsWebSearch(text: String?): Boolean = text != null && WEB_SEARCH.containsMatchIn(LocalSearch.normalize(text))

        /** «mejor a las 8», «no, a las 8», «cámbiala a las 8»: corrige lo que se acaba de pedir. */
        fun isCorrection(text: String?): Boolean = text != null && CORRECTION.containsMatchIn(LocalSearch.normalize(text))

        /**
         * Órdenes cuyo resultado ya es la respuesta («Alarma puesta a las 7:00.»): con el cerebro del móvil no
         * hace falta esperar a que el modelo lo cuente. Las de consultar (el tiempo, la agenda…) sí lo esperan.
         */
        val DIRECT = setOf(
            "abrir_app", "llamar", "enviar_mensaje", "responder_aviso", "descartar_avisos", "poner_alarma", "poner_temporizador",
            "crear_evento", "crear_recordatorio", "buscar_en_internet", "navegar", "linterna", "volumen", "modo_sonido", "no_molestar",
            "brillo", "interruptor", "accion_sistema", "musica", "objetivos", "cambiar_espacio", "concentracion", "limite_app",
            "abrir_ajuste", SCREEN_TOOL,
        )

        /** Herramientas que solo funcionan con el servicio de accesibilidad de Monso activo. */
        val NEEDS_ACCESSIBILITY = setOf(SCREEN_TOOL, "leer_pantalla", "accion_sistema")

        /** Todas las que sabe hacer [execute] (lo comprueba una prueba contra herramientas.json). */
        val KNOWN = setOf(
            "abrir_app", "llamar", "enviar_mensaje", "leer_avisos", "responder_aviso", "descartar_avisos", "poner_alarma",
            "poner_temporizador", "crear_evento", "crear_recordatorio", "consultar_agenda", "buscar_en_internet", "navegar",
            "linterna", "volumen", "modo_sonido", "no_molestar", "brillo", "interruptor", "accion_sistema", "estado_movil",
            "leer_pantalla", "musica", "objetivos", "cambiar_espacio", "concentracion", "limite_app", "el_tiempo",
            "uso_del_movil", "abrir_ajuste", SCREEN_TOOL,
        )

        val TOGGLE_NAMES = mapOf(
            "wifi" to "el wifi", "bluetooth" to "el bluetooth", "datos" to "los datos móviles", "modo_avion" to "el modo avión",
            "ubicacion" to "la ubicación", "rotacion" to "la rotación automática", "ahorro_bateria" to "el ahorro de batería",
            "punto_acceso" to "el punto de acceso", "modo_oscuro" to "el modo oscuro",
        )

        /** Cómo se llaman los botones de los ajustes rápidos (HyperOS y Android, en español e inglés). */
        val TOGGLE_LABELS = mapOf(
            "wifi" to listOf("Wi-Fi", "Wifi", "WLAN", "Internet"),
            "bluetooth" to listOf("Bluetooth"),
            "datos" to listOf("Datos móviles", "Datos", "Datos de red móvil", "Mobile data"),
            "modo_avion" to listOf("Modo avión", "Modo de vuelo", "Airplane mode"),
            "ubicacion" to listOf("Ubicación", "GPS", "Location"),
            "ahorro_bateria" to listOf("Ahorro de batería", "Ahorro de energía", "Ahorro batería", "Battery saver"),
            "punto_acceso" to listOf("Punto de acceso", "Punto de acceso móvil", "Zona Wi-Fi", "Hotspot"),
            "modo_oscuro" to listOf("Modo oscuro", "Tema oscuro", "Dark mode", "Dark theme"),
        )
    }
}
