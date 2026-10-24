package com.monso.launcher.ui.sheets

import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monso.launcher.BuildConfig
import com.monso.launcher.data.apps.AppEntry
import com.monso.launcher.data.config.LauncherConfig
import com.monso.launcher.search.LocalSearch
import com.monso.launcher.system.SystemActions
import com.monso.launcher.ui.LauncherViewModel
import com.monso.launcher.ui.LocalHost
import com.monso.launcher.ui.home.AppIcon
import com.monso.launcher.ui.theme.Choice
import com.monso.launcher.ui.theme.Glyph
import com.monso.launcher.ui.theme.GlyphButton
import com.monso.launcher.ui.theme.Glyphs
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.LocalMonsoType
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.Section
import com.monso.launcher.ui.theme.T
import com.monso.launcher.ui.theme.ToggleRow

private val TABS = listOf(
    "aspecto" to "Aspecto",
    "inicio" to "Inicio",
    "monso" to "Monso",
    "bienestar" to "Bienestar",
    "gestos" to "Gestos",
    "espacios" to "Espacios",
    "apps" to "Apps",
    "permisos" to "Permisos",
)

private val ACCENTS = listOf(
    0xFFE9C857 to "Amarillo POCO",
    0xFFFFD21F to "Amarillo vivo",
    0xFFF2A93B to "Ámbar",
    0xFFD7E36A to "Lima",
    0xFFE6DCC6 to "Hueso",
    0xFFF08F6E to "Coral",
    0xFF8FCFB0 to "Menta",
    0xFF94C2F0 to "Cielo",
)

/** Qué está eligiendo el selector de apps. */
private sealed interface PickerMode {
    data class Favorites(val spaceIndex: Int) : PickerMode
    data class Gesture(val side: String) : PickerMode
    data object Limit : PickerMode
    data object Protected : PickerMode
}

@Composable
fun CustomizeSheet(vm: LauncherViewModel, cfg: LauncherConfig, apps: List<AppEntry>, onDismiss: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf("aspecto") }
    var picker by remember { mutableStateOf<PickerMode?>(null) }

    SheetScaffold(onDismiss = onDismiss) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            T("Personalizar", size = 18.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            GlyphButton("x", "Cerrar", onClick = onDismiss)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TABS.forEach { (id, name) -> Pill(name, selected = tab == id) { tab = id } }
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            when (tab) {
                "aspecto" -> LookTab(vm, cfg)
                "inicio" -> HomeTab(vm, cfg)
                "monso" -> MonsoTab(vm, cfg, apps) { picker = PickerMode.Protected }
                "bienestar" -> WellbeingTab(vm, cfg, apps) { picker = PickerMode.Limit }
                "gestos" -> GesturesTab(vm, cfg, apps) { side -> picker = PickerMode.Gesture(side) }
                "espacios" -> SpacesTab(vm, cfg, apps) { index -> picker = PickerMode.Favorites(index) }
                "apps" -> AppsTab(vm, cfg, apps)
                else -> PermissionsTab(vm, cfg)
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    when (val mode = picker) {
        is PickerMode.Favorites -> {
            val space = cfg.spaces.getOrNull(mode.spaceIndex)
            AppPicker(
                title = "Favoritas de ${space?.name ?: "este espacio"}",
                apps = apps.filter { it.key !in cfg.hidden },
                label = { cfg.renamed[it.key] ?: it.label },
                iconStyle = { cfg.iconOverrides[it.key] ?: cfg.look.icons },
                selected = space?.favorites.orEmpty().toSet(),
                multiple = true,
                onToggle = { app ->
                    val current = cfg.spaces.getOrNull(mode.spaceIndex)?.favorites.orEmpty()
                    vm.setFavorites(mode.spaceIndex, if (app.key in current) current - app.key else current + app.key)
                },
                onDismiss = { picker = null },
            )
        }
        is PickerMode.Gesture -> {
            val current = if (mode.side == "left") cfg.gestures.swipeLeft else cfg.gestures.swipeRight
            AppPicker(
                title = if (mode.side == "left") "Al deslizar a la izquierda" else "Al deslizar a la derecha",
                apps = apps.filter { it.key !in cfg.hidden },
                label = { cfg.renamed[it.key] ?: it.label },
                iconStyle = { cfg.iconOverrides[it.key] ?: cfg.look.icons },
                selected = setOf(current.removePrefix("app:")),
                multiple = false,
                onToggle = { app ->
                    vm.update { c ->
                        val g = if (mode.side == "left") c.gestures.copy(swipeLeft = "app:${app.key}") else c.gestures.copy(swipeRight = "app:${app.key}")
                        c.copy(gestures = g)
                    }
                    picker = null
                },
                onDismiss = { picker = null },
            )
        }
        PickerMode.Limit -> AppPicker(
            title = "Límite diario para…",
            apps = apps.filter { it.key !in cfg.hidden && !it.isWork },
            label = { cfg.renamed[it.key] ?: it.label },
            iconStyle = { cfg.iconOverrides[it.key] ?: cfg.look.icons },
            selected = apps.filter { it.packageName in cfg.limits }.map { it.key }.toSet(),
            multiple = false,
            onToggle = { app ->
                if (app.packageName !in cfg.limits) vm.setLimit(app.packageName, 30)
                picker = null
            },
            onDismiss = { picker = null },
        )
        PickerMode.Protected -> AppPicker(
            title = "Apps protegidas",
            apps = apps.filter { it.key !in cfg.hidden && !it.isWork },
            label = { cfg.renamed[it.key] ?: it.label },
            iconStyle = { cfg.iconOverrides[it.key] ?: cfg.look.icons },
            selected = apps.filter { it.packageName in cfg.ai.protectedApps }.map { it.key }.toSet(),
            multiple = true,
            onToggle = { app -> vm.toggleProtected(app.packageName) },
            onDismiss = { picker = null },
        )
        null -> Unit
    }
}

// ---------------------------------------------------------------- Aspecto

@Composable
private fun LookTab(vm: LauncherViewModel, cfg: LauncherConfig) {
    val look = cfg.look
    fun set(transform: (com.monso.launcher.data.config.LookConfig) -> com.monso.launcher.data.config.LookConfig) =
        vm.update { it.copy(look = transform(it.look)) }

    Section("Fondo") {
        Choice(
            listOf(
                "warm" to "Negro cálido",
                "amoled" to "Negro puro",
                "graphite" to "Grafito",
                "leather" to "Cuero amarillo",
                "wallpaper" to "Mi fondo de pantalla",
            ),
            look.background,
        ) { v -> set { it.copy(background = v) } }
    }
    Section("Color de acento") {
        AccentPicker(look.accent) { v -> set { it.copy(accent = v) } }
        T(
            ACCENTS.firstOrNull { it.first == look.accent }?.second ?: "Personalizado",
            size = 12.sp,
            color = LocalMonso.current.muted,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    Section("Tipografía") {
        Choice(
            listOf("hanken" to "Hanken", "figtree" to "Figtree", "atkinson" to "Atkinson (muy legible)", "sora" to "Sora", "system" to "La del sistema"),
            look.font,
        ) { v -> set { it.copy(font = v) } }
    }
    Section("Reloj") {
        Choice(
            listOf("condensed" to "Condensado", "bold" to "Grueso", "geo" to "Geométrico", "matrix" to "Matricial", "stacked" to "Apilado"),
            look.clock,
        ) { v -> set { it.copy(clock = v) } }
    }
    Section("Iconos") {
        Choice(
            listOf("mono" to "Monocromo", "original" to "Original", "dot" to "Punto de color", "letter" to "Letra", "none" to "Sin icono"),
            look.icons,
        ) { v ->
            set { it.copy(icons = v) }
            vm.iconsChanged()
        }
        T(
            "Monocromo usa el icono temático de cada app y deja la pantalla más tranquila.",
            size = 12.sp,
            color = LocalMonso.current.muted,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    Section("Pack de iconos") {
        val packs = remember { vm.iconPacks() }
        if (packs.isEmpty()) {
            T(
                "No tienes ningún pack instalado. Instala uno compatible con Nova o ADW (hay muchos gratis en Play Store) y aparecerá aquí.",
                size = 13.sp,
                color = LocalMonso.current.muted,
            )
        } else {
            Choice(listOf("" to "Ninguno") + packs.map { it.packageName to it.label }, look.iconPack) { v ->
                set { it.copy(iconPack = v, icons = if (v.isNotBlank()) "original" else it.icons) }
                vm.iconsChanged()
            }
            T(
                "El pack se usa con el estilo de iconos «Original». Las apps que no tenga se ven con su icono de siempre.",
                size = 12.sp,
                color = LocalMonso.current.muted,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    Section("Tamaño del texto") {
        Choice(listOf(0.9f to "Pequeño", 1f to "Normal", 1.1f to "Grande", 1.2f to "Muy grande"), look.textScale) { v -> set { it.copy(textScale = v) } }
    }
    Section("Espacio entre apps") {
        Choice(listOf("compact" to "Compacto", "normal" to "Normal", "airy" to "Amplio"), look.density) { v -> set { it.copy(density = v) } }
    }
    Section("Abecedario") {
        Choice(listOf("right" to "A la derecha", "left" to "A la izquierda"), look.alphabetSide) { v -> set { it.copy(alphabetSide = v) } }
    }
    Section("Sensaciones") {
        ToggleRow("Vibración", look.haptics, "Un toque suave en el abecedario y los gestos") { v -> set { it.copy(haptics = v) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentPicker(selected: Long, onSelect: (Long) -> Unit) {
    val c = LocalMonso.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ACCENTS.forEach { (value, name) ->
            val isOn = value == selected
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .border(2.dp, if (isOn) c.paper else Color.Transparent, CircleShape)
                    .clickable { onSelect(value) }
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(Color(value)),
                contentAlignment = Alignment.Center,
            ) {
                if (isOn) Glyph(Glyphs.get("check"), Color(0xFF171300), 16.dp)
            }
        }
    }
}

// ---------------------------------------------------------------- Inicio

@Composable
private fun HomeTab(vm: LauncherViewModel, cfg: LauncherConfig) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    val context = LocalContext.current
    val host = LocalHost.current
    val home = cfg.home
    fun set(transform: (com.monso.launcher.data.config.HomeConfig) -> com.monso.launcher.data.config.HomeConfig) =
        vm.update { it.copy(home = transform(it.home)) }

    Section("Qué ver en el inicio") {
        ToggleRow("Próximo evento de la agenda", home.showEvent) { v -> set { it.copy(showEvent = v) } }
        ToggleRow("El tiempo", home.showWeather) { v -> set { it.copy(showWeather = v) } }
        ToggleRow("Música que suena", home.showMusic, "Con controles, solo mientras hay algo sonando") { v -> set { it.copy(showMusic = v) } }
        ToggleRow("Objetivos del día", home.showGoals) { v -> set { it.copy(showGoals = v) } }
        ToggleRow("Resumen de avisos", home.showSummary) { v -> set { it.copy(showSummary = v) } }
        ToggleRow("Sugerencias de apps", home.showSuggestions, "Las que sueles abrir a esta hora") { v -> set { it.copy(showSuggestions = v) } }
        ToggleRow("Reloj de 24 horas", home.clock24h) { v -> set { it.copy(clock24h = v) } }
    }
    Section("Favoritas por espacio") {
        Choice((4..10).map { it to it.toString() }, home.favoritesCount) { v -> set { it.copy(favoritesCount = v) } }
        T(
            "Menos favoritas, menos tentaciones. El resto sigue en el abecedario.",
            size = 12.sp,
            color = c.muted,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    Section("El tiempo") {
        Choice(listOf("location" to "Mi ubicación", "city" to "Una ciudad", "off" to "No mostrar"), cfg.weather.mode) { v -> vm.setWeatherMode(v) }
        if (cfg.weather.mode == "location" && !granted(context, Manifest.permission.ACCESS_COARSE_LOCATION)) {
            Row(Modifier.padding(top = 10.dp)) {
                Pill("Permitir ubicación aproximada", accent = true, glyph = "pin") {
                    host?.askPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            }
        }
        if (cfg.weather.mode == "city") {
            var city by remember { mutableStateOf(cfg.weather.city) }
            val shape = RoundedCornerShape(50)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(shape)
                        .border(1.dp, c.line, shape)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    if (city.isEmpty()) T("Madrid, Valencia…", size = 15.sp, color = c.muted, maxLines = 1)
                    BasicTextField(
                        value = city,
                        onValueChange = { city = it.take(40) },
                        singleLine = true,
                        textStyle = TextStyle(color = c.paper, fontSize = 15.sp, fontFamily = t.ui),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { if (city.isNotBlank()) vm.setWeatherCity(city) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Pill("Buscar", selected = true) { if (city.isNotBlank()) vm.setWeatherCity(city) }
            }
            if (cfg.weather.city.isNotBlank()) {
                T("Ahora: ${cfg.weather.city}", size = 12.sp, color = c.muted, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- Gestos

@Composable
private fun GesturesTab(vm: LauncherViewModel, cfg: LauncherConfig, apps: List<AppEntry>, onPickApp: (String) -> Unit) {
    val c = LocalMonso.current
    val g = cfg.gestures
    Section("Deslizar hacia arriba") {
        GestureLine("up", "Abre Monso: buscar apps, contactos, ajustes y cálculos")
    }
    Section("Deslizar hacia abajo") {
        Choice(listOf("shade" to "Notificaciones", "monso" to "Monso", "none" to "Nada"), g.swipeDown) { v ->
            vm.update { it.copy(gestures = it.gestures.copy(swipeDown = v)) }
        }
    }
    for (side in listOf("left", "right")) {
        val value = if (side == "left") g.swipeLeft else g.swipeRight
        val appName = if (value.startsWith("app:")) {
            apps.firstOrNull { it.key == value.removePrefix("app:") }?.let { cfg.renamed[it.key] ?: it.label }
        } else {
            null
        }
        Section(if (side == "left") "Deslizar a la izquierda" else "Deslizar a la derecha") {
            val options = listOf(
                "camera" to "Cámara",
                "dialer" to "Teléfono",
                "monso" to "Monso",
                "none" to "Nada",
                "app" to (appName ?: "Otra app…"),
            )
            Choice(options, if (value.startsWith("app:")) "app" else value) { v ->
                if (v == "app") {
                    onPickApp(side)
                } else {
                    vm.update { it.copy(gestures = if (side == "left") it.gestures.copy(swipeLeft = v) else it.gestures.copy(swipeRight = v)) }
                }
            }
        }
    }
    Section("Doble toque en un hueco") {
        Choice(listOf("none" to "Nada", "lock" to "Bloquear pantalla", "monso" to "Monso"), g.doubleTap) { v ->
            vm.update { it.copy(gestures = it.gestures.copy(doubleTap = v)) }
        }
        if (g.doubleTap == "lock") {
            T(
                "Bloquea como el botón de encendido (y se desbloquea con la huella). Necesita el servicio de accesibilidad.",
                size = 12.sp,
                color = c.muted,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    Section("Siempre disponibles") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GestureLine("two", "Dos dedos a los lados: cambiar de espacio")
            GestureLine("edge", "Abecedario del borde: desliza y suelta sobre una app")
            GestureLine("hold", "Mantener pulsado en un hueco: personalizar")
            GestureLine("home", "Botón de inicio: cierra lo abierto y vuelve arriba")
        }
        T(
            "En HyperOS, los gestos del sistema (volver, recientes) pueden necesitar la navegación con botones mientras uses un launcher que no es el de Xiaomi.",
            size = 12.sp,
            color = c.muted,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun GestureLine(glyph: String, text: String) {
    val c = LocalMonso.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(CircleShape).border(1.dp, c.line, CircleShape), contentAlignment = Alignment.Center) {
            Glyph(Glyphs.get(glyph), c.accent, 16.dp)
        }
        Spacer(Modifier.width(12.dp))
        T(text, size = 14.sp, color = c.paper)
    }
}

// ---------------------------------------------------------------- Espacios

@Composable
private fun SpacesTab(vm: LauncherViewModel, cfg: LauncherConfig, apps: List<AppEntry>, onPick: (Int) -> Unit) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    val byKey = remember(apps) { apps.associateBy { it.key } }
    T(
        "Cada espacio tiene sus favoritas y sus avisos, como los escritorios de Windows. Cambia de espacio deslizando con dos dedos o tocando su nombre arriba.",
        size = 13.sp,
        color = c.muted,
        modifier = Modifier.padding(top = 12.dp),
    )
    cfg.spaces.forEachIndexed { index, space ->
        Section(if (index == cfg.activeSpace) "${space.name} · activo" else space.name) {
            var name by remember(space.id) { mutableStateOf(space.name) }
            val shape = RoundedCornerShape(50)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(shape)
                        .border(1.dp, c.line, shape)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    BasicTextField(
                        value = name,
                        onValueChange = { name = it.take(20) },
                        singleLine = true,
                        textStyle = TextStyle(color = c.paper, fontSize = 15.sp, fontFamily = t.ui),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { vm.renameSpace(index, name) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (name != space.name && name.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Pill("Guardar", selected = true) { vm.renameSpace(index, name) }
                }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val mode = when (space.notifications) {
                    "own" -> "Avisos: solo de sus apps"
                    "none" -> "Avisos: ninguno"
                    else -> "Avisos: todos"
                }
                Pill(mode, glyph = "spark") { vm.cycleSpaceNotifications(index) }
                if (index != cfg.activeSpace) Pill("Ir a este espacio") { vm.setSpace(index) }
            }
            if (space.focus) {
                T(
                    "Al entrar, Monso pausa los avisos durante una hora y oculta las sugerencias.",
                    size = 12.sp,
                    color = c.muted,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            val favorites = space.favorites.mapNotNull { byKey[it] }
            favorites.forEachIndexed { i, app ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(app, cfg.iconOverrides[app.key] ?: cfg.look.icons.let { if (it == "none") "mono" else it }, 28.dp)
                    Spacer(Modifier.width(10.dp))
                    T(cfg.renamed[app.key] ?: app.label, size = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    if (i > 0) GlyphButton("up", "Subir", size = 34.dp) { vm.moveFavorite(index, app.key, -1) }
                    if (i < favorites.lastIndex) GlyphButton("down", "Bajar", size = 34.dp) { vm.moveFavorite(index, app.key, 1) }
                    GlyphButton("x", "Quitar", size = 34.dp) { vm.removeFavorite(index, app.key) }
                }
            }
            if (favorites.size > cfg.home.favoritesCount) {
                T(
                    "Solo se ven las ${cfg.home.favoritesCount} primeras. Puedes cambiarlo en Inicio.",
                    size = 12.sp,
                    color = c.muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Row(Modifier.padding(top = 8.dp)) {
                Pill(if (favorites.isEmpty()) "Elegir favoritas" else "Añadir o quitar", accent = true, glyph = "plus") { onPick(index) }
            }
        }
    }
}

// ---------------------------------------------------------------- Apps

@Composable
private fun AppsTab(vm: LauncherViewModel, cfg: LauncherConfig, apps: List<AppEntry>) {
    val c = LocalMonso.current
    val byKey = remember(apps) { apps.associateBy { it.key } }
    Section("Apps ocultas") {
        val hidden = cfg.hidden.mapNotNull { byKey[it] }
        if (hidden.isEmpty()) {
            T("Ninguna. Mantén pulsada una app y elige «Ocultar» para quitarla de las listas y del buscador.", size = 14.sp, color = c.muted)
        } else {
            hidden.forEach { app ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(app, "mono", 28.dp)
                    Spacer(Modifier.width(10.dp))
                    T(cfg.renamed[app.key] ?: app.label, size = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    Pill("Mostrar") { vm.unhide(app.key) }
                }
            }
        }
    }
    Section("Nombres cambiados") {
        val renamed = cfg.renamed.keys.mapNotNull { byKey[it] }
        if (renamed.isEmpty()) {
            T("Mantén pulsada una app y elige «Renombrar» para ponerle el nombre que quieras.", size = 14.sp, color = c.muted)
        } else {
            renamed.forEach { app ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        T(cfg.renamed[app.key].orEmpty(), size = 15.sp, maxLines = 1)
                        T(app.label, size = 12.sp, color = c.muted, maxLines = 1)
                    }
                    Pill("Original") { vm.rename(app, "") }
                }
            }
        }
    }
    Section("Instaladas") {
        T("${apps.size} apps en total, ${apps.count { it.isWork }} del perfil de trabajo.", size = 14.sp, color = c.muted)
    }
}

// ---------------------------------------------------------------- Permisos

@Composable
private fun PermissionsTab(vm: LauncherViewModel, cfg: LauncherConfig) {
    val c = LocalMonso.current
    val context = LocalContext.current
    val host = LocalHost.current
    val tick by vm.permissionTick.collectAsStateWithLifecycle()
    val isHome = remember(tick) { SystemActions.isDefaultLauncher(context) }
    val notifications = remember(tick) { SystemActions.notificationAccess(context) }
    val calendar = remember(tick) { granted(context, Manifest.permission.READ_CALENDAR) }
    val contacts = remember(tick) { granted(context, Manifest.permission.READ_CONTACTS) }
    val location = remember(tick) { granted(context, Manifest.permission.ACCESS_COARSE_LOCATION) }

    Section("Permisos") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PermissionRow("Pantalla de inicio", "Que el botón de inicio abra Monso", isHome) { host?.requestHomeRole() }
            PermissionRow("Notificaciones", "Avisos bajo cada app y resumen", notifications) { SystemActions.openNotificationAccess(context) }
            PermissionRow("Calendario", "Tu próximo evento en la cabecera", calendar) {
                host?.askPermissions(arrayOf(Manifest.permission.READ_CALENDAR))
            }
            PermissionRow("Contactos", "Buscar, llamar y escribir desde Monso", contacts) {
                host?.askPermissions(arrayOf(Manifest.permission.READ_CONTACTS))
            }
            PermissionRow("Ubicación aproximada", "El tiempo de tu zona", location) {
                host?.askPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }
        T(
            "Si Android no te deja activar las notificaciones porque es un «ajuste restringido», abre la información de Monso, toca ⋮ y «Permitir ajustes restringidos».",
            size = 12.sp,
            color = c.muted,
            modifier = Modifier.padding(top = 10.dp),
        )
        Row(Modifier.padding(top = 8.dp)) {
            Pill("Información de Monso", glyph = "info") { SystemActions.openAppDetails(context) }
        }
    }
    Section("Privacidad") {
        T(
            "Monso no tiene anuncios ni analítica. Tus apps, avisos y ajustes se quedan en el móvil. Se conecta a internet para pedir el tiempo a Open-Meteo y, si activas la IA, para hablar con Claude o Gemini usando tu clave. Las apps protegidas nunca se envían.",
            size = 14.sp,
            color = c.muted,
        )
    }
    Section("Copia de seguridad") {
        T(
            "Guarda tu configuración (espacios, favoritas, aspecto, límites…) en un archivo para restaurarla después. Las claves de la IA no se incluyen.",
            size = 13.sp,
            color = c.muted,
        )
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("Guardar copia", glyph = "down") { host?.exportConfig() }
            Pill("Restaurar", glyph = "up") { host?.importConfig() }
        }
    }
    Section("Monso") {
        T("Versión ${BuildConfig.VERSION_NAME}", size = 14.sp)
        T("Letras: Hanken Grotesk, Sofia Sans, Figtree, Atkinson Hyperlegible, Sora y Doto, con licencia SIL Open Font.", size = 12.sp, color = c.muted, modifier = Modifier.padding(top = 4.dp))
        Row(Modifier.padding(top = 10.dp)) {
            Pill("Volver a ver la bienvenida") { vm.update { it.copy(onboardingDone = false) } }
        }
    }
}

@Composable
private fun PermissionRow(title: String, subtitle: String, done: Boolean, onEnable: () -> Unit) {
    val c = LocalMonso.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(title, size = 15.sp)
            T(subtitle, size = 12.sp, color = c.muted)
        }
        if (done) Label("Activo", color = c.accent) else Pill("Activar", accent = true, onClick = onEnable)
    }
}

// ---------------------------------------------------------------- Selector de apps

@Composable
private fun AppPicker(
    title: String,
    apps: List<AppEntry>,
    label: (AppEntry) -> String,
    iconStyle: (AppEntry) -> String,
    selected: Set<String>,
    multiple: Boolean,
    onToggle: (AppEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    var query by remember { mutableStateOf("") }
    val q = LocalSearch.normalize(query)
    val shown = if (q.isEmpty()) apps else apps.filter { LocalSearch.score(LocalSearch.normalize(label(it)), q) > 0 }

    SheetScaffold(onDismiss = onDismiss, heightFraction = 0.9f) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                T(title, size = 17.sp, weight = FontWeight.SemiBold, maxLines = 1)
                if (multiple) T("${selected.size} elegidas", size = 12.sp, color = c.muted)
            }
            if (multiple) Pill("Listo", selected = true, onClick = onDismiss) else GlyphButton("x", "Cerrar", onClick = onDismiss)
        }
        val shape = RoundedCornerShape(26.dp)
        Row(
            Modifier
                .padding(horizontal = 14.dp)
                .fillMaxWidth()
                .height(48.dp)
                .clip(shape)
                .border(1.dp, c.line, shape)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(Glyphs.get("search"), c.muted, 18.dp)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) T("Buscar app", size = 15.sp, color = c.muted, maxLines = 1)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = c.paper, fontSize = 15.sp, fontFamily = t.ui),
                    cursorBrush = SolidColor(c.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
        ) {
            items(shown, key = { it.key }) { app ->
                val isOn = app.key in selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onToggle(app) }
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val style = iconStyle(app)
                    AppIcon(app, if (style == "none") "mono" else style, 32.dp)
                    Spacer(Modifier.width(12.dp))
                    T(label(app), size = 16.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    Box(
                        Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .then(if (isOn) Modifier.background(c.accent) else Modifier.border(1.dp, c.line, CircleShape)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isOn) Glyph(Glyphs.get("check"), c.onAccent, 14.dp)
                    }
                }
            }
        }
    }
}
