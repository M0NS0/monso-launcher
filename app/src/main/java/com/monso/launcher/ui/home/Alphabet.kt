package com.monso.launcher.ui.home

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monso.launcher.data.apps.AppEntry
import com.monso.launcher.search.LocalSearch
import com.monso.launcher.ui.theme.Glyph
import com.monso.launcher.ui.theme.Glyphs
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.LocalMonsoType
import com.monso.launcher.ui.theme.T
import kotlin.math.exp
import kotlin.math.roundToInt
import com.monso.launcher.ui.theme.monsoSurface

val LETTERS: List<Char> = "ABCDEFGHIJKLMNÑOPQRSTUVWXYZ#".toList()

fun letterOf(label: String): Char {
    val first = label.trim().firstOrNull()?.uppercaseChar() ?: return '#'
    if (first == 'Ñ') return 'Ñ'
    val plain = LocalSearch.normalize(first.toString()).uppercase().firstOrNull() ?: return '#'
    return if (plain in 'A'..'Z') plain else '#'
}

private class StripHolder {
    var coords: LayoutCoordinates? = null
}

/**
 * Abecedario del borde con efecto ola. Informa de la letra bajo el dedo, de la posición del
 * dedo en la pantalla y de si ha salido de la franja hacia la lista (para elegir una app).
 */
@Composable
fun AlphabetStrip(
    available: Set<Char>,
    rightSide: Boolean,
    haptics: Boolean,
    modifier: Modifier = Modifier,
    onStart: () -> Unit,
    onLetter: (Char) -> Unit,
    onMove: (position: Offset, outside: Boolean) -> Unit,
    onEnd: (position: Offset, outside: Boolean) -> Unit,
) {
    val c = LocalMonso.current
    val view = LocalView.current
    val density = LocalDensity.current
    val holder = remember { StripHolder() }
    val startDrag by rememberUpdatedState(onStart)
    val letterChanged by rememberUpdatedState(onLetter)
    val moved by rememberUpdatedState(onMove)
    val ended by rememberUpdatedState(onEnd)
    var dragY by remember { mutableFloatStateOf(-1f) }
    var active by remember { mutableStateOf<Char?>(null) }
    var height by remember { mutableIntStateOf(1) }
    val spread = with(density) { 42.dp.toPx() }
    val push = with(density) { 44.dp.toPx() }
    val outsideDistance = with(density) { 26.dp.toPx() }
    val n = LETTERS.size

    fun nearestAvailable(index: Int): Char? {
        for (d in 0 until n) {
            val down = index + d
            val up = index - d
            if (down < n && LETTERS[down] in available) return LETTERS[down]
            if (up >= 0 && LETTERS[up] in available) return LETTERS[up]
        }
        return null
    }

    Box(
        modifier
            .width(34.dp)
            .onGloballyPositioned { holder.coords = it }
            .onSizeChanged { height = it.height.coerceAtLeast(1) }
            .pointerInput(available, rightSide) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    startDrag()
                    var last = down.position
                    fun update(p: Offset) {
                        last = p
                        dragY = p.y
                        val index = ((p.y / size.height) * n).toInt().coerceIn(0, n - 1)
                        val letter = nearestAvailable(index)
                        if (letter != null && letter != active) {
                            active = letter
                            if (haptics) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            letterChanged(letter)
                        }
                        val outside = if (rightSide) p.x < -outsideDistance else p.x > size.width + outsideDistance
                        val root = holder.coords?.localToRoot(p) ?: p
                        moved(root, outside)
                    }
                    update(down.position)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            last = change.position
                            break
                        }
                        change.consume()
                        update(change.position)
                    }
                    val outside = if (rightSide) last.x < -outsideDistance else last.x > size.width + outsideDistance
                    val root = holder.coords?.localToRoot(last) ?: last
                    dragY = -1f
                    active = null
                    ended(root, outside)
                }
            },
    ) {
        val t = LocalMonsoType.current
        Column(Modifier.fillMaxSize()) {
            LETTERS.forEachIndexed { i, letter ->
                val color = when {
                    letter == active -> c.accent
                    letter in available -> c.muted
                    else -> c.muted.copy(alpha = 0.3f)
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    BasicText(
                        text = letter.toString(),
                        // La ola se calcula al dibujar, con la posición del dedo leída aquí: mover el dedo solo
                        // vuelve a dibujar las letras, sin componerlas otra vez (antes, las 28 en cada movimiento).
                        modifier = Modifier.graphicsLayer {
                            val y = dragY
                            val w = if (y < 0f) 0f else {
                                val d = ((i + 0.5f) * height / n - y) / spread
                                exp(-(d * d))
                            }
                            translationX = (if (rightSide) -1f else 1f) * w * push
                            scaleX = 1f + w * 0.9f
                            scaleY = 1f + w * 0.9f
                        },
                        style = TextStyle(
                            color = color,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = t.ui,
                            textAlign = TextAlign.Center,
                        ),
                    )
                }
            }
        }
    }
}

/**
 * El abecedario del borde y la ventana con las apps de la letra. Dónde está el dedo se guarda aquí, y no en la pantalla
 * de inicio: antes, cada movimiento del dedo volvía a componer el inicio entero (favoritas, avisos, cabecera); ahora
 * solo se mueven las letras y la ventana, y la ventana solo se vuelve a componer al cambiar de letra o de app elegida.
 */
@Composable
fun BoxScope.AlphabetLayer(
    groups: Map<Char, List<AppEntry>>,
    byKey: Map<String, AppEntry>,
    rightSide: Boolean,
    haptics: Boolean,
    /** Con la lista de todas las apps abierta: la letra la lleva a su sitio en vez de abrir la ventana. */
    inDrawer: Boolean,
    topPx: Float,
    bottomPadding: Dp,
    label: (AppEntry) -> String,
    iconStyle: (AppEntry) -> String,
    now: Long,
    onLetterInDrawer: (Char) -> Unit,
    onOpenDrawer: (Char) -> Unit,
    onLaunch: (AppEntry) -> Unit,
) {
    val density = LocalDensity.current
    var letter by remember { mutableStateOf<Char?>(null) }
    var pick by remember { mutableStateOf<String?>(null) }
    val fingerY = remember { mutableFloatStateOf(0f) }
    val popupBounds = remember { HashMap<String, Rect>() }

    fun pickAt(p: Offset, outside: Boolean): String? =
        if (outside) popupBounds.entries.firstOrNull { it.value.contains(p) }?.key else null

    AlphabetStrip(
        available = groups.keys,
        rightSide = rightSide,
        haptics = haptics,
        modifier = Modifier
            .align(if (rightSide) Alignment.TopEnd else Alignment.TopStart)
            .alphabetArea(rightSide, topPx, bottomPadding, density),
        onStart = {
            letter = null
            pick = null
            popupBounds.clear()
        },
        onLetter = { l ->
            letter = l
            if (inDrawer) onLetterInDrawer(l)
        },
        onMove = { p: Offset, outside: Boolean ->
            fingerY.floatValue = p.y
            // Solo cambia (y vuelve a componer la ventana) al pasar a otra app.
            pick = pickAt(p, outside)
        },
        onEnd = { p: Offset, outside: Boolean ->
            val last = letter
            val target = pickAt(p, outside)?.let { byKey[it] }
            letter = null
            pick = null
            when {
                target != null -> onLaunch(target)
                !inDrawer && last != null -> onOpenDrawer(last)
            }
        },
    )
    val shown = letter
    if (shown != null && !inDrawer) {
        LetterPopup(
            letter = shown,
            apps = groups[shown].orEmpty(),
            fingerY = { fingerY.floatValue },
            highlighted = pick,
            rightSide = rightSide,
            label = label,
            iconStyle = iconStyle,
            itemBounds = popupBounds,
            now = now,
        )
    }
}

/** Las apps de la letra activa junto al dedo; deslizando hacia ellas y soltando se abre una. */
@Composable
fun LetterPopup(
    letter: Char,
    apps: List<AppEntry>,
    /** Dónde está el dedo: se lee al colocar la ventana, así que moverlo no vuelve a componerla. */
    fingerY: () -> Float,
    highlighted: String?,
    rightSide: Boolean,
    label: (AppEntry) -> String,
    iconStyle: (AppEntry) -> String,
    itemBounds: MutableMap<String, Rect>,
    now: Long = System.currentTimeMillis(),
) {
    val c = LocalMonso.current
    var popupHeight by remember { mutableIntStateOf(0) }
    var containerHeight by remember { mutableIntStateOf(0) }
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { containerHeight = it.height },
    ) {
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier
                .align(if (rightSide) Alignment.TopEnd else Alignment.TopStart)
                .offset {
                    val top = (fingerY() - popupHeight / 2f).coerceIn(24f, (containerHeight - popupHeight - 24f).coerceAtLeast(24f))
                    IntOffset(0, top.roundToInt())
                }
                .padding(start = if (rightSide) 0.dp else 56.dp, end = if (rightSide) 56.dp else 0.dp)
                .widthIn(min = 180.dp, max = 260.dp)
                .onSizeChanged { popupHeight = it.height }
                .clip(shape)
                .background(c.ink2)
                .border(1.dp, c.line, shape)
                .padding(vertical = 8.dp),
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    letter.toString(),
                    style = TextStyle(color = c.accent, fontSize = 26.sp, fontFamily = LocalMonsoType.current.dot, fontWeight = FontWeight.Bold),
                )
                Spacer(Modifier.width(10.dp))
                Label("${apps.size} apps")
            }
            apps.take(9).forEach { app ->
                val selected = highlighted == app.key
                Row(
                    Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { itemBounds[app.key] = it.boundsInRoot() }
                        .then(if (selected) Modifier.background(c.ink3) else Modifier)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val style = iconStyle(app)
                    if (style != "none") {
                        AppIcon(app, style, 28.dp, label = label(app))
                        Spacer(Modifier.width(10.dp))
                    }
                    T(label(app), size = 16.sp, maxLines = 1, color = if (selected) c.accent else c.paper, modifier = Modifier.weight(1f, fill = false))
                    AppTags(app, now)
                }
            }
            if (apps.size > 9) T("y ${apps.size - 9} más: suelta en el borde para verlas", size = 12.sp, color = c.muted, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
        }
    }
}

/** Todas las apps, agrupadas por letra. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AllAppsDrawer(
    groups: Map<Char, List<AppEntry>>,
    letter: Char?,
    total: Int,
    rightSide: Boolean,
    label: (AppEntry) -> String,
    iconStyle: (AppEntry) -> String,
    coordinator: GestureCoordinator,
    onLaunch: (AppEntry, android.graphics.Rect?) -> Unit,
    onMenu: (AppEntry, Rect?) -> Unit,
    onClose: () -> Unit,
    /** Avisos pendientes de cada app (los del espacio de ahora). */
    notifCount: (AppEntry) -> Int = { 0 },
    now: Long = System.currentTimeMillis(),
) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    val state = rememberLazyListState()
    val order = LETTERS.filter { groups.containsKey(it) }
    val headerIndex = remember(groups) {
        val map = HashMap<Char, Int>()
        var index = 1
        for (l in order) {
            map[l] = index
            index += 1 + (groups[l]?.size ?: 0)
        }
        map
    }
    LaunchedEffect(letter) {
        val target = letter?.let { headerIndex[it] }
        if (target != null) state.scrollToItem(target)
    }
    // Deslizar hacia abajo estando arriba del todo cierra la lista (como una hoja), además de la × y de «atrás»: en
    // algunos móviles (HyperOS) el gesto de atrás no llega a la pantalla de inicio de otro launcher.
    val density = LocalDensity.current
    val close by rememberUpdatedState(onClose)
    val pullToClose = remember(density) {
        val limit = with(density) { 110.dp.toPx() }
        object : NestedScrollConnection {
            var pulled = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    pulled += available.y
                    if (pulled > limit) {
                        pulled = 0f
                        close()
                    }
                } else if (consumed.y != 0f || available.y < 0f) {
                    pulled = 0f
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                pulled = 0f
                return Velocity.Zero
            }
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .monsoSurface(if (c.wallpaper) c.ink2 else c.ink)
            .clickable(interactionSource = null, indication = null) {}
            .windowInsetsPadding(WindowInsets.systemBars),
    ) {
        // La cabecera, con la ×, siempre a la vista (antes se iba al saltar a una letra).
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = if (rightSide) 18.dp else 52.dp, end = if (rightSide) 52.dp else 18.dp, top = 6.dp, bottom = 2.dp)
                .pointerInput(Unit) {
                    var drag = 0f
                    detectVerticalDragGestures(
                        onDragStart = { drag = 0f },
                        onVerticalDrag = { change, dy ->
                            drag += dy
                            if (drag > 60.dp.toPx()) {
                                change.consume()
                                drag = Float.NEGATIVE_INFINITY
                                close()
                            }
                        },
                    )
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("Todas las apps · $total")
            Spacer(Modifier.weight(1f))
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, c.line, RoundedCornerShape(50))
                    .clickable(onClick = onClose)
                    .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                T("Cerrar", size = 13.sp)
                Spacer(Modifier.width(4.dp))
                Glyph(Glyphs.get("x"), c.paper, 16.dp)
            }
        }
        LazyColumn(
            state = state,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .nestedScroll(pullToClose)
                .padding(start = if (rightSide) 18.dp else 52.dp, end = if (rightSide) 52.dp else 18.dp),
        ) {
            item { Spacer(Modifier.height(1.dp)) }
            for (l in order) {
                stickyHeader(key = "h$l") {
                    Box(Modifier.fillMaxWidth().monsoSurface(if (c.wallpaper) c.ink2 else c.ink).padding(top = 14.dp, bottom = 4.dp, start = 4.dp)) {
                        BasicText(
                            l.toString(),
                            style = TextStyle(
                                color = if (l == letter) c.accent else c.muted,
                                fontSize = 26.sp,
                                fontFamily = t.dot,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                    }
                }
                items(groups[l].orEmpty(), key = { it.key }) { app ->
                    DrawerRow(app, label(app), iconStyle(app), coordinator, onLaunch, onMenu, notifCount(app), now)
                }
            }
            item { Spacer(Modifier.height(48.dp)) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerRow(
    app: AppEntry,
    label: String,
    style: String,
    coordinator: GestureCoordinator,
    onLaunch: (AppEntry, android.graphics.Rect?) -> Unit,
    onMenu: (AppEntry, Rect?) -> Unit,
    notifs: Int,
    now: Long,
) {
    val bounds = remember { BoundsHolder() }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .onGloballyPositioned { bounds.rect = it.boundsInWindow() }
            .combinedClickable(
                onClick = { onLaunch(app, bounds.rect?.toAndroid()) },
                onLongClick = {
                    coordinator.childLongPressed = true
                    onMenu(app, bounds.rect)
                },
            )
            .padding(horizontal = 4.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (style != "none") {
            AppIcon(app, style, 34.dp, label = label)
            Spacer(Modifier.width(12.dp))
        }
        T(label, size = 17.sp, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
        AppTags(app, now)
        if (notifs > 0) {
            Spacer(Modifier.width(8.dp))
            CountBadge(notifs, important = false)
        }
    }
}

/**
 * Lo que se dice junto al nombre en las listas: el perfil («trabajo», «doble» para las apps duales de Xiaomi,
 * «privado») y «nueva» los tres días después de instalarla, para encontrarla sin buscar.
 */
@Composable
fun AppTags(app: AppEntry, now: Long) {
    val c = LocalMonso.current
    app.profileLabel?.let {
        Spacer(Modifier.width(6.dp))
        T(it, size = 11.sp, color = c.muted, maxLines = 1)
    }
    if (app.isNew(now)) {
        Spacer(Modifier.width(6.dp))
        T("nueva", size = 11.sp, color = c.accent, weight = FontWeight.SemiBold, maxLines = 1)
    }
}

fun Rect.toAndroid(): android.graphics.Rect = android.graphics.Rect(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())

/** Franja del borde que se mantiene fija mientras la lista se desplaza. */
fun Modifier.alphabetArea(rightSide: Boolean, topPx: Float, bottomPadding: androidx.compose.ui.unit.Dp, density: androidx.compose.ui.unit.Density): Modifier {
    val top = with(density) { topPx.toDp() }
    return this
        .padding(top = top, bottom = bottomPadding)
        .fillMaxHeight()
        .padding(start = if (rightSide) 0.dp else 6.dp, end = if (rightSide) 6.dp else 0.dp)
}
