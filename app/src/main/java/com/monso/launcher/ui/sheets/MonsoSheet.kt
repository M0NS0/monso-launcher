package com.monso.launcher.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monso.launcher.data.apps.AppEntry
import com.monso.launcher.data.config.LauncherConfig
import com.monso.launcher.ui.LauncherViewModel
import com.monso.launcher.ui.SearchResults
import com.monso.launcher.ui.home.AppIcon
import com.monso.launcher.ui.theme.Glyph
import com.monso.launcher.ui.theme.GlyphButton
import com.monso.launcher.ui.theme.Glyphs
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.LocalMonsoType
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.StitchChip
import com.monso.launcher.ui.theme.T
import kotlinx.coroutines.delay

/** Monso: buscador universal y objetivos del día. El asistente con IA llega en la fase 2. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MonsoSheet(
    vm: LauncherViewModel,
    cfg: LauncherConfig,
    apps: List<AppEntry>,
    label: (AppEntry) -> String,
    iconStyle: (AppEntry) -> String,
    onLaunch: (AppEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(SearchResults.EMPTY) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(query, apps) {
        results = if (query.isBlank()) SearchResults.EMPTY else vm.search(query, apps)
    }
    LaunchedEffect(Unit) {
        delay(200)
        runCatching { focus.requestFocus() }
    }

    fun runFirst() {
        val first = results.apps.firstOrNull()
        if (first != null) onLaunch(first) else if (query.isNotBlank()) vm.webSearch(query)
    }

    SheetScaffold(onDismiss = onDismiss) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(c.accent))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                T("Monso", size = 17.sp, weight = FontWeight.SemiBold)
                T("Busca apps, contactos y ajustes. El asistente con IA llega en la próxima versión.", size = 12.sp, color = c.muted)
            }
            GlyphButton("x", "Cerrar", onClick = onDismiss)
        }

        val shape = RoundedCornerShape(26.dp)
        Row(
            Modifier
                .padding(horizontal = 14.dp)
                .fillMaxWidth()
                .height(52.dp)
                .clip(shape)
                .border(1.dp, c.line, shape)
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(Glyphs.get("search"), c.muted, 18.dp)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) T("Busca o pide algo…", size = 16.sp, color = c.muted, maxLines = 1)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = c.paper, fontSize = 16.sp, fontFamily = t.ui),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { runFirst() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (query.isNotEmpty()) {
                GlyphButton("x", "Borrar") { query = "" }
            } else {
                GlyphButton("mic", "Hablar") { vm.toast("La voz llega con el asistente, en la próxima versión") }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 28.dp),
        ) {
            if (query.isBlank()) {
                item { GoalsBlock(vm, cfg) }
                item { Hints() }
            } else {
                val answer = results.answer
                if (answer != null) {
                    item {
                        ResultRow(glyph = "calc", title = answer, accent = true) {}
                    }
                }
                if (results.apps.isNotEmpty()) {
                    item { Group("Apps") }
                    items(results.apps, key = { "a" + it.key }) { app ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onLaunch(app) }
                                .padding(vertical = 7.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val style = iconStyle(app)
                            if (style != "none") {
                                AppIcon(app, style, 34.dp)
                                Spacer(Modifier.width(12.dp))
                            }
                            T(label(app), size = 17.sp, maxLines = 1)
                        }
                    }
                }
                if (results.contacts.isNotEmpty()) {
                    item { Group("Contactos") }
                    items(results.contacts, key = { "c" + it.id }) { contact ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { vm.openContact(contact) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(34.dp).clip(CircleShape).border(1.dp, c.line, CircleShape), contentAlignment = Alignment.Center) {
                                T(contact.name.take(1).uppercase(), size = 14.sp, family = t.dot, weight = FontWeight.Bold, scale = false)
                            }
                            Spacer(Modifier.width(12.dp))
                            T(contact.name, size = 16.sp, maxLines = 1, modifier = Modifier.weight(1f))
                            Pill("Llamar") { vm.dialContact(contact) }
                            Spacer(Modifier.width(6.dp))
                            Pill("Mensaje") { vm.messageContact(contact) }
                        }
                    }
                }
                if (results.settings.isNotEmpty()) {
                    item { Group("Ajustes") }
                    items(results.settings, key = { "s" + it.label }) { setting ->
                        ResultRow(glyph = setting.glyph, title = setting.label) { vm.runSetting(setting) }
                    }
                }
                item { Group("Más") }
                item {
                    ResultRow(glyph = "globe", title = "Buscar «${results.query.ifBlank { query }}» en internet") { vm.webSearch(query) }
                }
                item {
                    ResultRow(glyph = "spark", title = "Pedírselo a Monso", subtitle = "Llega en la próxima versión, con el asistente") {
                        vm.toast("El asistente llega en la próxima versión")
                    }
                }
            }
        }
    }
}

@Composable
private fun Group(title: String) {
    Box(Modifier.padding(top = 14.dp, bottom = 6.dp, start = 4.dp)) { Label(title) }
}

@Composable
private fun ResultRow(glyph: String, title: String, subtitle: String? = null, accent: Boolean = false, onClick: () -> Unit) {
    val c = LocalMonso.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).border(1.dp, if (accent) c.accent else c.line, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(Glyphs.get(glyph), if (accent) c.accent else c.paper, 18.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(title, size = 16.sp, maxLines = 2, weight = if (accent) FontWeight.SemiBold else FontWeight.Normal)
            if (subtitle != null) T(subtitle, size = 12.sp, color = c.muted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalsBlock(vm: LauncherViewModel, cfg: LauncherConfig) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    val goals = cfg.goals.items
    var adding by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth()) {
        Label("Objetivos de hoy · ${goals.count { it.done }}/${goals.size}")
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            goals.forEach { goal ->
                StitchChip(goal.text, goal.done, onClick = { vm.toggleGoal(goal.id) }, onLongClick = { vm.removeGoal(goal.id) })
            }
            if (!adding) Pill(if (goals.isEmpty()) "Añadir el primero" else "Añadir", glyph = "plus") { adding = true }
        }
        if (adding) {
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            val shape = RoundedCornerShape(50)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(shape)
                        .border(1.dp, c.accent, shape)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    if (text.isEmpty()) T("¿Qué quieres conseguir hoy?", size = 14.sp, color = c.muted, maxLines = 1)
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it.take(60) },
                        singleLine = true,
                        textStyle = TextStyle(color = c.paper, fontSize = 14.sp, fontFamily = t.ui),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            vm.addGoal(text)
                            text = ""
                            adding = false
                        }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Pill("Añadir", selected = true) {
                    vm.addGoal(text)
                    text = ""
                    adding = false
                }
            }
        }
        if (goals.isNotEmpty()) {
            T("Toca para marcarlo como hecho. Mantén pulsado para quitarlo.", size = 12.sp, color = c.muted, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun Hints() {
    val c = LocalMonso.current
    Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
        Label("Prueba a buscar")
        Spacer(Modifier.height(8.dp))
        listOf(
            "El nombre de una app, un contacto o un ajuste",
            "Cálculos: 18% de 240",
            "Conversiones: 10 km en millas",
        ).forEach { T(it, size = 14.sp, color = c.muted, modifier = Modifier.padding(vertical = 3.dp)) }
    }
}
