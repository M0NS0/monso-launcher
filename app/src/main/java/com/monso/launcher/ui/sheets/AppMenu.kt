package com.monso.launcher.ui.sheets

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monso.launcher.data.apps.AppEntry
import com.monso.launcher.data.config.LauncherConfig
import com.monso.launcher.ui.LauncherViewModel
import com.monso.launcher.ui.LocalHost
import com.monso.launcher.ui.ShortcutUi
import com.monso.launcher.ui.WidgetChoice
import com.monso.launcher.ui.home.AppIcon
import com.monso.launcher.ui.theme.Glyph
import com.monso.launcher.ui.theme.GlyphButton
import com.monso.launcher.ui.theme.Glyphs
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.LocalMonsoType
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.T
import kotlin.math.roundToInt

/** Menú al mantener pulsada una app: sus accesos directos y opciones. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppMenu(
    app: AppEntry,
    anchor: Rect?,
    vm: LauncherViewModel,
    cfg: LauncherConfig,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    /** En los navegadores: añadir una web al inicio sin pasar por su menú. */
    onAddWeb: (() -> Unit)? = null,
) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    val density = LocalDensity.current
    var mode by remember(app.key) { mutableStateOf("main") }
    var shortcuts by remember(app.key) { mutableStateOf<List<ShortcutUi>>(emptyList()) }
    var name by remember(app.key) { mutableStateOf(cfg.renamed[app.key] ?: app.label) }
    var widgetChoices by remember(app.key) { mutableStateOf<List<WidgetChoice>>(emptyList()) }
    val host = LocalHost.current
    LaunchedEffect(app.key) { shortcuts = vm.shortcutsFor(app) }
    val currentStyle = cfg.iconOverrides[app.key]
    val shownStyle = currentStyle ?: cfg.look.icons

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = null, indication = null, onClick = onDismiss),
    ) {
        val maxW = constraints.maxWidth
        val maxH = constraints.maxHeight
        var cardH by remember { mutableIntStateOf(0) }
        val cardWidth = with(density) { minOf(300.dp.roundToPx(), maxW - 24.dp.roundToPx()) }
        val margin = with(density) { 12.dp.toPx() }
        val top = if (anchor == null) {
            maxH / 3f
        } else if (anchor.bottom + cardH + margin * 2 > maxH) {
            (anchor.top - cardH - margin).coerceAtLeast(margin * 3)
        } else {
            anchor.bottom + margin / 2
        }
        val left = ((anchor?.left ?: margin)).coerceIn(margin, (maxW - cardWidth - margin).coerceAtLeast(margin))
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier
                .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                .width(with(density) { cardWidth.toDp() })
                .onSizeChanged { cardH = it.height }
                .clip(shape)
                .background(c.ink2)
                .border(1.dp, c.line, shape)
                .clickable(interactionSource = null, indication = null) {}
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
                AppIcon(app, if (shownStyle == "none") "mono" else shownStyle, 36.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    T(cfg.renamed[app.key] ?: app.label, size = 16.sp, weight = FontWeight.SemiBold, maxLines = 1)
                    if (app.isWork) T("Perfil de trabajo", size = 12.sp, color = c.muted)
                }
            }
            when (mode) {
                "rename" -> {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    val field = RoundedCornerShape(12.dp)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(field)
                            .border(1.dp, c.accent, field)
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                    ) {
                        BasicTextField(
                            value = name,
                            onValueChange = { name = it.take(30) },
                            singleLine = true,
                            textStyle = TextStyle(color = c.paper, fontSize = 16.sp, fontFamily = t.ui),
                            cursorBrush = SolidColor(c.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                vm.rename(app, name)
                                mode = "main"
                            }),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                        Pill("Original") {
                            vm.rename(app, "")
                            name = app.label
                            mode = "main"
                        }
                        Spacer(Modifier.width(6.dp))
                        Pill("Guardar", selected = true) {
                            vm.rename(app, name)
                            mode = "main"
                        }
                    }
                }
                "widget" -> {
                    Label("Widgets de ${cfg.renamed[app.key] ?: app.label}")
                    Spacer(Modifier.height(8.dp))
                    widgetChoices.forEach { choice ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    host?.addWidget(choice.info)
                                    onDismiss()
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val preview = choice.preview
                            if (preview != null) {
                                Image(preview, contentDescription = null, modifier = Modifier.size(width = 64.dp, height = 44.dp))
                            } else {
                                Glyph(Glyphs.get("layers"), c.accent, 20.dp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                T(choice.label, size = 15.sp, maxLines = 2)
                                T(choice.size, size = 12.sp, color = c.muted, maxLines = 1)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                        Pill("Volver") { mode = "main" }
                    }
                }
                "limit" -> {
                    val current = cfg.limits[app.packageName]
                    Label("Límite diario")
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "Sin límite", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "1 h", 90 to "1 h 30", 120 to "2 h").forEach { (minutes, text) ->
                            Pill(text, selected = (current ?: 0) == minutes) { vm.setLimit(app.packageName, minutes) }
                        }
                    }
                    T(
                        "Al pasarlo, Monso te avisa encima de la app. Necesita el servicio de accesibilidad (Personalizar › Monso).",
                        size = 12.sp,
                        color = c.muted,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                        Pill("Listo", selected = true) { mode = "main" }
                    }
                }
                "icon" -> {
                    Label("Icono de esta app")
                    Spacer(Modifier.height(8.dp))
                    val options = listOf(null to "Como el resto", "mono" to "Monocromo", "original" to "Original", "letter" to "Letra", "dot" to "Punto")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        options.forEach { (value, text) ->
                            Pill(text, selected = currentStyle == value) { vm.setIconOverride(app, value) }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                        Pill("Listo", selected = true) { mode = "main" }
                    }
                }
                else -> {
                    if (shortcuts.isNotEmpty()) {
                        Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                            shortcuts.forEach { s ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            vm.startShortcut(s)
                                            onDismiss()
                                        }
                                        .padding(horizontal = 6.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val icon = s.icon
                                    if (icon != null) {
                                        Image(icon, contentDescription = null, modifier = Modifier.size(22.dp).clip(CircleShape))
                                    } else {
                                        Glyph(Glyphs.get("chevron"), c.accent, 16.dp)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    T(s.label, size = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                    if (s.info.isPinned) {
                                        GlyphButton("x", "Quitar acceso", size = 30.dp) {
                                            if (vm.unpinShortcut(s)) shortcuts = shortcuts.filter { it.info.id != s.info.id }
                                        }
                                    }
                                }
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                        Spacer(Modifier.height(8.dp))
                    }
                    if (onAddWeb != null) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onAddWeb)
                                .padding(horizontal = 6.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Glyph(Glyphs.get("globe"), c.accent, 20.dp)
                            Spacer(Modifier.width(10.dp))
                            T("Añadir una web al inicio", size = 15.sp, color = c.accent, maxLines = 1, modifier = Modifier.weight(1f))
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                        Spacer(Modifier.height(8.dp))
                    }
                    val actions = listOf(
                        Triple("edit", "Renombrar") { mode = "rename" },
                        Triple("photo", "Icono") { mode = "icon" },
                        Triple(if (isFavorite) "minus" else "plus", if (isFavorite) "Quitar" else "Favorita") {
                            vm.toggleFavorite(app)
                            onDismiss()
                        },
                        Triple("eyeoff", "Ocultar") {
                            vm.hide(app)
                            vm.toast("${cfg.renamed[app.key] ?: app.label} está oculta. Puedes mostrarla en Personalizar.")
                            onDismiss()
                        },
                        Triple("layers", "Widget") {
                            val list = vm.widgetChoices(app)
                            when {
                                list.isEmpty() -> vm.toast("Esta app no tiene widgets")
                                list.size == 1 -> {
                                    host?.addWidget(list.first().info)
                                    onDismiss()
                                }
                                else -> {
                                    widgetChoices = list
                                    mode = "widget"
                                }
                            }
                        },
                        Triple("timer", if (cfg.limits[app.packageName] != null) "${cfg.limits[app.packageName]} min" else "Límite") { mode = "limit" },
                        Triple("info", "Info") {
                            vm.openAppInfo(app)
                            onDismiss()
                        },
                        Triple("trash", "Desinstalar") {
                            vm.uninstall(app)
                            onDismiss()
                        },
                    )
                    actions.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { (glyph, text, action) ->
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(onClick = action)
                                        .padding(vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Glyph(Glyphs.get(glyph), c.paper, 20.dp)
                                    Spacer(Modifier.height(5.dp))
                                    T(text, size = 12.sp, color = c.muted, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
