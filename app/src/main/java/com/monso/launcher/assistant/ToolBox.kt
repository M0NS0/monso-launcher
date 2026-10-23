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
import com.monso.launcher.ai.tool
import com.monso.launcher.data.AppGraph
import com.monso.launcher.data.media.MediaHub
import com.monso.launcher.data.notifications.NotifItem
import com.monso.launcher.data.notifications.NotificationsHub
import com.monso.launcher.data.weather.weatherLabel
import com.monso.launcher.search.LocalSearch
import com.monso.launcher.system.DeviceActions
import com.monso.launcher.system.SystemActions
import com.monso.launcher.wellbeing.Scheduler
import com.monso.launcher.wellbeing.formatMinutes
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class ToolOutput(val text: String, val error: Boolean = false)

/** Las acciones que la IA puede hacer en el móvil, y cómo se hacen. */
class ToolBox(private val context: Context, private val graph: AppGraph) {
    private val spanish = Locale.forLanguageTag("es-ES")

    /** Números de aviso que ve la IA → clave real de la notificación. */
    private val notifIds = HashMap<Int, String>()

    val screenTool = tool(
        "controlar_pantalla",
        "Usa otras apps por el usuario tocando y escribiendo en la pantalla, paso a paso. Para tareas que no tienen herramienta propia: buscar algo dentro de una app, reservar, cambiar un ajuste concreto, mandar algo por Telegram… Describe la tarea con todo detalle.",
    ) {
        string("tarea", "Qué hay que conseguir, con todos los datos necesarios")
    }

    val definitions: List<Tool> = listOf(
        tool("abrir_app", "Abre una app instalada.") { string("app", "Nombre de la app") },
        tool("llamar", "Llama por teléfono a un contacto o a un número.") { string("contacto", "Nombre del contacto o número") },
        tool(
            "enviar_mensaje",
            "Envía un mensaje a un contacto por WhatsApp o SMS. Si hay un aviso suyo con opción de responder, usa mejor responder_aviso.",
        ) {
            string("contacto", "Nombre del contacto o número")
            string("texto", "Mensaje exacto que hay que enviar")
            string("app", "Por dónde enviarlo", optional = true, options = listOf("whatsapp", "sms", "auto"))
        },
        tool("leer_avisos", "Lista los avisos (notificaciones) que hay ahora, con su número."),
        tool("responder_aviso", "Responde a un aviso de mensajería sin abrir la app.") {
            integer("aviso", "Número del aviso")
            string("texto", "Respuesta")
        },
        tool("descartar_avisos", "Quita avisos de la lista.") {
            stringList("avisos", "Números de los avisos que hay que quitar", optional = true)
            boolean("todos", "Quitar todos", optional = true)
        },
        tool("poner_alarma", "Pone una alarma en el reloj.") {
            integer("hora", "Hora de 0 a 23")
            integer("minutos", "Minutos de 0 a 59")
            string("etiqueta", "Nombre de la alarma", optional = true)
        },
        tool("poner_temporizador", "Pone un temporizador.") {
            integer("minutos", "Minutos", optional = true)
            integer("segundos", "Segundos adicionales", optional = true)
            string("etiqueta", "Para qué es", optional = true)
        },
        tool("crear_evento", "Crea un evento en el calendario.") {
            string("titulo", "Título del evento")
            string("inicio", "Fecha y hora de inicio, formato AAAA-MM-DD HH:MM")
            integer("duracion_minutos", "Duración en minutos (60 si no se dice)", optional = true)
            string("lugar", "Dónde", optional = true)
        },
        tool("crear_recordatorio", "Programa un aviso de Monso a una hora concreta.") {
            string("texto", "Qué hay que recordar")
            string("cuando", "Fecha y hora, formato AAAA-MM-DD HH:MM")
        },
        tool("consultar_agenda", "Lee los eventos del calendario de los próximos días.") {
            integer("dias", "Cuántos días mirar, desde hoy (1 = solo hoy)", optional = true)
        },
        tool("buscar_en_internet", "Abre el navegador con una búsqueda.") { string("consulta", "Qué buscar") },
        tool("navegar", "Abre la navegación de Google Maps hacia un destino.") {
            string("destino", "Dirección o lugar")
            string("modo", "Cómo ir", optional = true, options = listOf("coche", "andando", "bici", "transporte"))
        },
        tool("linterna", "Enciende o apaga la linterna.") { boolean("encender", "true para encender") },
        tool("volumen", "Cambia el volumen de la música y los vídeos.") {
            string("accion", "Qué hacer", options = listOf("subir", "bajar", "silenciar", "activar", "nivel"))
            integer("nivel", "Porcentaje de 0 a 100 si la acción es nivel", optional = true)
        },
        tool("no_molestar", "Activa o desactiva No molestar.") { boolean("activar", "true para activarlo") },
        tool("musica", "Controla la música o pide que suene algo.") {
            string("accion", "Qué hacer", options = listOf("reproducir", "pausar", "siguiente", "anterior", "buscar"))
            string("consulta", "Qué poner, si la acción es buscar", optional = true)
        },
        tool("objetivos", "Gestiona los objetivos del día del usuario.") {
            string("accion", "Qué hacer", options = listOf("anadir", "completar", "quitar", "listar"))
            string("texto", "Texto del objetivo", optional = true)
        },
        tool("cambiar_espacio", "Cambia el espacio de la pantalla de inicio (Personal, Trabajo, Concentración…).") {
            string("nombre", "Nombre del espacio")
        },
        tool("concentracion", "Empieza el modo concentración durante unos minutos, o lo termina con 0.") {
            integer("minutos", "Duración en minutos; 0 para terminar")
        },
        tool("limite_app", "Pone o quita un límite diario de uso a una app.") {
            string("app", "Nombre de la app")
            integer("minutos", "Minutos al día; 0 para quitar el límite")
        },
        tool("el_tiempo", "Dice el tiempo que hace ahora y la previsión de hoy."),
        tool("uso_del_movil", "Resume cuánto se ha usado hoy el móvil y en qué apps."),
        tool("abrir_ajuste", "Abre una pantalla de ajustes del sistema.") {
            string(
                "ajuste",
                "Cuál",
                options = listOf("wifi", "bluetooth", "datos", "internet", "pantalla", "sonido", "bateria", "ubicacion", "notificaciones", "apps", "modo_avion", "no_molestar", "general"),
            )
        },
        screenTool,
    )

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
            "poner_alarma" -> "Alarma a las %d:%02d".format(a.argInt("hora") ?: 0, a.argInt("minutos") ?: 0)
            "poner_temporizador" -> "Temporizador de ${a.argInt("minutos") ?: 0} min"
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
            "controlar_pantalla" -> "Uso las apps por ti"
            else -> call.name
        }
    }

    // ------------------------------------------------------------ ejecución

    suspend fun execute(call: Part.Call): ToolOutput {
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
                val h = a.argInt("hora") ?: return ToolOutput("Falta la hora.", true)
                val m = a.argInt("minutos") ?: 0
                if (DeviceActions.setAlarm(context, h, m, a.argString("etiqueta"))) ToolOutput("Alarma puesta a las %d:%02d.".format(h, m)) else ToolOutput("La app de reloj no ha aceptado la alarma.", true)
            }
            "poner_temporizador" -> {
                val seconds = (a.argInt("minutos") ?: 0) * 60 + (a.argInt("segundos") ?: 0)
                if (seconds <= 0) return ToolOutput("Falta la duración.", true)
                if (DeviceActions.setTimer(context, seconds, a.argString("etiqueta"))) ToolOutput("Temporizador de ${formatDuration(seconds)} en marcha.") else ToolOutput("La app de reloj no ha aceptado el temporizador.", true)
            }
            "crear_evento" -> createEvent(a.argString("titulo").orEmpty(), a.argString("inicio"), a.argInt("duracion_minutos") ?: 60, a.argString("lugar"))
            "crear_recordatorio" -> {
                val at = parseDateTime(a.argString("cuando")) ?: return ToolOutput("No entiendo la fecha; usa AAAA-MM-DD HH:MM.", true)
                if (at <= System.currentTimeMillis()) return ToolOutput("Esa hora ya ha pasado.", true)
                val text = a.argString("texto") ?: return ToolOutput("Falta qué recordar.", true)
                Scheduler.addReminder(context, at, text)
                ToolOutput("Te lo recordaré ${formatWhen(at)}.")
            }
            "consultar_agenda" -> agenda(a.argInt("dias") ?: 1)
            "buscar_en_internet" -> {
                val q = a.argString("consulta") ?: return ToolOutput("Falta qué buscar.", true)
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
                val minutes = a.argInt("minutos") ?: 0
                graph.config.update { c -> c.copy(limits = if (minutes <= 0) c.limits - app.packageName else c.limits + (app.packageName to minutes)) }
                val warn = if (!MonsoAccessibility.isEnabled(context)) " Para que funcione, activa el servicio de accesibilidad de Monso." else ""
                ToolOutput((if (minutes <= 0) "Quitado el límite de ${app.label}." else "Límite de ${formatMinutes(minutes)} al día para ${app.label}.") + warn)
            }
            "el_tiempo" -> {
                graph.weather.refresh(graph.config.current.weather)
                val w = graph.weather.weather.value ?: return ToolOutput("No sé el tiempo ahora: revisa la ubicación en Personalizar › Inicio.", true)
                ToolOutput("Ahora ${w.temp}°, ${weatherLabel(w.code).lowercase()}. Hoy, máxima de ${w.max}° y mínima de ${w.min}°." + (w.place?.let { " ($it)" } ?: ""))
            }
            "uso_del_movil" -> usage()
            "abrir_ajuste" -> {
                DeviceActions.openSetting(context, a.argString("ajuste") ?: "general")
                ToolOutput("Abiertos los ajustes.")
            }
            else -> ToolOutput("No conozco esa herramienta.", true)
        }
    }

    // ------------------------------------------------------------ detalles

    private fun call(who: String): ToolOutput {
        if (who.isBlank()) return ToolOutput("Falta a quién llamar.", true)
        val digits = who.filter { it.isDigit() }
        if (digits.length >= 6) {
            return if (DeviceActions.call(context, who)) ToolOutput("Llamando al $who.") else ToolOutput("No he podido llamar.", true)
        }
        if (!DeviceActions.has(context, Manifest.permission.READ_CONTACTS)) return ToolOutput("Necesito permiso de contactos: actívalo en Personalizar › Permisos.", true)
        val (name, number) = graph.contacts.numberFor(who) ?: return ToolOutput("No encuentro a «$who» en tus contactos.", true)
        val direct = DeviceActions.has(context, Manifest.permission.CALL_PHONE)
        return if (DeviceActions.call(context, number)) {
            ToolOutput(if (direct) "Llamando a $name." else "He abierto el teléfono con el número de $name; pulsa llamar.")
        } else {
            ToolOutput("No he podido llamar a $name.", true)
        }
    }

    private suspend fun sendMessage(who: String, text: String, app: String): ToolOutput {
        if (who.isBlank() || text.isBlank()) return ToolOutput("Faltan el contacto o el texto.", true)
        val q = LocalSearch.normalize(who)
        // Si esa persona tiene un aviso al que se puede responder, es lo más rápido y no abre nada.
        if (app != "sms") {
            val notif = NotificationsHub.items.value.firstOrNull { n ->
                n.reply != null && !graph.isProtected(n.packageName) && LocalSearch.normalize(n.title).let { it == q || it.startsWith("$q ") || it.contains(q) }
            }
            if (notif != null && NotificationsHub.reply(context, notif, text)) {
                return ToolOutput("Enviado a ${notif.title} respondiendo a su aviso de ${graph.labelFor(notif.packageName)}.")
            }
        }
        val digits = who.filter { it.isDigit() }
        val (name, number) = if (digits.length >= 6) {
            who to who
        } else {
            if (!DeviceActions.has(context, Manifest.permission.READ_CONTACTS)) return ToolOutput("Necesito permiso de contactos: actívalo en Personalizar › Permisos.", true)
            graph.contacts.numberFor(who) ?: return ToolOutput("No encuentro a «$who» en tus contactos.", true)
        }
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
        val begin = parseDateTime(start) ?: return ToolOutput("No entiendo la fecha; usa AAAA-MM-DD HH:MM.", true)
        val end = begin + minutes.coerceIn(5, 24 * 60) * 60_000L
        val id = DeviceActions.insertEvent(context, title, begin, end, place)
        return if (id != null) {
            ToolOutput("Evento «$title» creado para ${formatWhen(begin)}.")
        } else {
            DeviceActions.openNewEvent(context, title, begin, end, place)
            ToolOutput("He abierto el calendario con el evento listo; guárdalo tú (o dame permiso para escribir en el calendario).")
        }
    }

    private fun agenda(days: Int): ToolOutput {
        if (!graph.calendar.granted()) return ToolOutput("Necesito permiso de calendario: actívalo en Personalizar › Permisos.", true)
        val zone = ZoneId.systemDefault()
        val from = LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
        val to = LocalDate.now().plusDays(days.coerceIn(1, 14).toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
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

    private fun music(action: String, query: String?): ToolOutput = when (action) {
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
        "anadir" -> graph.addGoal(text.orEmpty())?.let { ToolOutput("Añadido: «$it».") } ?: ToolOutput("Falta el objetivo.", true)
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

    // ------------------------------------------------------------ fechas

    fun parseDateTime(value: String?): Long? {
        val v = value?.trim()?.replace(' ', 'T') ?: return null
        val dt = runCatching { LocalDateTime.parse(v) }.getOrNull()
            ?: runCatching { LocalDateTime.parse(v + ":00") }.getOrNull()
            ?: return null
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
}
