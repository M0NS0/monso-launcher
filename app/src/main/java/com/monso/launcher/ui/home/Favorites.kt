package com.monso.launcher.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.LaunchedEffect
import com.monso.launcher.data.apps.AppEntry
import com.monso.launcher.data.notifications.NotifItem
import com.monso.launcher.ui.theme.Glyph
import com.monso.launcher.ui.theme.Glyphs
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.LocalMonsoType
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.T

/** Guarda unos límites sin provocar recomposiciones. */
class BoundsHolder {
    var rect: Rect? = null
}

/** Coloca filas mientras quepan; las que no caben no se dibujan (siguen en el abecedario). */
@Composable
fun FitColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val placed = ArrayList<Pair<androidx.compose.ui.layout.Placeable, Int>>()
        var y = 0
        for (m in measurables) {
            val p = m.measure(loose)
            if (constraints.hasBoundedHeight && y + p.height > constraints.maxHeight) break
            placed += p to y
            y += p.height
        }
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else y
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else placed.maxOfOrNull { it.first.width } ?: 0
        layout(width, height) {
            for ((p, top) in placed) p.place(0, top)
        }
    }
}

fun minutesAgo(time: Long, now: Long): String {
    val m = ((now - time) / 60_000L).coerceAtLeast(0)
    return when {
        m < 1 -> "ahora"
        m < 60 -> "$m min"
        m < 24 * 60 -> "${m / 60} h"
        else -> "${m / (24 * 60)} d"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FavoriteRow(
    app: AppEntry,
    label: String,
    iconStyle: String,
    rowHeight: Dp,
    notifs: List<NotifItem>,
    now: Long,
    expanded: Boolean,
    coordinator: GestureCoordinator,
    onToggleNotif: (String?) -> Unit,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onMenu: (AppEntry, Rect?) -> Unit,
    onReply: (NotifItem, String) -> Boolean,
    onDismiss: (NotifItem) -> Unit,
    onOpenNotif: (NotifItem) -> Unit,
) {
    val c = LocalMonso.current
    val bounds = remember { BoundsHolder() }
    val top = notifs.firstOrNull { it.important }
    val iconSize = 36.dp
    val indent = if (iconStyle == "none") 0.dp else iconSize + 14.dp
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = rowHeight)
                .clip(RoundedCornerShape(14.dp))
                .onGloballyPositioned { bounds.rect = it.boundsInWindow() }
                .combinedClickable(
                    onClick = { onLaunch(app, bounds.rect) },
                    onLongClick = {
                        coordinator.childLongPressed = true
                        onMenu(app, bounds.rect)
                    },
                )
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (iconStyle != "none") {
                AppIcon(app, iconStyle, iconSize)
                Spacer(Modifier.width(14.dp))
            }
            T(label, size = 19.sp, weight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
            if (app.isWork) {
                Spacer(Modifier.width(6.dp))
                Glyph(Glyphs.get("briefcase"), c.muted, 14.dp)
            }
            if (notifs.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                CountBadge(notifs.size, important = top != null)
            }
        }
        if (top != null) {
            NotificationLine(
                item = top,
                now = now,
                indent = indent,
                expanded = expanded,
                onToggle = { onToggleNotif(if (expanded) null else top.key) },
                onReply = { text -> onReply(top, text) },
                onDismiss = { onDismiss(top) },
                onOpen = { onOpenNotif(top) },
            )
        }
    }
}

@Composable
fun CountBadge(count: Int, important: Boolean) {
    val c = LocalMonso.current
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .heightIn(min = 20.dp)
            .widthIn(min = 20.dp)
            .clip(shape)
            .border(1.dp, if (important) c.accent else c.line, shape)
            .padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        T(if (count > 99) "99+" else count.toString(), size = 11.sp, weight = FontWeight.Bold, color = if (important) c.accent else c.muted, scale = false)
    }
}

@Composable
private fun NotificationLine(
    item: NotifItem,
    now: Long,
    indent: Dp,
    expanded: Boolean,
    onToggle: () -> Unit,
    onReply: (String) -> Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    var replying by remember(item.key) { mutableStateOf(false) }
    var text by remember(item.key) { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(start = indent, bottom = 6.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.Top,
        ) {
            T(item.title, size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.widthIn(max = 140.dp))
            Spacer(Modifier.width(6.dp))
            T(item.text, size = 14.sp, color = c.muted, maxLines = if (expanded) 4 else 1, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            T(minutesAgo(item.time, now), size = 12.sp, color = c.muted, maxLines = 1)
        }
        if (expanded) {
            if (replying) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                val shape = RoundedCornerShape(50)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(shape)
                            .border(1.dp, c.accent, shape)
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        if (text.isEmpty()) T("Responder a ${item.title}…", size = 14.sp, color = c.muted, maxLines = 1)
                        BasicTextField(
                            value = text,
                            onValueChange = { text = it },
                            singleLine = true,
                            textStyle = TextStyle(color = c.paper, fontSize = 14.sp, fontFamily = t.ui),
                            cursorBrush = SolidColor(c.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                if (text.isNotBlank() && onReply(text.trim())) {
                                    text = ""
                                    replying = false
                                }
                            }),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Pill("Enviar", selected = true) {
                        if (text.isNotBlank() && onReply(text.trim())) {
                            text = ""
                            replying = false
                        }
                    }
                }
            } else {
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.reply != null) Pill("Responder", accent = true, glyph = "reply") { replying = true }
                    Pill("Descartar", onClick = onDismiss)
                    Pill("Abrir", onClick = onOpen)
                }
            }
        }
    }
}
