package com.monso.launcher.bridge

import android.app.KeyguardManager
import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager
import android.view.accessibility.AccessibilityNodeInfo
import com.monso.launcher.BuildConfig
import com.monso.launcher.agent.MonsoAccessibility
import com.monso.launcher.agent.ScreenGuards
import com.monso.launcher.agent.ScreenState
import com.monso.launcher.data.AppGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.atomic.AtomicBoolean

/** Lo que se contesta a Muse: código HTTP y JSON. */
class BridgeReply(val status: Int, val body: JsonObject)

/**
 * Hace en el móvil lo que pide Muse, con los mismos límites que el agente de Monso ([ScreenGuards] y las apps
 * protegidas).
 *
 * Una sola cosa a la vez: si ya hay una acción o una macro en marcha (o el asistente de Monso está usando el
 * móvil), se contesta 409 al momento en vez de hacer cola. Así Muse nunca manda pasos a ciegas sobre una pantalla
 * que está cambiando otro, y una petición colgada no deja una fila de acciones pendientes detrás.
 */
class BridgeExecutor(private val context: Context, private val graph: AppGraph) {
    private val mutex = Mutex()
    private val stopRequested = AtomicBoolean(false)

    /** La última pantalla que se le ha dado a Muse: a ella se refieren los [id] de su siguiente acción. */
    private var last: ScreenState? = null

    val busy: Boolean get() = mutex.isLocked

    // ------------------------------------------------------------ estado

    suspend fun status(): BridgeReply = withContext(Dispatchers.Main) {
        val service = MonsoAccessibility.instance
        val pkg = service?.let { currentPackage(it) }.orEmpty()
        val battery = context.getSystemService(BatteryManager::class.java)
        val body = buildJsonObject {
            put("ok", true)
            put("puente", true)
            put("version", BuildConfig.VERSION_NAME)
            put("accesibilidad", service != null)
            put("ocupado", busy || graph.assistant.working)
            if (pkg.isNotBlank()) {
                put("app_delante", graph.labelFor(pkg))
                put("paquete_delante", pkg)
                put("protegida", graph.isProtected(pkg))
            }
            context.getSystemService(PowerManager::class.java)?.let { put("pantalla_encendida", it.isInteractive) }
            context.getSystemService(KeyguardManager::class.java)?.let { put("bloqueado", it.isKeyguardLocked) }
            if (battery != null) {
                putJsonObject("bateria") {
                    put("nivel", battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
                    put("cargando", battery.isCharging)
                }
            }
        }
        BridgeReply(200, body)
    }

    // ------------------------------------------------------------ pantalla

    suspend fun screen(image: Boolean, compact: Boolean): BridgeReply = exclusive { service ->
        val (status, body) = readForMuse(service, image, compact)
        BridgeReply(status, body)
    }

    // ------------------------------------------------------------ una acción

    suspend fun action(action: BridgeAction, image: Boolean, compact: Boolean): BridgeReply = exclusive { service ->
        stopRequested.set(false)
        service.watchContent(true)
        pill(service, describe(action))
        try {
            val step = perform(service, action, last)
            if (step.ran && action !is BridgeAction.Esperar && action !is BridgeAction.Bloquear) service.waitForIdle()
            val (_, screen) = readForMuse(service, image, compact)
            val body = buildJsonObject {
                put("ok", step.ok)
                put("tipo", action.tipo)
                put("mensaje", step.message)
                step.blocked?.let { put("error", it) }
                put("pantalla", screen)
            }
            // 403 solo si lo han impedido los límites; «parado» desde el móvil es un 200 con ok false.
            val limited = step.blocked?.let { it in LIMITS } ?: false
            BridgeReply(if (limited) 403 else 200, body)
        } finally {
            withContext(NonCancellable) { done(service) }
        }
    }

    // ------------------------------------------------------------ macro

    /**
     * Las acciones de una en una. Entre paso y paso se espera a que la pantalla se calme y se vuelve a leer (sin
     * captura): los [id] de cada paso se buscan en esa pantalla nueva, y si la app de delante ha pasado a ser
     * protegida, o un paso falla, o se toca «Parar» en el móvil, no se hace nada más.
     */
    suspend fun macro(macro: BridgeMacro, compact: Boolean): BridgeReply = exclusive { service ->
        stopRequested.set(false)
        service.watchContent(true)
        val total = macro.acciones.size
        val pasos = ArrayList<JsonObject>()
        var hechos = 0
        var failure: String? = null
        var blocked: String? = null
        try {
            for ((i, action) in macro.acciones.withIndex()) {
                val n = i + 1
                if (stopRequested.get()) {
                    failure = "Parado desde el móvil antes del paso $n."
                    blocked = "parado"
                    break
                }
                pill(service, "$n/$total · ${describe(action)}")
                // El primer paso usa la pantalla que vio Muse; los siguientes, la de ahora mismo.
                val screen = if (i == 0) last else fresh(service)
                val step = perform(service, action, screen)
                pasos += buildJsonObject {
                    put("paso", n)
                    put("tipo", action.tipo)
                    put("ok", step.ok)
                    put("mensaje", step.message)
                    step.blocked?.let { put("error", it) }
                }
                if (!step.ok) {
                    failure = "Paso $n (${action.tipo}): ${step.message}"
                    blocked = step.blocked
                    break
                }
                hechos++
                if (action !is BridgeAction.Esperar && action !is BridgeAction.Bloquear) service.waitForIdle()
                val pkg = currentPackage(service)
                if (n < total && pkg.isNotBlank() && graph.isProtected(pkg)) {
                    failure = "Tras el paso $n delante está ${graph.labelFor(pkg)}, una app protegida: no sigo."
                    blocked = "protegida"
                    break
                }
            }
            val (_, screen) = readForMuse(service, macro.imagen, compact)
            val ok = failure == null && hechos == total
            val body = buildJsonObject {
                put("ok", ok)
                put("hechos", hechos)
                put("total", total)
                put("mensaje", failure ?: "Hecho: $total ${if (total == 1) "paso" else "pasos"}.")
                blocked?.let { put("error", it) }
                put("pasos", JsonArray(pasos))
                put("pantalla", screen)
            }
            BridgeReply(200, body)
        } finally {
            withContext(NonCancellable) { done(service) }
        }
    }

    // ------------------------------------------------------------ por dentro

    private suspend fun exclusive(block: suspend (MonsoAccessibility) -> BridgeReply): BridgeReply {
        val service = MonsoAccessibility.instance
            ?: return BridgeReply(503, error("sin_accesibilidad", "El servicio de accesibilidad de Monso está apagado: actívalo en el móvil (Personalizar › Monso)."))
        // Lo del asistente se mira en el hilo principal, que es donde lo cambia él.
        if (withContext(Dispatchers.Main) { graph.assistant.working }) {
            return BridgeReply(409, error("ocupado", "Monso está usando el móvil ahora mismo. Prueba en un momento."))
        }
        if (!mutex.tryLock()) return BridgeReply(409, error("ocupado", "Ya hay una acción o una macro en marcha."))
        try {
            // Como el agente de Monso: todo lo de la accesibilidad, en el hilo principal.
            return withContext(Dispatchers.Main) { block(service) }
        } finally {
            mutex.unlock()
        }
    }

    private fun pill(service: MonsoAccessibility, text: String) {
        service.showAgent("Muse · $text") { stopRequested.set(true) }
    }

    private fun done(service: MonsoAccessibility) {
        service.watchContent(false)
        // Si entretanto ha empezado el asistente, la píldora es suya: no se le quita.
        if (!graph.assistant.working) service.hideAgent()
    }

    /** El paquete de la app de delante (la ventana activa, o la última que vio el servicio). */
    private fun currentPackage(service: MonsoAccessibility): String =
        service.rootInActiveWindow?.packageName?.toString()?.takeIf { it.isNotBlank() }
            ?: MonsoAccessibility.foreground.value.orEmpty()

    private suspend fun fresh(service: MonsoAccessibility): ScreenState =
        service.readScreen(withImage = false).also { last = it }

    /** La pantalla para Muse. Si delante hay una app protegida, ni descripción ni captura (403). */
    private suspend fun readForMuse(service: MonsoAccessibility, image: Boolean, compact: Boolean): Pair<Int, JsonObject> {
        val before = currentPackage(service)
        if (before.isNotBlank() && graph.isProtected(before)) {
            last = null
            return 403 to protectedScreen(before)
        }
        val screen = service.readScreen(withImage = image, compact = compact)
        if (screen.packageName.isNotBlank() && graph.isProtected(screen.packageName)) {
            last = null
            return 403 to protectedScreen(screen.packageName)
        }
        // Se guarda sin la captura: para los [id] y la escala basta con lo demás.
        last = ScreenState(screen.packageName, screen.description, screen.nodes, screen.scale, null)
        return 200 to buildJsonObject {
            put("ok", true)
            put("paquete", screen.packageName)
            put("app", graph.labelFor(screen.packageName))
            put("escala", screen.scale)
            put("compacta", compact)
            put("descripcion", screen.description)
            screen.imageBase64?.let { put("imagen_base64", it) }
            if (image && screen.imageBase64 == null) put("imagen_error", "Android no ha dado la captura (pantalla segura o apagada).")
        }
    }

    private fun protectedScreen(pkg: String): JsonObject = buildJsonObject {
        put("ok", false)
        put("error", "protegida")
        put("paquete", pkg)
        put("app", graph.labelFor(pkg))
        put("mensaje", "${graph.labelFor(pkg)} es una app protegida (banca o pagos): ni se lee ni se toca.")
    }

    private class Step(val ok: Boolean, val message: String, val blocked: String? = null, val ran: Boolean = true)

    private fun refused(message: String, why: String) = Step(false, message, blocked = why, ran = false)

    private fun failed(message: String) = Step(false, message, ran = false)

    private suspend fun perform(service: MonsoAccessibility, action: BridgeAction, screen: ScreenState?): Step {
        val pkg = currentPackage(service)
        // Con una app protegida delante solo se puede salir de ella (o esperar, o bloquear).
        val safe = action is BridgeAction.Inicio || action is BridgeAction.Bloquear || action is BridgeAction.Esperar
        if (pkg.isNotBlank() && graph.isProtected(pkg) && !safe) {
            return refused("Me he parado: ${graph.labelFor(pkg)} es una app protegida (banca o pagos) y no la toco.", "protegida")
        }
        return when (action) {
            is BridgeAction.Tocar -> {
                val seen = screen ?: return failed(NO_SCREEN)
                val node = seen.nodes.getOrNull(action.id - 1) ?: return failed("Ese id no existe en la pantalla actual.")
                if (!node.refresh()) return failed("Ese elemento ya no está en la pantalla: vuelve a leerla.")
                if (ScreenGuards.looksLikePayment(node)) return refused(ScreenGuards.PAY_STOP, "pago")
                ok(service.click(node), "Tocado.")
            }
            is BridgeAction.TocarEn -> {
                val seen = screen ?: fresh(service)
                val target = ScreenGuards.nodeAt(seen, action.x, action.y)
                if (target != null && ScreenGuards.looksLikePayment(target)) return refused(ScreenGuards.PAY_STOP, "pago")
                ok(service.tap(action.x / seen.scale, action.y / seen.scale), "Tocado en ${action.x},${action.y}.")
            }
            is BridgeAction.Escribir -> {
                val node: AccessibilityNodeInfo? = action.id?.let { id ->
                    val seen = screen ?: return failed(NO_SCREEN)
                    seen.nodes.getOrNull(id - 1) ?: return failed("Ese id no existe en la pantalla actual.")
                }
                // Sin id se escribe en el campo con el foco: también se mira que no sea de contraseña ni de código.
                val field = node ?: service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                if (field != null && ScreenGuards.isSensitiveField(field)) return refused(ScreenGuards.SENSITIVE_STOP, "sensible")
                if (ScreenGuards.looksLikeSecret(action.texto)) return refused(ScreenGuards.SECRET_STOP, "sensible")
                val typed = service.type(node, action.texto)
                if (typed && action.enviar) {
                    delay(200)
                    service.pressEnter()
                }
                ok(typed, if (typed) "Escrito." else "No he podido escribir ahí: toca antes el campo.")
            }
            is BridgeAction.Desplazar -> ok(service.scroll(action.direccion), "Desplazado hacia ${action.direccion}.")
            is BridgeAction.Deslizar -> {
                val scale = (screen ?: fresh(service)).scale
                ok(
                    service.swipe(action.x1 / scale, action.y1 / scale, action.x2 / scale, action.y2 / scale, action.duracionMs),
                    "Deslizado.",
                )
            }
            BridgeAction.Volver -> ok(service.goBack(), "Vuelto atrás.")
            BridgeAction.Inicio -> ok(service.goHome(), "En el inicio.")
            BridgeAction.Recientes -> ok(service.openRecents(), "Abiertas las recientes.")
            BridgeAction.Notificaciones -> ok(service.openNotificationShade(), "Abiertas las notificaciones.")
            BridgeAction.Bloquear -> ok(service.lockScreen(), "Pantalla bloqueada.")
            is BridgeAction.AbrirApp -> {
                val app = graph.findApp(action.app) ?: return failed("No encuentro la app «${action.app}».")
                if (graph.isProtected(app.packageName)) {
                    return refused("Me he parado: ${app.label} es una app protegida y no la uso.", "protegida")
                }
                ok(graph.apps.launch(app, null, null), "Abierta ${app.label}.")
            }
            is BridgeAction.Esperar -> {
                // A trozos, para que «Parar» corte también una espera larga.
                var left = action.millis
                while (left > 0 && !stopRequested.get()) {
                    val slice = left.coerceAtMost(200L)
                    delay(slice)
                    left -= slice
                }
                if (stopRequested.get()) Step(false, "Parado desde el móvil.", blocked = "parado") else Step(true, "Esperado.")
            }
        }
    }

    private fun ok(done: Boolean, message: String): Step = if (done) Step(true, message) else Step(false, "No ha funcionado: ${message.lowercase()}")

    private fun describe(action: BridgeAction): String = when (action) {
        is BridgeAction.Tocar -> "toco [${action.id}]"
        is BridgeAction.TocarEn -> "toco en la pantalla"
        is BridgeAction.Escribir -> "escribo «${action.texto.take(30)}»"
        is BridgeAction.Desplazar -> "deslizo hacia ${action.direccion}"
        is BridgeAction.Deslizar -> "deslizo"
        BridgeAction.Volver -> "vuelvo atrás"
        BridgeAction.Inicio -> "voy al inicio"
        BridgeAction.Recientes -> "abro las recientes"
        BridgeAction.Notificaciones -> "abro las notificaciones"
        BridgeAction.Bloquear -> "bloqueo la pantalla"
        is BridgeAction.AbrirApp -> "abro ${action.app}"
        is BridgeAction.Esperar -> "espero"
    }

    companion object {
        private const val NO_SCREEN = "No hay pantalla leída a la que se refiera ese id: pide antes /pantalla."
        private val LIMITS = setOf("protegida", "pago", "sensible")

        fun error(code: String, message: String): JsonObject = buildJsonObject {
            put("ok", false)
            put("error", code)
            put("mensaje", message)
        }
    }
}
