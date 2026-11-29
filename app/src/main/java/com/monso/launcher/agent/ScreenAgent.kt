package com.monso.launcher.agent

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import com.monso.launcher.ai.AiProvider
import com.monso.launcher.ai.Message
import com.monso.launcher.ai.Part
import com.monso.launcher.ai.Role
import com.monso.launcher.ai.argBool
import com.monso.launcher.ai.argInt
import com.monso.launcher.ai.argString
import com.monso.launcher.ai.tool
import com.monso.launcher.brain.BrainAssets
import com.monso.launcher.brain.LocalBrain
import com.monso.launcher.data.AppGraph
import com.monso.launcher.search.LocalSearch
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject

/**
 * Usa otras apps por el usuario: mira la pantalla, decide una acción con la IA, la hace y repite.
 * Se para antes de pagar, no escribe contraseñas ni códigos y no entra en apps protegidas.
 */
class ScreenAgent(private val context: Context, private val graph: AppGraph) {

    data class Outcome(val ok: Boolean, val summary: String)

    private val tools = listOf(
        tool("tocar", "Toca el elemento con ese [id] de la lista.") {
            integer("id", "Número del elemento")
        },
        tool("tocar_en", "Toca un punto de la pantalla, en las coordenadas de la captura. Solo si el elemento no está en la lista.") {
            integer("x", "Coordenada x")
            integer("y", "Coordenada y")
        },
        tool("escribir", "Escribe texto en un campo. Si no das id, escribe en el campo que tiene el foco.") {
            string("texto", "Texto que hay que escribir")
            integer("id", "Número del campo", optional = true)
            boolean("enviar", "Pulsar Intro/enviar del teclado al acabar", optional = true)
        },
        tool("desplazar", "Desliza la pantalla para ver más contenido.") {
            string("direccion", "Hacia dónde quieres ver más", options = listOf("abajo", "arriba", "izquierda", "derecha"))
        },
        tool("volver", "Pulsa el botón de volver de Android."),
        tool("abrir_app", "Abre una app instalada por su nombre.") {
            string("app", "Nombre de la app, por ejemplo «WhatsApp»")
        },
        tool("esperar", "Espera unos segundos a que cargue algo.") {
            integer("segundos", "Entre 1 y 8")
        },
        tool("terminar", "Termina la tarea y explica el resultado al usuario.") {
            string("resultado", "Resumen breve en español de lo que has hecho o de por qué no has podido")
            boolean("exito", "Si la tarea se ha completado")
        },
    )

    suspend fun run(task: String, provider: AiProvider, model: String, screenshots: Boolean, onStep: (String) -> Unit): Outcome {
        val service = MonsoAccessibility.instance
            ?: return Outcome(false, "Para usar otras apps necesito el servicio de accesibilidad de Monso. Actívalo en Personalizar › Monso.")
        if (LocalBrain.isLocal(provider)) return runLocal(service, task, provider, onStep)
        service.watchContent(true)
        try {
            val messages = ArrayList<Message>()
            var screen = service.readScreen(screenshots)
            protectedStop(screen.packageName)?.let { return it }
            messages += Message(Role.User, listOfNotNull(Part.Text("Tarea: $task\n\n${screen.description}"), screen.imageBase64?.let { Part.Image("image/jpeg", it) }))
            var stuck = 0
            for (step in 1..MAX_STEPS) {
                val reply = provider.complete(SYSTEM, compact(messages), tools, model, 1024)
                messages += Message(Role.Assistant, reply.parts)
                val calls = reply.calls
                if (calls.isEmpty()) return Outcome(true, reply.text.ifBlank { "Hecho." })

                val first = calls.first()
                if (first.name == "terminar") {
                    return Outcome(first.args.argBool("exito") ?: true, first.args.argString("resultado") ?: "Hecho.")
                }
                onStep(describe(first, screen))
                val result = execute(service, first, screen)
                if (result.stop != null) return result.stop
                if (!result.ok) stuck++ else stuck = 0
                if (stuck >= 4) return Outcome(false, "No consigo avanzar: ${result.message}")

                service.waitForIdle()
                screen = service.readScreen(screenshots)
                protectedStop(screen.packageName)?.let { return it }
                val parts = calls.mapIndexed { i, call ->
                    if (i == 0) {
                        Part.Result(
                            callId = call.id,
                            name = call.name,
                            content = result.message + "\n\nPantalla actual:\n" + screen.description,
                            image = screen.imageBase64?.let { Part.Image("image/jpeg", it) },
                            isError = !result.ok,
                        )
                    } else {
                        Part.Result(call.id, call.name, "No ejecutado: haz las acciones de una en una.", isError = true)
                    }
                }
                messages += Message(Role.User, parts)
            }
            return Outcome(false, "He llegado al máximo de pasos sin terminar la tarea.")
        } finally {
            service.watchContent(false)
        }
    }

    /**
     * Con el cerebro del móvil: en cada paso ve solo la tarea, los pasos ya hechos y la pantalla actual
     * en forma breve (sin coordenadas), y elige una acción. Así no se lía con conversaciones largas.
     */
    private suspend fun runLocal(service: MonsoAccessibility, task: String, provider: AiProvider, onStep: (String) -> Unit): Outcome {
        val system = BrainAssets.text(context, BrainAssets.SCREEN)
        val tools = BrainAssets.tools(context, BrainAssets.SCREEN_TOOLS)
        val done = ArrayList<String>()
        var lastKey = ""
        var repeats = 0
        var failures = 0
        var permissions = 0
        var struggling = false
        var lastScreen = 0
        service.watchContent(true)
        try {
            for (step in 1..MAX_LOCAL_STEPS) {
                val screen = service.readScreen(withImage = false, compact = true)
                protectedStop(screen.packageName)?.let { return it }
                // Un aviso de permiso del sistema se acepta sin preguntar al modelo, con lo mínimo para seguir
                // («Solo esta vez» antes que «Mientras la app está en uso»).
                if (screen.packageName in PERMISSION_APPS && permissions < 3) {
                    val allow = allowChoice(screen.nodes.map { (it.text ?: it.contentDescription)?.toString().orEmpty() })
                    if (allow != null) {
                        val label = "Acepto el permiso («${screen.nodes[allow].text ?: screen.nodes[allow].contentDescription}»)"
                        onStep(label)
                        permissions++
                        if (service.click(screen.nodes[allow])) {
                            done += label
                            service.waitForIdle()
                            continue
                        }
                    }
                }
                // Con una contraseña delante no hay nada que hacer: iniciar sesión lo hace el usuario. (Al empezar,
                // solo si es la app de la tarea: lo que hubiera delante puede no tener nada que ver.)
                val appLabel = graph.labelFor(screen.packageName)
                val inTaskApp = done.isNotEmpty() || (appLabel.isNotBlank() && LocalSearch.normalize(task).contains(LocalSearch.normalize(appLabel)))
                if (inTaskApp && screen.nodes.any { it.isPassword }) {
                    return Outcome(false, "Me he parado: ${appLabel.ifBlank { "la app" }} pide iniciar sesión, y eso lo haces tú.")
                }
                val message = buildString {
                    append("Tarea: ").append(task).append('\n')
                    append("Pasos hechos:\n")
                    if (done.isEmpty()) append("ninguno\n") else done.takeLast(10).forEachIndexed { i, d -> append(i + 1).append(". ").append(d).append('\n') }
                    append("Pantalla actual:\n").append(screen.description)
                    taskHint(task, screen, done)?.let { append('\n').append(it) }
                }
                val ask = listOf(Message(Role.User, listOf(Part.Text(message))))
                // Para ir rápido, decide sin pensar; piensa (más lento, pero acierta más) solo si el paso anterior no
                // funcionó o la pantalla no ha cambiado. Si no sale ninguna acción, lo intenta de la otra forma.
                val screenKey = screen.description.hashCode()
                val think = struggling || screenKey == lastScreen
                lastScreen = screenKey
                val thinking = LocalBrain.THINK + AGENT_THINKING
                var reply = if (think) provider.complete(system, ask, tools, thinking, AGENT_TOKENS) else provider.complete(system, ask, tools, "", QUICK_TOKENS)
                if (reply.calls.isEmpty()) {
                    reply = if (think) provider.complete(system, ask, tools, "", QUICK_TOKENS) else provider.complete(system, ask, tools, thinking, AGENT_TOKENS)
                }
                val raw = reply.calls.firstOrNull()
                    ?: return Outcome(false, reply.text.ifBlank { "No he sabido cómo seguir en esta pantalla." })
                // Las herramientas del cerebro llaman «elemento» al número; el resto del agente usa «id».
                val call = raw.args["elemento"]?.let { n -> raw.copy(args = JsonObject(raw.args + ("id" to n))) } ?: raw
                if (call.name == "terminar") {
                    return Outcome(call.args.argBool("exito") ?: true, call.args.argString("resultado") ?: "Hecho.")
                }
                val key = call.name + call.args.toString() + screen.description.hashCode()
                repeats = if (key == lastKey) repeats + 1 else 0
                lastKey = key
                if (repeats >= 2) return Outcome(false, "No consigo avanzar: repito lo mismo y la pantalla no cambia.")
                val label = describe(call, screen)
                onStep(label)
                val result = execute(service, call, screen)
                if (result.stop != null) return result.stop
                if (!result.ok) failures++ else failures = 0
                struggling = !result.ok
                if (failures >= 3) return Outcome(false, "No consigo avanzar: ${result.message}")
                done += label + if (!result.ok) " (no ha funcionado: ${result.message})" else ""
                service.waitForIdle()
            }
            return Outcome(false, "He llegado al máximo de pasos sin terminar la tarea.")
        } finally {
            service.watchContent(false)
        }
    }

    private class StepResult(val ok: Boolean, val message: String, val stop: Outcome? = null)

    private suspend fun execute(service: MonsoAccessibility, call: Part.Call, screen: ScreenState): StepResult {
        val args = call.args
        return when (call.name) {
            "tocar" -> {
                val node = args.argInt("id")?.let { screen.nodes.getOrNull(it - 1) }
                    ?: return StepResult(false, "Ese id no existe en la pantalla actual.")
                if (looksLikePayment(node)) return StepResult(false, "", stop = Outcome(false, PAY_STOP))
                StepResult(service.click(node), "Tocado.")
            }
            "tocar_en" -> {
                val x = args.argInt("x") ?: return StepResult(false, "Faltan las coordenadas.")
                val y = args.argInt("y") ?: return StepResult(false, "Faltan las coordenadas.")
                val target = nodeAt(screen, x, y)
                if (target != null && looksLikePayment(target)) return StepResult(false, "", stop = Outcome(false, PAY_STOP))
                StepResult(service.tap(x / screen.scale, y / screen.scale), "Tocado en $x,$y.")
            }
            "escribir" -> {
                val text = args.argString("texto") ?: return StepResult(false, "Falta el texto.")
                val node = args.argInt("id")?.let { screen.nodes.getOrNull(it - 1) }
                if (node != null && isSensitiveField(node)) {
                    return StepResult(false, "", stop = Outcome(false, "Me he parado: ese campo pide una contraseña, un código o datos de pago, y eso lo escribes tú."))
                }
                if (looksLikeSecret(text)) {
                    return StepResult(false, "", stop = Outcome(false, "Me he parado: no escribo contraseñas ni códigos de verificación."))
                }
                val ok = service.type(node, text)
                if (ok && args.argBool("enviar") == true) {
                    delay(200)
                    service.pressEnter()
                }
                StepResult(ok, if (ok) "Escrito." else "No he podido escribir ahí: toca antes el campo.")
            }
            "desplazar" -> StepResult(service.scroll(args.argString("direccion") ?: "abajo"), "Desplazado.")
            "volver" -> StepResult(service.goBack(), "Vuelto atrás.")
            "abrir_app" -> {
                val name = args.argString("app") ?: return StepResult(false, "Falta el nombre de la app.")
                val app = graph.findApp(name) ?: return StepResult(false, "No encuentro la app «$name».")
                if (graph.isProtected(app.packageName)) {
                    return StepResult(false, "", stop = Outcome(false, "Me he parado: ${app.label} es una app protegida y no la uso."))
                }
                StepResult(graph.apps.launch(app, null, null), "Abierta ${app.label}.")
            }
            "esperar" -> {
                delay((args.argInt("segundos") ?: 2).coerceIn(1, 8) * 1_000L)
                StepResult(true, "Esperado.")
            }
            else -> StepResult(false, "Herramienta desconocida.")
        }
    }

    /**
     * Si lo que nombra la tarea («Laura», «Running») está en la pantalla y aún no se ha tocado, se le
     * señala al modelo: un modelo pequeño a veces se va a otro sitio teniéndolo delante.
     */
    private fun taskHint(task: String, screen: ScreenState, done: List<String>): String? {
        if (screen.nodes.any { looksLikePayment(it) }) return null
        val names = properNouns(task).filter { graph.findApp(it) == null }
        if (names.isEmpty()) return null
        return hintFor(names, screen.nodes.map { (it.text ?: it.contentDescription)?.toString().orEmpty() }, done)
    }

    private fun protectedStop(pkg: String): Outcome? =
        if (pkg.isNotBlank() && graph.isProtected(pkg)) {
            Outcome(false, "Me he parado: ${graph.labelFor(pkg)} es una app protegida (banca o pagos) y no la toco.")
        } else {
            null
        }

    private fun nodeAt(screen: ScreenState, x: Int, y: Int): AccessibilityNodeInfo? {
        val rx = (x / screen.scale).toInt()
        val ry = (y / screen.scale).toInt()
        val r = android.graphics.Rect()
        return screen.nodes.lastOrNull { node ->
            node.getBoundsInScreen(r)
            r.contains(rx, ry)
        }
    }

    private fun describe(call: Part.Call, screen: ScreenState): String {
        val args = call.args
        fun nodeLabel(): String {
            val node = args.argInt("id")?.let { screen.nodes.getOrNull(it - 1) } ?: return ""
            val label = (node.text ?: node.contentDescription)?.toString()?.trim().orEmpty()
            return if (label.isEmpty()) "" else " «${label.take(40)}»"
        }
        return when (call.name) {
            "tocar" -> "Toco" + nodeLabel().ifEmpty { " un elemento" }
            "tocar_en" -> "Toco en la pantalla"
            "escribir" -> "Escribo «${args.argString("texto").orEmpty().take(40)}»"
            "desplazar" -> "Deslizo hacia ${args.argString("direccion") ?: "abajo"}"
            "volver" -> "Vuelvo atrás"
            "abrir_app" -> "Abro ${args.argString("app").orEmpty()}"
            "esperar" -> "Espero a que cargue"
            else -> call.name
        }
    }

    /** Mantiene solo las dos últimas pantallas completas para no gastar de más. */
    private fun compact(messages: List<Message>): List<Message> {
        val userIndexes = messages.indices.filter { messages[it].role == Role.User }
        val keepFull = userIndexes.takeLast(2).toSet()
        return messages.mapIndexed { i, m ->
            if (m.role != Role.User || i in keepFull || i == 0) {
                m
            } else {
                Message(
                    m.role,
                    m.parts.map { p ->
                        if (p is Part.Result) p.copy(content = p.content.substringBefore("\n\nPantalla actual:") + " (pantalla omitida)", image = null) else p
                    },
                )
            }
        }.let { list ->
            // La primera pantalla tampoco hace falta entera cuando ya hay otras más recientes.
            if (userIndexes.size > 2) {
                list.mapIndexed { i, m ->
                    if (i == 0) Message(m.role, m.parts.filterIsInstance<Part.Text>().map { Part.Text(it.text.substringBefore("\n\n")) }) else m
                }
            } else {
                list
            }
        }.let { list -> withoutStaleThinking(messages, list) }
    }

    /**
     * Claude solo admite lo que pensó si todo lo anterior sigue igual: desde el primer mensaje recortado, se quita
     * lo pensado (lo demás de la conversación sigue intacto).
     */
    private fun withoutStaleThinking(original: List<Message>, compacted: List<Message>): List<Message> {
        val firstChanged = compacted.indices.firstOrNull { compacted[it] != original[it] } ?: return compacted
        return compacted.mapIndexed { i, m ->
            if (i < firstChanged || m.parts.none { it is Part.Thinking }) m else Message(m.role, m.parts.filter { it !is Part.Thinking })
        }
    }

    private fun texts(node: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        fun add(n: AccessibilityNodeInfo, depth: Int) {
            n.text?.let { sb.append(it).append(' ') }
            n.contentDescription?.let { sb.append(it).append(' ') }
            if (depth < 3) for (i in 0 until n.childCount) n.getChild(i)?.let { add(it, depth + 1) }
        }
        add(node, 0)
        return sb.toString()
    }

    private fun looksLikePayment(node: AccessibilityNodeInfo): Boolean = PAY.containsMatchIn(texts(node))

    private fun isSensitiveField(node: AccessibilityNodeInfo): Boolean {
        if (node.isPassword) return true
        val about = listOfNotNull(node.text, node.hintText, node.contentDescription, node.viewIdResourceName).joinToString(" ")
        return SENSITIVE.containsMatchIn(about)
    }

    private fun looksLikeSecret(text: String): Boolean = Regex("^\\d{4,8}$").matches(text.trim())

    companion object {
        /** Las apps de Android (y de HyperOS) que preguntan por los permisos. */
        private val PERMISSION_APPS = setOf(
            "com.google.android.permissioncontroller",
            "com.android.permissioncontroller",
            "com.lbe.security.miui",
        )

        /** De más a menos prudente: lo justo para seguir con la tarea. */
        private val ALLOW_ORDER = listOf(
            Regex("^(?:solo esta vez|only this time)$"),
            Regex("^(?!no )(?:permitir )?(?:solo )?mientras .*|^(?:allow )?(?:only )?while using( the app)?$"),
            Regex("^(?:permitir|allow|aceptar|ok)$"),
        )

        /** El botón que acepta un aviso de permiso (por su posición en la lista), o null. */
        fun allowChoice(labels: List<String>): Int? {
            val normal = labels.map { LocalSearch.normalize(it).trim().trimEnd('.') }
            for (choice in ALLOW_ORDER) {
                val i = normal.indexOfFirst { it.isNotEmpty() && choice.matches(it) }
                if (i >= 0) return i
            }
            return null
        }

        /** Los nombres propios de la tarea (con mayúscula y sin ser la primera palabra). */
        fun properNouns(task: String): List<String> =
            Regex("(?<=[\\s«\"'(])\\p{Lu}[\\p{L}\\d]{2,}").findAll(task).map { it.value }.distinct().toList()

        /** «Lo que nombra la tarea está aquí: [11] «Laura».», o null si no está o ya se ha tocado. */
        fun hintFor(names: List<String>, labels: List<String>, done: List<String>): String? {
            // Solo cuenta lo ya tocado: haberlo escrito en un buscador no es haberlo abierto.
            val doneText = LocalSearch.normalize(done.filter { it.startsWith("Toco") }.joinToString(" "))
            val found = ArrayList<String>()
            for (name in names) {
                val n = LocalSearch.normalize(name)
                if (Regex("\\b" + Regex.escape(n) + "\\b").containsMatchIn(doneText)) continue
                labels.forEachIndexed { i, label ->
                    val t = LocalSearch.normalize(label).trim()
                    if (t == n || Regex("^" + Regex.escape(n) + "[\\s:,.]").containsMatchIn(t)) found += "[${i + 1}] «${label.trim().take(40)}»"
                }
            }
            return if (found.isEmpty()) null else "Lo que nombra la tarea está aquí: " + found.take(3).joinToString(", ") + "."
        }

        private const val MAX_STEPS = 25
        private const val MAX_LOCAL_STEPS = 16
        /** Cuando piensa, sin límite propio (en el banco: 11 de 15 pasos bien pensando, 9 sin pensar)… */
        private const val AGENT_THINKING = -1
        /** …pero con un máximo de fichas por paso, pensamiento incluido. */
        private const val AGENT_TOKENS = 600
        /** Sin pensar, una acción ocupa muy poco. */
        private const val QUICK_TOKENS = 160
        private const val PAY_STOP = "He llegado hasta el pago y me he parado: los pagos los confirmas tú."
        private val PAY = Regex(
            "\\b(pagar|pago|comprar|compra ahora|confirmar (el )?pedido|realizar (el )?pedido|tramitar (el )?pedido|finalizar (la )?compra|" +
                "suscribirme|suscribirse|pay|buy now|checkout|place order|subscribe|bizum|transferir|enviar dinero)\\b",
            RegexOption.IGNORE_CASE,
        )
        private val SENSITIVE = Regex(
            "contraseña|password|passwd|\\bpin\\b|código|codigo|\\bcode\\b|otp|cvv|cvc|tarjeta|card number|iban",
            RegexOption.IGNORE_CASE,
        )
        private val SYSTEM = """
            Eres Monso y estás usando el móvil Android del usuario por él. En cada turno recibes la pantalla actual como
            una lista de elementos numerados ([id] tipo «texto» acciones @x,y) y, a veces, una captura.
            Haz la tarea paso a paso, con UNA sola herramienta por turno.
            - Usa los [id] de la lista siempre que puedas. tocar_en solo si el elemento no aparece en la lista.
            - Antes de escribir en un campo, tócalo si no está activo. Para enviar un mensaje, escribe el texto y toca el botón de enviar.
            - Nunca pagues, compres, confirmes pedidos, transfieras dinero ni aceptes suscripciones: llega como mucho a la pantalla de pago y termina explicándolo.
            - Nunca escribas contraseñas, PIN, códigos de verificación ni datos de tarjetas. Si hace falta iniciar sesión, termina y dilo.
            - Si aparecen permisos, anuncios o avisos, resuélvelos con sentido común o termina explicando qué pasa.
            - Si algo no funciona tras dos intentos, prueba otro camino; si no avanzas, termina explicando qué ha fallado.
            - Al acabar, llama a terminar con un resumen breve en español (una o dos frases) de lo que has hecho.
        """.trimIndent()
    }
}
