package com.monso.launcher.wellbeing

import android.content.Context
import com.monso.launcher.agent.MonsoAccessibility
import com.monso.launcher.data.AppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bienestar en el día a día: avisa al pasar el límite diario de una app y, tras un rato
 * en apps de ocio, recuerda con suavidad un objetivo pendiente.
 * Sabe qué app está delante gracias al servicio de accesibilidad de Monso.
 */
class WellbeingEngine(private val context: Context, private val graph: AppGraph) {
    val usage = UsageRepository(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val snoozedUntil = HashMap<String, Long>()
    private var sessionPackage: String? = null
    private var sessionStart = 0L
    private var lastLeisureNudge = 0L

    fun onForeground(pkg: String) {
        job?.cancel()
        if (pkg != sessionPackage) {
            sessionPackage = pkg
            sessionStart = System.currentTimeMillis()
        }
        if (pkg == context.packageName) return
        val cfg = graph.config.current
        val limit = cfg.limits[pkg]
        job = scope.launch {
            when {
                limit != null && limit > 0 -> watchLimit(pkg, limit)
                cfg.wellbeing.leisureNudge && pkg in cfg.wellbeing.leisureApps -> watchLeisure(pkg)
            }
        }
    }

    private suspend fun watchLimit(pkg: String, limit: Int) {
        while (true) {
            val now = System.currentTimeMillis()
            val snooze = snoozedUntil[pkg] ?: 0L
            if (now < snooze) {
                delay(snooze - now)
                continue
            }
            val used = withContext(Dispatchers.IO) { usage.minutesToday(pkg) }
                ?: ((now - sessionStart) / 60_000L).toInt()
            if (used >= limit) {
                if (MonsoAccessibility.foreground.value == pkg) showLimit(pkg, used)
                return
            }
            delay(((limit - used) * 60_000L).coerceAtLeast(30_000L))
        }
    }

    private fun pendingGoal(): String? = graph.goalsToday().firstOrNull { !it.done }?.text

    private fun showLimit(pkg: String, used: Int) {
        val service = MonsoAccessibility.instance ?: return
        val label = graph.labelFor(pkg)
        val goal = pendingGoal()
        service.showNudge(
            kicker = "Tu límite diario",
            title = "Llevas ${formatMinutes(used)} en $label",
            body = "Es el límite que te pusiste para hoy." + if (goal != null) "\nAún te queda: «$goal»." else "",
            primary = "Salir de $label",
            secondary = "5 minutos más",
            onPrimary = { service.goHome() },
            onSecondary = {
                snoozedUntil[pkg] = System.currentTimeMillis() + 5 * 60_000L
                onForeground(pkg)
            },
        )
    }

    private suspend fun watchLeisure(pkg: String) {
        delay(LEISURE_DELAY_MS)
        val now = System.currentTimeMillis()
        if (now - lastLeisureNudge < LEISURE_GAP_MS) return
        val goal = pendingGoal() ?: return
        if (MonsoAccessibility.foreground.value != pkg) return
        val service = MonsoAccessibility.instance ?: return
        lastLeisureNudge = now
        val label = graph.labelFor(pkg)
        service.showNudge(
            kicker = "Tus objetivos de hoy",
            title = "¿Y si avanzas con «$goal»?",
            body = "Llevas un rato en $label. Es solo un recordatorio: tú decides.",
            primary = "Vale, voy",
            secondary = "Ahora no",
            onPrimary = { service.goHome() },
            onSecondary = {},
        )
    }

    private companion object {
        const val LEISURE_DELAY_MS = 10 * 60_000L
        const val LEISURE_GAP_MS = 60 * 60_000L
    }
}
