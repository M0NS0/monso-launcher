package com.monso.launcher.ui.home

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monso.launcher.agent.MonsoAccessibility
import com.monso.launcher.assistant.AssistantEvent
import com.monso.launcher.data.media.MediaHub
import java.time.LocalDate
import java.time.LocalTime
import com.monso.launcher.data.apps.AppEntry
import com.monso.launcher.data.config.LauncherConfig
import com.monso.launcher.system.SystemActions
import com.monso.launcher.ui.LauncherViewModel
import com.monso.launcher.ui.sheets.AppMenu
import com.monso.launcher.ui.sheets.CustomizeSheet
import com.monso.launcher.ui.sheets.MonsoSheet
import com.monso.launcher.ui.theme.LocalMonso

sealed interface Overlay {
    data object None : Overlay
    data class Drawer(val letter: Char?) : Overlay
    data object Monso : Overlay
    data object Customize : Overlay
    data class Menu(val app: AppEntry, val anchor: Rect?) : Overlay
    data class WidgetMenu(val id: Int) : Overlay
}

private data class AlphaDrag(val letter: Char?, val fingerY: Float, val pick: String?)

@Composable
fun HomeScreen(vm: LauncherViewModel, cfg: LauncherConfig) {
    val c = LocalMonso.current
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current

    val apps by vm.apps.collectAsStateWithLifecycle()
    val notifications by vm.notifications.collectAsStateWithLifecycle()
    val connected by vm.notificationsConnected.collectAsStateWithLifecycle()
    val now by vm.minute.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    val weather by vm.weather.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val aiSummary by vm.assistant.summary.collectAsStateWithLifecycle()

    var overlay by remember { mutableStateOf<Overlay>(Overlay.None) }
    var expandedNotif by remember { mutableStateOf<String?>(null) }
    var summaryExpanded by remember { mutableStateOf(false) }
    var alphaTop by remember { mutableFloatStateOf(0f) }
    var drag by remember { mutableStateOf<AlphaDrag?>(null) }
    /** «Luego» en la pregunta de la mañana: vuelve a salir pasada media hora. */
    var morningLaterUntil by remember { mutableLongStateOf(0L) }
    val popupBounds = remember { HashMap<String, Rect>() }
    val widgetBounds = remember { HashMap<Int, Rect>() }
    val coordinator = remember { GestureCoordinator() }

    LaunchedEffect(Unit) {
        vm.homePresses.collect {
            overlay = Overlay.None
            expandedNotif = null
            summaryExpanded = false
        }
    }
    LaunchedEffect(Unit) {
        vm.assistant.events.collect { if (it is AssistantEvent.CloseUi) overlay = Overlay.None }
    }
    LaunchedEffect(notifications) { vm.onNotificationsShown(notifications) }
    BackHandler(enabled = overlay != Overlay.None || expandedNotif != null || summaryExpanded) {
        when {
            overlay != Overlay.None -> overlay = Overlay.None
            else -> {
                expandedNotif = null
                summaryExpanded = false
            }
        }
    }

    val rightSide = cfg.look.alphabetSide != "left"
    val spaceIndex = cfg.activeSpace.coerceIn(0, (cfg.spaces.size - 1).coerceAtLeast(0))
    val space = cfg.spaces.getOrNull(spaceIndex)
    val focusActive = space?.focus == true && cfg.focusUntil > now
    val hidden = remember(cfg.hidden) { cfg.hidden.toSet() }
    val byKey = remember(apps) { apps.associateBy { it.key } }
    val visible = remember(apps, hidden) { apps.filter { it.key !in hidden } }
    val favorites = remember(space, byKey, hidden) {
        space?.favorites.orEmpty().mapNotNull { byKey[it] }.filter { it.key !in hidden }
    }
    val favoriteKeys = remember(favorites) { favorites.map { it.key }.toSet() }
    val favoriteUsers = remember(favorites) { favorites.map { it.userKey }.toSet() }

    fun label(app: AppEntry): String = cfg.renamed[app.key] ?: app.label
    fun iconStyle(app: AppEntry): String = cfg.iconOverrides[app.key] ?: cfg.look.icons

    val groups = remember(visible, cfg.renamed) {
        visible.groupBy { letterOf(cfg.renamed[it.key] ?: it.label) }
    }

    // Avisos del espacio activo.
    val spaceNotifs = when {
        focusActive || space?.notifications == "none" -> emptyList()
        space?.notifications == "own" -> notifications.filter { it.userKey in favoriteUsers }
        else -> notifications
    }
    val notifsByApp = remember(spaceNotifs) { spaceNotifs.groupBy { it.userKey } }
    val important = spaceNotifs.filter { it.important }
    val others = spaceNotifs.size - important.size
    val appByUser = remember(apps) { apps.associateBy { it.userKey } }

    fun launch(app: AppEntry, bounds: android.graphics.Rect? = null) {
        vm.launch(app, view, bounds)
        overlay = Overlay.None
        drag = null
    }

    val rowHeight = when (cfg.look.density) {
        "compact" -> 46.dp
        "airy" -> 62.dp
        else -> 54.dp
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().background(c.ink)) {
        Column(
            Modifier
                .fillMaxSize()
                .homeGestures(
                    coordinator = coordinator,
                    enabled = { overlay == Overlay.None },
                    onSwipe = { dir ->
                        when (dir) {
                            SwipeDir.Up -> overlay = Overlay.Monso
                            SwipeDir.Down -> when (cfg.gestures.swipeDown) {
                                "shade" -> if (!SystemActions.expandNotifications(context) && MonsoAccessibility.instance?.openNotificationShade() != true) {
                                    vm.toast("No se ha podido abrir el panel")
                                }
                                "monso" -> overlay = Overlay.Monso
                            }
                            SwipeDir.Left -> if (cfg.gestures.swipeLeft == "monso") overlay = Overlay.Monso else vm.runGesture(cfg.gestures.swipeLeft)
                            SwipeDir.Right -> if (cfg.gestures.swipeRight == "monso") overlay = Overlay.Monso else vm.runGesture(cfg.gestures.swipeRight)
                        }
                    },
                    onTwoFinger = { dx ->
                        vm.switchSpace(if (dx < 0) 1 else -1)
                        expandedNotif = null
                        if (cfg.look.haptics) view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    },
                    onLongPress = {
                        if (cfg.look.haptics) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        overlay = Overlay.Customize
                    },
                    excluded = { p -> widgetBounds.values.any { it.contains(p) } },
                    onDoubleTap = {
                        when (cfg.gestures.doubleTap) {
                            "lock" -> if (MonsoAccessibility.instance?.lockScreen() != true) {
                                vm.toast("Para bloquear con doble toque, activa el servicio de accesibilidad en Personalizar › Monso")
                            }
                            "monso" -> overlay = Overlay.Monso
                        }
                    },
                )
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(horizontal = 18.dp),
        ) {
            TopBar(
                spaceName = space?.name ?: "Inicio",
                spaceCount = cfg.spaces.size,
                activeIndex = spaceIndex,
                focusMinutesLeft = if (focusActive) (((cfg.focusUntil - now) / 60_000L).toInt() + 1) else null,
                onCustomize = { overlay = Overlay.Customize },
                onSpace = {
                    vm.switchSpace(1)
                    expandedNotif = null
                },
            )
            ClockBlock(
                now = now,
                use24h = cfg.home.clock24h,
                weather = weather,
                showWeather = cfg.home.showWeather,
                onClock = { SystemActions.openClock(context) },
                onWeather = { SystemActions.openWeather(context) },
            )
            val next = events.firstOrNull()
            if (cfg.home.showEvent && next != null) {
                EventRow(next, now) { SystemActions.openCalendar(context, next.id) }
            }
            val playing = nowPlaying
            if (cfg.home.showMusic && playing != null) {
                MusicCard(
                    now = playing,
                    onOpen = { MediaHub.open(context) },
                    onPrevious = { MediaHub.previous() },
                    onPlayPause = { MediaHub.playPause() },
                    onNext = { MediaHub.next() },
                )
            }
            if (cfg.home.showGoals) {
                GoalsRow(
                    goals = cfg.goals.items,
                    onToggle = { vm.toggleGoal(it.id) },
                    onRemove = { vm.removeGoal(it.id) },
                    onAdd = { vm.addGoal(it) },
                )
            }
            val widgetIds = space?.widgets.orEmpty()
            if (widgetIds.isNotEmpty() && !focusActive) {
                WidgetsBlock(
                    ids = widgetIds,
                    heights = cfg.widgetHeights,
                    repo = vm.widgets,
                    onMenu = { id -> overlay = Overlay.WidgetMenu(id) },
                    bounds = widgetBounds,
                )
            } else {
                widgetBounds.clear()
            }
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onGloballyPositioned { alphaTop = it.positionInRoot().y },
            ) {
                val sidePadding = Modifier.padding(start = if (rightSide) 0.dp else 40.dp, end = if (rightSide) 40.dp else 0.dp)
                if (cfg.home.showSummary) {
                    SummaryCard(
                        connected = connected,
                        focusActive = focusActive,
                        important = important,
                        otherCount = others,
                        aiSummary = if (focusActive) null else aiSummary,
                        appLabel = { n -> appByUser[n.userKey]?.let { label(it) } ?: "" },
                        expanded = summaryExpanded,
                        onToggle = { summaryExpanded = !summaryExpanded },
                        onOpen = { n -> vm.openNotification(n) },
                        onClearAll = {
                            vm.dismissAll(spaceNotifs)
                            summaryExpanded = false
                        },
                        onEnableAccess = { SystemActions.openNotificationAccess(context) },
                        modifier = sidePadding,
                    )
                }
                if (cfg.home.showSuggestions && !focusActive) {
                    Box(sidePadding) {
                        SuggestionsRow(
                            apps = vm.suggestions(apps, cfg, favoriteKeys),
                            label = { label(it) },
                            iconStyle = { iconStyle(it) },
                            onLaunch = { launch(it) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                FitColumn(Modifier.weight(1f).fillMaxWidth().then(sidePadding)) {
                    favorites.take(cfg.home.favoritesCount).forEach { app ->
                        FavoriteRow(
                            app = app,
                            label = label(app),
                            iconStyle = iconStyle(app),
                            rowHeight = rowHeight,
                            notifs = notifsByApp[app.userKey].orEmpty(),
                            now = now,
                            expanded = notifsByApp[app.userKey]?.any { it.key == expandedNotif } == true,
                            coordinator = coordinator,
                            onToggleNotif = { key -> expandedNotif = key },
                            onLaunch = { a, r -> launch(a, r?.toAndroid()) },
                            onMenu = { a, r -> overlay = Overlay.Menu(a, r) },
                            onReply = { n, text -> vm.reply(n, text) },
                            onDismiss = { n ->
                                vm.dismiss(n)
                                expandedNotif = null
                            },
                            onOpenNotif = { n ->
                                vm.openNotification(n)
                                expandedNotif = null
                            },
                        )
                    }
                    if (favorites.isEmpty()) {
                        EmptyFavorites()
                    }
                }
            }
        }

        val currentOverlay = overlay
        if (currentOverlay is Overlay.Drawer) {
            AllAppsDrawer(
                groups = groups,
                letter = currentOverlay.letter,
                total = visible.size,
                rightSide = rightSide,
                label = { label(it) },
                iconStyle = { iconStyle(it) },
                coordinator = coordinator,
                onLaunch = { a, r -> launch(a, r) },
                onMenu = { a, r -> overlay = Overlay.Menu(a, r) },
                onClose = { overlay = Overlay.None },
            )
        }

        if (currentOverlay == Overlay.None || currentOverlay is Overlay.Drawer) {
            val topPx = if (currentOverlay is Overlay.Drawer) with(density) { 96.dp.toPx() } else alphaTop
            AlphabetStrip(
                available = groups.keys,
                rightSide = rightSide,
                haptics = cfg.look.haptics,
                modifier = Modifier
                    .align(if (rightSide) Alignment.TopEnd else Alignment.TopStart)
                    .alphabetArea(rightSide, topPx, navBottom + 18.dp, density),
                onStart = {
                    drag = AlphaDrag(null, 0f, null)
                    popupBounds.clear()
                },
                onLetter = { l ->
                    drag = (drag ?: AlphaDrag(null, 0f, null)).copy(letter = l)
                    if (overlay is Overlay.Drawer) overlay = Overlay.Drawer(l)
                },
                onMove = { p: Offset, outside: Boolean ->
                    val pick = if (outside) popupBounds.entries.firstOrNull { it.value.contains(p) }?.key else null
                    drag = (drag ?: AlphaDrag(null, 0f, null)).copy(fingerY = p.y, pick = pick)
                },
                onEnd = { p: Offset, outside: Boolean ->
                    val letter = drag?.letter
                    drag = null
                    val pick = if (outside) popupBounds.entries.firstOrNull { it.value.contains(p) }?.key else null
                    val target = pick?.let { byKey[it] }
                    when {
                        target != null -> launch(target)
                        overlay !is Overlay.Drawer && letter != null -> overlay = Overlay.Drawer(letter)
                    }
                },
            )
            val d = drag
            val popupLetter = d?.letter
            if (d != null && popupLetter != null && overlay !is Overlay.Drawer) {
                LetterPopup(
                    letter = popupLetter,
                    apps = groups[popupLetter].orEmpty(),
                    fingerY = d.fingerY,
                    highlighted = d.pick,
                    rightSide = rightSide,
                    label = { label(it) },
                    iconStyle = { iconStyle(it) },
                    itemBounds = popupBounds,
                )
            }
        }

        val morning = cfg.wellbeing.morningPrompt && currentOverlay == Overlay.None && !cfg.goals.prompted &&
            cfg.goals.day == LocalDate.now().toString() && LocalTime.now().hour in 5..13 && now >= morningLaterUntil
        if (morning) {
            MorningPrompt(
                goals = cfg.goals.items,
                onAdd = { vm.addGoal(it) },
                onToggle = { vm.toggleGoal(it.id) },
                onDone = { vm.markGoalsPrompted() },
                onLater = { morningLaterUntil = System.currentTimeMillis() + 30 * 60_000L },
            )
        }

        when (currentOverlay) {
            Overlay.Monso -> MonsoSheet(
                vm = vm,
                cfg = cfg,
                apps = visible,
                label = { label(it) },
                iconStyle = { iconStyle(it) },
                onLaunch = { launch(it) },
                onDismiss = { overlay = Overlay.None },
            )
            Overlay.Customize -> CustomizeSheet(vm = vm, cfg = cfg, apps = apps, onDismiss = { overlay = Overlay.None })
            is Overlay.WidgetMenu -> WidgetMenu(
                id = currentOverlay.id,
                height = cfg.widgetHeights[currentOverlay.id],
                onHeight = { vm.setWidgetHeight(currentOverlay.id, it) },
                onMove = { vm.moveWidget(currentOverlay.id, it) },
                onRemove = {
                    vm.removeWidget(currentOverlay.id)
                    overlay = Overlay.None
                },
                onDismiss = { overlay = Overlay.None },
            )
            is Overlay.Menu -> AppMenu(
                app = currentOverlay.app,
                anchor = currentOverlay.anchor,
                vm = vm,
                cfg = cfg,
                isFavorite = currentOverlay.app.key in favoriteKeys,
                onDismiss = { overlay = Overlay.None },
            )
            else -> Unit
        }
    }
}

@Composable
private fun EmptyFavorites() {
    val c = LocalMonso.current
    Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        com.monso.launcher.ui.theme.T(
            "Este espacio aún no tiene favoritas.",
            color = c.paper,
        )
        com.monso.launcher.ui.theme.T(
            "Desliza por el abecedario y mantén pulsada una app para añadirla.",
            color = c.muted,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
