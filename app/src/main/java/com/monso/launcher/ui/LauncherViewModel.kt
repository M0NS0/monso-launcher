package com.monso.launcher.ui

import android.app.ActivityOptions
import android.app.Application
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.view.View
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.monso.launcher.MonsoApp
import com.monso.launcher.agent.MonsoAccessibility
import com.monso.launcher.assistant.Assistant
import com.monso.launcher.bridge.BridgeControl
import com.monso.launcher.bridge.BridgeStatus
import com.monso.launcher.assistant.Talk
import com.monso.launcher.brain.LocalBrain
import com.monso.launcher.data.apps.AppEntry
import com.monso.launcher.data.apps.IconPack
import com.monso.launcher.data.config.SecretStore
import com.monso.launcher.data.media.MediaHub
import com.monso.launcher.data.media.NowPlaying
import com.monso.launcher.wellbeing.Scheduler
import com.monso.launcher.wellbeing.DayUsage
import com.monso.launcher.wellbeing.UsageRepository
import com.monso.launcher.data.calendar.CalEvent
import com.monso.launcher.data.config.Goal
import com.monso.launcher.data.config.WebLink
import com.monso.launcher.data.config.WebLinks
import com.monso.launcher.data.config.GoalsState
import com.monso.launcher.data.config.LauncherConfig
import com.monso.launcher.data.contacts.ContactHit
import com.monso.launcher.data.notifications.NotifItem
import com.monso.launcher.data.notifications.NotificationsHub
import com.monso.launcher.search.LocalSearch
import com.monso.launcher.search.SettingShortcut
import com.monso.launcher.system.DeviceActions
import com.monso.launcher.system.SystemActions
import com.monso.launcher.voice.WakeWord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

data class ShortcutUi(val info: ShortcutInfo, val label: String, val icon: ImageBitmap?)

/** La próxima alarma del Reloj: cuándo suena y cómo abrirla (la pone la app de la alarma). */
data class NextAlarm(val time: Long, val show: android.app.PendingIntent?)

data class WidgetChoice(val info: AppWidgetProviderInfo, val label: String, val size: String, val preview: ImageBitmap?)

data class SearchResults(
    val query: String,
    val apps: List<AppEntry>,
    val contacts: List<ContactHit>,
    val settings: List<SettingShortcut>,
    val answer: String?,
) {
    companion object {
        val EMPTY = SearchResults("", emptyList(), emptyList(), emptyList(), null)
    }
}

class LauncherViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val graph = (application as MonsoApp).graph

    val config: StateFlow<LauncherConfig> = graph.config.config
    val apps: StateFlow<List<AppEntry>> = graph.apps.apps
    val notifications: StateFlow<List<NotifItem>> = NotificationsHub.items
    val notificationsConnected: StateFlow<Boolean> = NotificationsHub.connected
    val weather = graph.weather.weather
    val nowPlaying: StateFlow<NowPlaying?> = MediaHub.now
    val assistant: Assistant = graph.assistant
    val secrets: SecretStore = graph.secrets
    val usage: UsageRepository = graph.wellbeing.usage
    val accessibilityRunning: StateFlow<Boolean> = MonsoAccessibility.running

    private val eventsState = MutableStateFlow<List<CalEvent>>(emptyList())
    val events: StateFlow<List<CalEvent>> = eventsState.asStateFlow()

    /** Tiempo de pantalla de hoy, para el inicio (null mientras se calcula o si no está activado). */
    private val usageState = MutableStateFlow<DayUsage?>(null)
    val usageToday: StateFlow<DayUsage?> = usageState.asStateFlow()
    private var usageAt = 0L

    /** Marca de tiempo que cambia al empezar cada minuto. */
    val minute: StateFlow<Long> = flow {
        while (true) {
            val now = System.currentTimeMillis()
            emit(now)
            delay(60_000L - now % 60_000L + 50L)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), System.currentTimeMillis())

    private val homePressesFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val homePresses: SharedFlow<Unit> = homePressesFlow.asSharedFlow()

    /** La próxima alarma (del Reloj o de la app que la ponga), para verla bajo la hora. */
    private val alarmState = MutableStateFlow<NextAlarm?>(null)
    val nextAlarm: StateFlow<NextAlarm?> = alarmState.asStateFlow()

    private val alarmReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) = refreshAlarm()
    }

    /** Cambia al volver a la app o al responder a un permiso: la interfaz vuelve a comprobar los permisos. */
    private val permissionTickState = MutableStateFlow(0)
    val permissionTick: StateFlow<Int> = permissionTickState.asStateFlow()

    init {
        viewModelScope.launch {
            minute.collect {
                refreshEvents()
                rolloverGoals()
                // El uso de hoy se recalcula cada cinco minutos (leer los eventos del día entero cuesta un poco).
                if (System.currentTimeMillis() - usageAt > 5 * 60_000L) refreshUsage()
            }
        }
        refreshWeather()
        refreshAlarm()
        // Android avisa cuando cambia la próxima alarma (puesta, quitada o cambiada, también por Monso).
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                app,
                alarmReceiver,
                android.content.IntentFilter(android.app.AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
    }

    override fun onCleared() {
        runCatching { app.unregisterReceiver(alarmReceiver) }
        super.onCleared()
    }

    fun refreshAlarm() {
        val info = runCatching { app.getSystemService(android.app.AlarmManager::class.java)?.nextAlarmClock }.getOrNull()
        alarmState.value = info?.let { NextAlarm(it.triggerTime, it.showIntent) }
    }

    /** Abre la alarma en su app (o el Reloj, si no dice cómo). */
    @Suppress("DEPRECATION")
    fun openNextAlarm() {
        val show = alarmState.value?.show
        val sent = show != null && runCatching {
            val options = if (android.os.Build.VERSION.SDK_INT >= 34) {
                ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
            } else {
                null
            }
            show.send(app, 0, null, null, null, null, options)
        }.isSuccess
        if (!sent) SystemActions.openClock(app)
    }

    fun update(transform: (LauncherConfig) -> LauncherConfig) = graph.config.update(transform)

    fun onHomePressed() {
        homePressesFlow.tryEmit(Unit)
    }

    fun onResume() {
        permissionTickState.value++
        refreshAlarm()
        refreshEvents()
        refreshWeather()
        refreshUsage()
        if (SystemActions.notificationAccess(app) && !NotificationsHub.connected.value) {
            SystemActions.rebindNotifications(app)
        }
        // Con Monso a la vista es cuando Android deja empezar a escuchar «Oye Monso».
        graph.wake.sync(app)
        graph.brain.model.refresh()
        // También el puente de Muse: con el inicio a la vista Android deja pasarlo a primer plano.
        runCatching { BridgeControl.ensure(app) }
    }

    fun onPermissionsChanged() {
        permissionTickState.value++
        refreshEvents()
        refreshWeather(force = true)
        if (SystemActions.notificationAccess(app)) SystemActions.rebindNotifications(app)
        graph.wake.sync(app)
    }

    // ---------- puente de Muse ----------

    val bridgeStatus: StateFlow<BridgeStatus> = BridgeControl.status

    fun setBridge(on: Boolean) = BridgeControl.setEnabled(app, on)

    /** La clave del puente (la crea si aún no hay). */
    fun bridgeToken(): String = BridgeControl.token(graph)

    fun regenerateBridgeToken(): String = BridgeControl.regenerate(graph)

    fun bridgeAddress(): String? = BridgeControl.tailscaleAddress()

    // ---------- «Oye Monso» ----------

    val wake: WakeWord = graph.wake

    /** Activa o apaga la escucha; al activarla descarga el modelo de voz si falta. */
    fun setWakeWord(on: Boolean) {
        graph.config.update { it.copy(ai = it.ai.copy(wakeWord = on)) }
        if (on) graph.wake.model.ensure()
        graph.wake.sync(app, force = true)
    }

    fun setWakeScreenOff(on: Boolean) {
        graph.config.update { it.copy(ai = it.ai.copy(wakeScreenOff = on)) }
    }

    fun deleteVoiceModel() {
        graph.config.update { it.copy(ai = it.ai.copy(wakeWord = false)) }
        graph.wake.sync(app)
        graph.wake.model.delete()
    }

    // ---------- conversación y cerebro del móvil ----------

    val talk: Talk = graph.talk
    val brain: LocalBrain = graph.brain

    fun setConversation(on: Boolean) = graph.config.update { it.copy(ai = it.ai.copy(conversation = on)) }

    fun setLiveListening(on: Boolean) = graph.config.update { it.copy(ai = it.ai.copy(liveListening = on)) }

    fun setBrainMobileData(on: Boolean) = graph.config.update { it.copy(ai = it.ai.copy(brainMobileData = on)) }

    fun setBrainReserve(on: Boolean) {
        graph.config.update { it.copy(ai = it.ai.copy(brainReserve = on)) }
        if (!on) graph.brain.releaseIfIdle()
    }

    fun setBrainKeep(on: Boolean) {
        graph.config.update { it.copy(ai = it.ai.copy(brainKeep = on)) }
        // Al apagarlo, si no se está usando, se libera la memoria ya.
        if (!on) graph.brain.releaseIfIdle()
    }

    /** Elige el cerebro del móvil y, si falta, empieza a descargarlo. */
    fun useLocalBrain() {
        graph.config.update { it.copy(ai = it.ai.copy(provider = "local")) }
        if (!graph.brain.model.isReady()) graph.brain.model.start(allowMobileData = config.value.ai.brainMobileData)
    }

    fun downloadBrain() = graph.brain.model.start(allowMobileData = config.value.ai.brainMobileData)

    fun cancelBrainDownload() = graph.brain.model.cancel()

    /** Olvida que la GPU falló y vuelve a cargar el cerebro con ella. */
    fun retryBrainGpu() {
        graph.brain.retryGpu()
        graph.assistant.prepareBrain()
    }

    /** Prepara el informe de diagnóstico y abre «Compartir». */
    fun shareDiagnostics() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching { com.monso.launcher.system.Diagnostics.build(app, graph) }
                    .onFailure { android.util.Log.w("MonsoDiagnostico", "No se ha podido preparar", it) }
                    .getOrNull()
            } ?: return@launch
            android.util.Log.i("MonsoDiagnostico", "Informe listo (${file.length()} bytes)")
            runCatching { com.monso.launcher.system.Diagnostics.share(app, file) }
                .onFailure { android.util.Log.w("MonsoDiagnostico", "No se ha podido compartir", it) }
        }
    }

    fun deleteBrain() {
        graph.brain.release()
        graph.brain.model.delete()
    }

    fun canWriteSettings(): Boolean = DeviceActions.canWriteSettings(app)

    fun openWriteSettings() = DeviceActions.openWriteSettings(app)

    /** Termina la bienvenida y, si los espacios están vacíos, les pone unas favoritas de partida. */
    fun completeOnboarding() {
        val installed = apps.value
        update { c ->
            val seeded = c.spaces.map { space ->
                if (space.favorites.isNotEmpty()) {
                    space
                } else {
                    val wanted = STARTER_APPS[space.id] ?: STARTER_APPS.getValue("personal")
                    val picked = wanted.mapNotNull { pkg -> installed.firstOrNull { it.packageName == pkg && !it.isWork }?.key }
                        .distinct()
                        .take(c.home.favoritesCount)
                    space.copy(favorites = picked)
                }
            }
            c.copy(onboardingDone = true, spaces = seeded)
        }
    }

    fun refreshEvents() {
        viewModelScope.launch(Dispatchers.IO) { eventsState.value = graph.calendar.upcoming() }
    }

    fun refreshUsage() {
        if (!config.value.home.showUsage) return
        usageAt = System.currentTimeMillis()
        viewModelScope.launch(Dispatchers.IO) {
            usageState.value = if (usage.hasAccess()) runCatching { usage.today() }.getOrNull() else null
        }
    }

    fun refreshWeather(force: Boolean = false) {
        viewModelScope.launch { graph.weather.refresh(config.value.weather, force) }
    }

    fun toast(message: String) {
        Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
    }

    // ---------- apps ----------

    fun launch(entry: AppEntry, view: View?, bounds: Rect?) {
        val options = if (view != null && bounds != null && bounds.width() > 0) {
            ActivityOptions.makeClipRevealAnimation(view, bounds.left, bounds.top, bounds.width(), bounds.height()).toBundle()
        } else {
            null
        }
        if (graph.apps.launch(entry, bounds, options)) {
            recordLaunch(entry)
        } else {
            toast("No se ha podido abrir ${entry.label}")
        }
    }

    fun openAppInfo(entry: AppEntry) {
        graph.apps.openAppInfo(entry)
    }

    fun uninstall(entry: AppEntry) {
        graph.apps.uninstall(entry)
    }

    suspend fun shortcutsFor(entry: AppEntry): List<ShortcutUi> = withContext(Dispatchers.IO) {
        val density = app.resources.displayMetrics.densityDpi
        graph.apps.shortcuts(entry).map { s ->
            val label = (s.shortLabel ?: s.longLabel ?: "").toString()
            val icon = runCatching { graph.apps.shortcutIcon(s, density)?.toBitmap(72, 72)?.asImageBitmap() }.getOrNull()
            ShortcutUi(s, label, icon)
        }.filter { it.label.isNotBlank() }
    }

    fun startShortcut(shortcut: ShortcutUi) {
        if (!graph.apps.startShortcut(shortcut.info)) toast("No se ha podido abrir el acceso directo")
    }

    fun unpinShortcut(shortcut: ShortcutUi): Boolean = graph.apps.unpin(shortcut.info).also { ok ->
        toast(if (ok) "Acceso quitado" else "No se ha podido quitar")
    }

    /** Acción de un gesto lateral: camera, dialer, monso, none o app:<clave>. */
    fun runGesture(action: String): Boolean = when {
        action == "camera" -> SystemActions.openCamera(app)
        action == "dialer" -> SystemActions.openDialer(app)
        action.startsWith("app:") -> {
            val entry = apps.value.firstOrNull { it.key == action.removePrefix("app:") }
            if (entry != null) {
                launch(entry, null, null)
                true
            } else {
                false
            }
        }
        else -> false
    }

    fun labelOf(entry: AppEntry): String = config.value.renamed[entry.key] ?: entry.label

    fun rename(entry: AppEntry, name: String) = update { c ->
        val clean = name.trim()
        c.copy(renamed = if (clean.isEmpty() || clean == entry.label) c.renamed - entry.key else c.renamed + (entry.key to clean))
    }

    fun setIconOverride(entry: AppEntry, style: String?) = update { c ->
        c.copy(iconOverrides = if (style == null) c.iconOverrides - entry.key else c.iconOverrides + (entry.key to style))
    }

    fun hide(entry: AppEntry) = update { c ->
        c.copy(
            hidden = (c.hidden + entry.key).distinct(),
            spaces = c.spaces.map { s -> s.copy(favorites = s.favorites - entry.key) },
        )
    }

    fun unhide(key: String) = update { c -> c.copy(hidden = c.hidden - key) }

    // ---------- webs en el inicio ----------

    /**
     * Pone una web en las favoritas del espacio de ahora. Devuelve false si la dirección no parece una web (y no pone
     * nada).
     */
    fun addWebLink(name: String, address: String): Boolean {
        val url = WebLinks.normalize(address) ?: return false
        val link = WebLink(System.currentTimeMillis(), name.trim().ifBlank { WebLinks.nameFor(url) }.take(30), url)
        update { c ->
            c.copy(
                webLinks = c.webLinks + link,
                spaces = c.spaces.mapIndexed { i, s -> if (i == c.activeSpace) s.copy(favorites = s.favorites + link.key) else s },
            )
        }
        return true
    }

    fun removeWebLink(id: Long) = update { c ->
        c.copy(webLinks = c.webLinks.filterNot { it.id == id }, spaces = c.spaces.map { s -> s.copy(favorites = s.favorites - "web:$id") })
    }

    fun editWebLink(id: Long, name: String, address: String): Boolean {
        val url = WebLinks.normalize(address) ?: return false
        update { c -> c.copy(webLinks = c.webLinks.map { if (it.id == id) it.copy(name = name.trim().ifBlank { WebLinks.nameFor(url) }.take(30), url = url) else it }) }
        return true
    }

    fun openWeb(link: WebLink) {
        val ok = SystemActions.start(app, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link.url)))
        if (!ok) toast("No se ha podido abrir ${link.name}")
    }

    private val browsers: Set<String> by lazy {
        runCatching {
            app.packageManager.queryIntentActivities(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")), 0)
                .map { it.activityInfo.packageName }
                .toSet()
        }.getOrDefault(emptySet())
    }

    /** Si la app es un navegador (en su menú sale «Añadir una web al inicio»). */
    fun isBrowser(entry: AppEntry): Boolean = entry.packageName in browsers

    fun toggleFavorite(entry: AppEntry) = update { c ->
        val index = c.activeSpace.coerceIn(0, c.spaces.lastIndex)
        c.copy(
            spaces = c.spaces.mapIndexed { i, s ->
                if (i != index) s else if (entry.key in s.favorites) s.copy(favorites = s.favorites - entry.key) else s.copy(favorites = s.favorites + entry.key)
            },
        )
    }

    fun setFavorites(spaceIndex: Int, keys: List<String>) = update { c ->
        c.copy(spaces = c.spaces.mapIndexed { i, s -> if (i == spaceIndex) s.copy(favorites = keys) else s })
    }

    // ---------- espacios ----------

    fun switchSpace(delta: Int) {
        val c = config.value
        val n = c.spaces.size
        if (n == 0) return
        graph.goToSpace(((c.activeSpace + delta) % n + n) % n)
    }

    fun setSpace(index: Int) = graph.goToSpace(index)

    fun startFocus(minutes: Int) = graph.focus.start(minutes)

    fun endFocus() = graph.focus.end(notify = false)

    /** Alarga (o acorta, si es negativo) la concentración en marcha. */
    fun extendFocus(minutes: Int) = graph.focus.extend(minutes)

    fun setFocusDnd(on: Boolean) = update { it.copy(wellbeing = it.wellbeing.copy(focusDnd = on)) }

    fun renameSpace(index: Int, name: String) = update { c ->
        c.copy(spaces = c.spaces.mapIndexed { i, s -> if (i == index && name.isNotBlank()) s.copy(name = name.trim()) else s })
    }

    fun cycleSpaceNotifications(index: Int) = update { c ->
        c.copy(
            spaces = c.spaces.mapIndexed { i, s ->
                if (i != index) s else s.copy(notifications = when (s.notifications) { "all" -> "own"; "own" -> "none"; else -> "all" })
            },
        )
    }

    // ---------- objetivos ----------

    private fun today(): String = LocalDate.now().toString()

    private fun rolloverGoals() = graph.rolloverGoals()

    /** Añade un objetivo; con [days] (o si lo dice el texto: «estudiar entre semana») se repite esos días. */
    fun addGoal(text: String, days: List<Int>? = null) {
        graph.addGoal(text, days)
    }

    /** Convierte un objetivo de hoy en fijo para esos días. */
    fun repeatGoal(goal: Goal, days: List<Int>) = graph.addRoutine(goal.text, days)

    fun stopRoutine(id: Long) = graph.stopRoutine(id)

    fun setRoutineDays(id: Long, days: List<Int>) = graph.setRoutineDays(id, days)

    fun toggleGoal(id: Long) = update { c ->
        c.copy(goals = c.goals.copy(items = c.goals.items.map { if (it.id == id) it.copy(done = !it.done) else it }))
    }

    fun removeGoal(id: Long) = update { c ->
        c.copy(goals = c.goals.copy(items = c.goals.items.filterNot { it.id == id }))
    }

    // ---------- sugerencias ----------

    private fun bucket(): Int = (LocalTime.now().hour / 4).coerceIn(0, 5)

    private fun recordLaunch(entry: AppEntry) = update { c ->
        val counts = (c.launchStats[entry.key] ?: List(6) { 0 }).toMutableList()
        while (counts.size < 6) counts += 0
        val b = bucket()
        counts[b] = counts[b] + 1
        var stats = c.launchStats + (entry.key to counts.toList())
        if (stats.size > 300) stats = stats.entries.sortedByDescending { e -> e.value.sum() }.take(250).associate { it.key to it.value }
        c.copy(launchStats = stats)
    }

    /** Apps que sueles abrir a esta hora y que no están en favoritas. */
    fun suggestions(all: List<AppEntry>, cfg: LauncherConfig, favorites: Set<String>): List<AppEntry> {
        val b = bucket()
        val hidden = cfg.hidden.toSet()
        val byKey = all.associateBy { it.key }
        val byHabit = cfg.launchStats.entries
            .asSequence()
            .filter { it.key !in favorites && it.key !in hidden && (it.value.getOrNull(b) ?: 0) >= 2 }
            .sortedByDescending { it.value.getOrNull(b) ?: 0 }
            .mapNotNull { byKey[it.key] }
            .toList()
        // Con auriculares puestos, primero la música.
        val music = if (DeviceActions.headsetConnected(app)) {
            MUSIC_APPS.mapNotNull { pkg -> all.firstOrNull { it.packageName == pkg && !it.isWork } }
                .filter { it.key !in favorites && it.key !in hidden }
                .take(1)
        } else {
            emptyList()
        }
        return (music + byHabit).distinctBy { it.key }.take(3)
    }

    // ---------- búsqueda ----------

    suspend fun search(query: String, all: List<AppEntry>): SearchResults = withContext(Dispatchers.Default) {
        val q = LocalSearch.normalize(query)
        if (q.isEmpty()) return@withContext SearchResults.EMPTY
        val cfg = config.value
        val hidden = cfg.hidden.toSet()
        val appsFound = all.asSequence()
            .filter { it.key !in hidden }
            // Una app renombrada se encuentra por su nombre nuevo y también por el de siempre.
            .map { app ->
                val renamed = cfg.renamed[app.key]
                val own = LocalSearch.score(LocalSearch.normalize(renamed ?: app.label), q)
                app to if (renamed == null) own else maxOf(own, LocalSearch.score(LocalSearch.normalize(app.label), q) - 1)
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(6)
            .map { it.first }
            .toList()
        val contacts = withContext(Dispatchers.IO) { graph.contacts.search(query.trim()) }
        val answer = LocalSearch.calc(query)?.let { "${query.trim()} = ${LocalSearch.format(it)}" } ?: LocalSearch.convert(q)
        SearchResults(query.trim(), appsFound, contacts, LocalSearch.settingsFor(q), answer)
    }

    fun openContact(hit: ContactHit) = graph.contacts.open(hit)
    fun dialContact(hit: ContactHit) = graph.contacts.dial(hit)
    fun messageContact(hit: ContactHit) = graph.contacts.message(hit)

    fun runSetting(setting: SettingShortcut) {
        if (setting.action == "torch") {
            if (!SystemActions.toggleTorch(app)) toast("No se ha podido usar la linterna")
        } else if (!SystemActions.start(app, Intent(setting.action))) {
            SystemActions.start(app, Intent(android.provider.Settings.ACTION_SETTINGS))
        }
    }

    fun webSearch(query: String) {
        SystemActions.webSearch(app, query)
    }

    // ---------- notificaciones ----------

    fun dismiss(item: NotifItem) = NotificationsHub.dismiss(item)
    fun dismissAll(items: List<NotifItem>) = NotificationsHub.dismissAll(items)

    fun openNotification(item: NotifItem) {
        if (!NotificationsHub.open(app, item)) {
            val entry = apps.value.firstOrNull { it.userKey == item.userKey }
            if (entry != null) launch(entry, null, null)
        }
    }

    fun reply(item: NotifItem, text: String): Boolean {
        val ok = NotificationsHub.reply(app, item, text)
        toast(if (ok) "Respuesta enviada" else "Esta app no deja responder desde aquí")
        return ok
    }

    // ---------- tiempo ----------

    fun setWeatherCity(name: String) {
        viewModelScope.launch {
            val place = graph.weather.geocode(name)
            if (place == null) {
                toast("No encuentro esa ciudad")
            } else {
                update { c -> c.copy(weather = c.weather.copy(mode = "city", city = place.name, lat = place.lat, lon = place.lon)) }
                graph.weather.refresh(config.value.weather, force = true)
            }
        }
    }

    fun setWeatherMode(mode: String) {
        update { c -> c.copy(weather = c.weather.copy(mode = mode)) }
        refreshWeather(force = true)
    }

    fun iconsChanged() = graph.icons.clear()

    fun iconPacks(): List<IconPack> = graph.icons.packs.installed()

    fun exportConfig(): String = graph.config.exportJson()

    fun importConfig(text: String): Boolean {
        val ok = graph.config.importJson(text)
        if (ok) {
            graph.icons.clear()
            Scheduler.rearmAll(app, config.value)
        }
        return ok
    }

    /** Si se puede volver a como estaba antes de restaurar la última copia (durante un día). */
    fun canUndoImport(): Boolean = graph.config.canUndoImport()

    fun undoImport() {
        if (graph.config.undoImport()) {
            graph.icons.clear()
            Scheduler.rearmAll(app, config.value)
            toast("Configuración de antes recuperada")
        } else {
            toast("No se ha podido deshacer")
        }
    }

    fun moveFavorite(spaceIndex: Int, key: String, delta: Int) = update { c ->
        c.copy(
            spaces = c.spaces.mapIndexed { i, s ->
                if (i != spaceIndex) {
                    s
                } else {
                    val list = s.favorites.toMutableList()
                    val from = list.indexOf(key)
                    val to = (from + delta).coerceIn(0, list.lastIndex)
                    if (from >= 0 && from != to) {
                        list.removeAt(from)
                        list.add(to, key)
                    }
                    s.copy(favorites = list)
                }
            },
        )
    }

    fun removeFavorite(spaceIndex: Int, key: String) = update { c ->
        c.copy(spaces = c.spaces.mapIndexed { i, s -> if (i == spaceIndex) s.copy(favorites = s.favorites - key) else s })
    }

    // ---------- asistente y bienestar ----------

    fun ask(text: String, viaVoice: Boolean) {
        graph.assistant.ask(text, viaVoice)
    }

    fun onNotificationsShown(items: List<NotifItem>) = graph.assistant.refreshSummary(items)

    fun markGoalsPrompted() = update { c -> c.copy(goals = c.goals.copy(day = today(), prompted = true)) }

    fun setLimit(packageName: String, minutes: Int?) = update { c ->
        c.copy(limits = if (minutes == null || minutes <= 0) c.limits - packageName else c.limits + (packageName to minutes.coerceIn(5, 600)))
    }

    fun toggleProtected(packageName: String) = update { c ->
        val list = c.ai.protectedApps
        c.copy(ai = c.ai.copy(protectedApps = if (packageName in list) list - packageName else list + packageName))
    }

    fun isProtected(packageName: String): Boolean = graph.isProtected(packageName)

    fun labelForPackage(packageName: String): String = graph.labelFor(packageName)

    fun saveKey(name: String, value: String) = graph.secrets.set(name, value)

    /** Comprueba la clave pidiendo la lista de modelos. Devuelve el mensaje para el usuario. */
    suspend fun testAi(): Pair<Boolean, List<String>> {
        val provider = graph.assistant.provider() ?: return false to emptyList()
        return try {
            true to provider.models().sorted()
        } catch (e: Exception) {
            toast(e.message ?: "No funciona")
            false to emptyList()
        }
    }

    fun rescheduleReminders() = Scheduler.scheduleDaily(app, config.value)

    // ---------- widgets ----------

    val widgets = graph.widgets

    fun widgetChoices(entry: AppEntry): List<WidgetChoice> {
        val density = app.resources.displayMetrics.density
        val dpi = app.resources.displayMetrics.densityDpi
        return graph.widgets.providersFor(entry.packageName, entry.user).map { info ->
            val label = runCatching { info.loadLabel(app.packageManager) }.getOrNull()?.toString()?.trim().orEmpty().ifEmpty { entry.label }
            val w = (info.minWidth / density).toInt()
            val h = (info.minHeight / density).toInt()
            val preview = runCatching { info.loadPreviewImage(app, dpi)?.toBitmap(192, 132)?.asImageBitmap() }.getOrNull()
            WidgetChoice(info, label, "${w} × ${h} dp", preview)
        }
    }

    fun addWidgetToSpace(id: Int) = update { c ->
        val index = c.activeSpace.coerceIn(0, (c.spaces.size - 1).coerceAtLeast(0))
        c.copy(spaces = c.spaces.mapIndexed { i, s -> if (i == index) s.copy(widgets = s.widgets + id) else s })
    }

    fun removeWidget(id: Int) {
        graph.widgets.delete(id)
        update { c ->
            c.copy(
                spaces = c.spaces.map { s -> s.copy(widgets = s.widgets - id) },
                widgetHeights = c.widgetHeights - id,
            )
        }
    }

    fun setWidgetHeight(id: Int, dp: Int) = update { c -> c.copy(widgetHeights = c.widgetHeights + (id to dp)) }

    fun moveWidget(id: Int, delta: Int) = update { c ->
        c.copy(
            spaces = c.spaces.map { s ->
                val list = s.widgets.toMutableList()
                val from = list.indexOf(id)
                if (from < 0) {
                    s
                } else {
                    val to = (from + delta).coerceIn(0, list.lastIndex)
                    list.removeAt(from)
                    list.add(to, id)
                    s.copy(widgets = list)
                }
            },
        )
    }

    private companion object {
        val MUSIC_APPS = listOf(
            "com.spotify.music",
            "com.google.android.apps.youtube.music",
            "deezer.android.app",
            "com.amazon.mp3",
            "com.apple.android.music",
            "com.audible.application",
            "com.miui.player",
        )

        /** Favoritas de partida, por espacio, si esas apps están instaladas. */
        val STARTER_APPS = mapOf(
            "personal" to listOf(
                "com.whatsapp", "org.telegram.messenger", "com.instagram.android", "com.spotify.music",
                "com.google.android.apps.maps", "com.google.android.apps.photos", "com.miui.gallery",
                "com.google.android.gm", "com.google.android.youtube", "com.android.chrome",
                "com.android.camera",
            ),
            "trabajo" to listOf(
                "com.google.android.gm", "com.microsoft.office.outlook", "com.google.android.calendar",
                "com.Slack", "com.microsoft.teams", "com.google.android.apps.docs", "com.google.android.keep",
                "com.miui.notes", "com.linkedin.android", "com.google.android.dialer",
            ),
            "foco" to listOf(
                "com.google.android.dialer", "com.android.contacts", "com.google.android.keep", "com.miui.notes",
                "com.google.android.calendar", "com.google.android.deskclock", "com.android.deskclock",
                "com.spotify.music",
            ),
        )
    }
}
