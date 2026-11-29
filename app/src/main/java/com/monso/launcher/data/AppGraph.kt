package com.monso.launcher.data

import android.app.Application
import com.monso.launcher.agent.ScreenAgent
import com.monso.launcher.assistant.Assistant
import com.monso.launcher.assistant.Talk
import com.monso.launcher.data.apps.AppEntry
import com.monso.launcher.data.apps.AppsRepository
import com.monso.launcher.data.apps.IconCache
import com.monso.launcher.data.calendar.CalendarRepository
import com.monso.launcher.data.config.ConfigStore
import com.monso.launcher.data.config.Goal
import com.monso.launcher.data.config.SecretStore
import com.monso.launcher.data.contacts.ContactsRepository
import com.monso.launcher.data.weather.WeatherRepository
import com.monso.launcher.search.LocalSearch
import com.monso.launcher.voice.WakeWord
import com.monso.launcher.wellbeing.FocusController
import com.monso.launcher.wellbeing.GoalPlan
import com.monso.launcher.wellbeing.WellbeingEngine
import com.monso.launcher.widgets.WidgetRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.time.LocalDate

/** Dependencias de la app, creadas una sola vez al arrancar. */
class AppGraph(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val config = ConfigStore(app, scope)
    val secrets = SecretStore(app)
    val apps = AppsRepository(app, scope)
    val icons = IconCache(app)
    val calendar = CalendarRepository(app)
    val weather = WeatherRepository(app)
    val contacts = ContactsRepository(app)
    val focus = FocusController(app, config)
    val widgets = WidgetRepository(app)
    val wellbeing = WellbeingEngine(app, this)
    val agent = ScreenAgent(app, this)
    val assistant = Assistant(app, this)
    val talk = Talk(app, this)
    val wake = WakeWord(app, this)

    init {
        // Al instalar o actualizar una app, su icono se vuelve a dibujar (antes se veía el viejo hasta reiniciar Monso).
        apps.onPackagesChanged = { packages -> packages.forEach { icons.invalidate(it) } }
        // El cerebro del móvil se quitó para que el móvil vaya fluido: quien lo tenía elegido pasa a Claude o Gemini si
        // ya tiene su clave guardada y, si no, a «Sin IA» (las órdenes al momento siguen funcionando).
        if (config.current.ai.provider == "local") {
            val next = when {
                secrets.has(SecretStore.ANTHROPIC) -> "anthropic"
                secrets.has(SecretStore.GEMINI) -> "gemini"
                else -> "none"
            }
            config.update { it.copy(ai = it.ai.copy(provider = next)) }
        }
    }

    /** Nombre visible de una app a partir de su paquete. */
    fun labelFor(pkg: String): String {
        val cfg = config.current
        apps.apps.value.firstOrNull { it.packageName == pkg && !it.isWork }?.let { return cfg.renamed[it.key] ?: it.label }
        return runCatching {
            val pm = app.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }

    /** La app que mejor encaja con un nombre dicho o escrito. */
    fun findApp(name: String): AppEntry? {
        val q = LocalSearch.normalize(name).removePrefix("la app ").removePrefix("app ").trim()
        if (q.isEmpty()) return null
        val cfg = config.current
        return apps.apps.value
            .asSequence()
            .filter { it.key !in cfg.hidden }
            .map { it to maxOf(LocalSearch.score(LocalSearch.normalize(cfg.renamed[it.key] ?: it.label), q), LocalSearch.score(LocalSearch.normalize(it.label), q)) }
            .filter { it.second >= 50 }
            .sortedWith(compareByDescending<Pair<AppEntry, Int>> { it.second }.thenBy { it.first.isWork })
            .firstOrNull()?.first
    }

    /** Apps de banca, pagos o las que el usuario marque: Monso no lee sus avisos ni las usa. */
    fun isProtected(pkg: String): Boolean {
        if (pkg in config.current.ai.protectedApps) return true
        val p = pkg.lowercase()
        return PROTECTED_HINTS.any { p.contains(it) }
    }

    // ------------------------------------------------------------ objetivos

    fun today(): String = LocalDate.now().toString()

    fun goalsToday(): List<Goal> = config.current.let { GoalPlan.forDay(it.goals, it.routines, LocalDate.now()).items }

    /** Si ha cambiado el día: fuera los cumplidos, se quedan los pendientes y entran los fijos que tocan hoy. */
    fun rolloverGoals() {
        val c = config.current
        if (c.goals.day == today()) return
        config.update { it.copy(goals = GoalPlan.forDay(it.goals, it.routines, LocalDate.now())) }
    }

    /**
     * Añade un objetivo. Si dice cuándo se repite («estudiar de lunes a viernes»), queda fijo para esos días. Devuelve
     * cómo ha quedado («Estudiar», o «Estudiar (de lunes a viernes)») o null si no había nada.
     */
    fun addGoal(text: String, days: List<Int>? = null): String? {
        val (clean, said) = GoalPlan.parseRepeat(text.trim().trimEnd('.'))
        if (clean.isBlank()) return null
        val repeat = days ?: said
        if (repeat != null && repeat.isNotEmpty()) {
            addRoutine(clean, repeat)
            return "$clean (${GoalPlan.describe(repeat)})"
        }
        config.update { c ->
            val base = GoalPlan.forDay(c.goals, c.routines, LocalDate.now())
            c.copy(goals = base.copy(items = base.items + Goal(System.currentTimeMillis(), clean)))
        }
        return clean
    }

    fun addRoutine(text: String, days: List<Int>) {
        config.update { c ->
            val (goals, routines) = GoalPlan.addRoutine(c.goals, c.routines, text.trim(), days, LocalDate.now(), System.currentTimeMillis())
            c.copy(goals = goals, routines = routines)
        }
    }

    /** Deja de repetir un objetivo fijo (el de hoy, si está, se queda como uno normal). */
    fun stopRoutine(id: Long) = config.update { c ->
        c.copy(
            routines = c.routines.filterNot { it.id == id },
            goals = c.goals.copy(items = c.goals.items.map { if (it.routine == id) it.copy(routine = null) else it }),
        )
    }

    fun setRoutineDays(id: Long, days: List<Int>) = config.update { c ->
        val clean = days.filter { it in 1..7 }.distinct().sorted()
        if (clean.isEmpty()) c else c.copy(routines = c.routines.map { if (it.id == id) it.copy(days = clean) else it })
    }

    /** Marca como hecho el objetivo que mejor encaja con el texto. Devuelve su texto o null. */
    fun completeGoal(text: String, done: Boolean = true): String? {
        val q = LocalSearch.normalize(text)
        val goal = goalsToday().maxByOrNull { LocalSearch.score(LocalSearch.normalize(it.text), q) + if (LocalSearch.normalize(it.text).contains(q)) 60 else 0 }
            ?: return null
        config.update { c -> c.copy(goals = c.goals.copy(items = c.goals.items.map { if (it.id == goal.id) it.copy(done = done) else it })) }
        return goal.text
    }

    fun removeGoal(text: String): String? {
        val q = LocalSearch.normalize(text)
        val goal = goalsToday().firstOrNull { LocalSearch.normalize(it.text).contains(q) } ?: return null
        config.update { c -> c.copy(goals = c.goals.copy(items = c.goals.items.filterNot { it.id == goal.id })) }
        return goal.text
    }

    // ------------------------------------------------------------ espacios

    /** Cambia de espacio, empezando o terminando la concentración si hace falta. */
    fun goToSpace(index: Int) {
        val c = config.current
        val target = c.spaces.getOrNull(index) ?: return
        val current = c.spaces.getOrNull(c.activeSpace)
        when {
            target.focus -> focus.start(c.wellbeing.focusMinutes)
            current?.focus == true -> {
                focus.end(notify = false)
                config.update { it.copy(activeSpace = index) }
            }
            else -> config.update { it.copy(activeSpace = index) }
        }
    }

    private companion object {
        val PROTECTED_HINTS = listOf(
            "bank", "banco", "banca", "bbva", "santander", "caixa", "sabadell", "bankinter", "ingdirect", "openbank",
            "evobanco", "kutxa", "unicaja", "abanca", "ibercaja", "cajamar", "cajarural", "ruralvia", "imaginbank",
            "revolut", "n26", "number26", "paypal", "wallet", "bizum", "transferwise", "coinbase", "binance",
            "bitpanda", "kraken", "degiro", "myinvestor", "indexa", "bunq", "klarna", "trading",
        )
    }
}
