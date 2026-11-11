package com.monso.launcher.ui.sheets

import android.Manifest
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monso.launcher.assistant.AssistantEvent
import com.monso.launcher.assistant.AssistantRun
import com.monso.launcher.assistant.RunStatus
import com.monso.launcher.assistant.StepState
import com.monso.launcher.assistant.TalkPhase
import com.monso.launcher.data.apps.AppEntry
import com.monso.launcher.data.config.LauncherConfig
import com.monso.launcher.search.LocalSearch
import com.monso.launcher.ui.LauncherViewModel
import com.monso.launcher.ui.LocalHost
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
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

private val EXAMPLES = listOf(
    "Escribe a Laura que llego en 10 minutos",
    "Alarma mañana a las 7:30",
    "¿Qué tengo hoy?",
    "Concentración una hora",
    "Pon música para concentrarme",
    "Recuérdame llamar a mamá a las 8",
    "Añade el objetivo leer 20 páginas",
    "Límite de 20 minutos para Instagram",
    "¿Cuánto he usado hoy el móvil?",
)

/** Una orden que llega ya dicha; el id cambia con cada orden nueva. */
data class AskRequest(val id: Int, val text: String)

/** Monso: buscador universal y asistente, con texto o con voz. */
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
    autoListen: Boolean = false,
    /** Cada vez que cambia (y es mayor que 0), Monso se pone a escuchar. */
    listenSignal: Int = 0,
    /** Cambia cuando Monso se vuelve a abrir sin crearse de nuevo: el cursor vuelve al buscador. */
    focusSignal: Int = 0,
    /** Orden que llega ya dicha y se hace nada más abrir. */
    ask: AskRequest? = null,
) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    val context = LocalContext.current
    val host = LocalHost.current
    val focusManager = LocalFocusManager.current
    val assistant = vm.assistant
    val talk = vm.talk
    val runs by assistant.runs.collectAsStateWithLifecycle()
    val log by assistant.log.collectAsStateWithLifecycle()
    val talkState by talk.state.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(SearchResults.EMPTY) }
    val listening = talkState.phase == TalkPhase.Listening
    val level = talkState.level
    val voiceError = talkState.error
    val focus = remember { FocusRequester() }
    val brainFile by vm.brain.model.states.collectAsStateWithLifecycle()
    val aiReady = remember(cfg.ai.provider, brainFile) { assistant.aiReady() }
    val busy = runs.any { it.status == RunStatus.Running }
    // Cerrar Monso a mano termina la conversación; si lo cierra Monso para usar otra app, sigue.
    val close = {
        talk.stop()
        onDismiss()
    }

    fun submit(text: String, viaVoice: Boolean) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val exact = results.apps.firstOrNull()?.takeIf { LocalSearch.normalize(label(it)) == LocalSearch.normalize(clean) }
        if (exact != null && !viaVoice) {
            onLaunch(exact)
            return
        }
        query = ""
        focusManager.clearFocus()
        vm.ask(clean, viaVoice)
    }

    fun startVoice() {
        if (!granted(context, Manifest.permission.RECORD_AUDIO)) {
            host?.askPermissions(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }
        query = ""
        talk.listen()
    }

    DisposableEffect(Unit) {
        assistant.visibleUis++
        talk.refreshBubble()
        onDispose {
            assistant.visibleUis--
            // Si la conversación sigue, aparece la burbuja encima de lo que haya debajo.
            talk.refreshBubble()
        }
    }
    LaunchedEffect(talkState.phase, talkState.partial) {
        if (talkState.phase == TalkPhase.Listening) query = talkState.partial
        if (talkState.phase == TalkPhase.Thinking) query = ""
    }
    LaunchedEffect(Unit) {
        assistant.events.collect { if (it is AssistantEvent.CloseUi) onDismiss() }
    }
    LaunchedEffect(query, apps) {
        results = if (query.isBlank() || listening) SearchResults.EMPTY else vm.search(query, apps)
    }
    LaunchedEffect(Unit) {
        // Si el cerebro del móvil está «siempre listo», se va cargando (y leyendo sus instrucciones) mientras escribes
        // o hablas; si no, se carga solo cuando hace falta (al hablarle o pedirle algo que necesite pensar).
        assistant.prepareBrain(onOpen = true)
        delay(220)
        if (autoListen && granted(context, Manifest.permission.RECORD_AUDIO)) startVoice() else if (!autoListen) runCatching { focus.requestFocus() }
    }
    LaunchedEffect(focusSignal) {
        if (focusSignal > 0 && !listening) {
            delay(150)
            runCatching { focus.requestFocus() }
        }
    }
    LaunchedEffect(listenSignal) {
        if (listenSignal > 0 && !listening && granted(context, Manifest.permission.RECORD_AUDIO)) {
            delay(150)
            startVoice()
        }
    }
    LaunchedEffect(ask?.id) {
        val request = ask ?: return@LaunchedEffect
        delay(150)
        talk.ask(request.text)
    }

    SheetScaffold(onDismiss = close) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Orb(active = busy || listening)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                T("Monso", size = 17.sp, weight = FontWeight.SemiBold)
                val sub = when {
                    listening -> if (talkState.turns > 0) "Te escucho… (di «gracias» para terminar)" else "Te escucho…"
                    talkState.phase == TalkPhase.Speaking -> "Hablando…"
                    busy -> "Trabajando. Puedes cerrar esto y seguir con lo tuyo."
                    voiceError != null -> voiceError.orEmpty()
                    aiReady -> "Busca, pide o habla: Monso lo hace por ti."
                    else -> "Busca apps y contactos u órdenes sencillas. Activa la IA en Personalizar › Monso."
                }
                T(sub, size = 12.sp, color = if (voiceError != null && !listening) c.accent else c.muted, maxLines = 2)
            }
            GlyphButton("x", "Cerrar", onClick = LocalSheetDismiss.current ?: close)
        }

        val shape = RoundedCornerShape(26.dp)
        Row(
            Modifier
                .padding(horizontal = 14.dp)
                .fillMaxWidth()
                .height(54.dp)
                .clip(shape)
                .border(1.dp, if (listening) c.accent else c.line, shape)
                .padding(start = 16.dp, end = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(Glyphs.get(if (aiReady) "spark" else "search"), if (aiReady) c.accent else c.muted, 18.dp)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) T(if (listening) "Habla ahora…" else "Busca o pide algo…", size = 16.sp, color = c.muted, maxLines = 1)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = c.paper, fontSize = 16.sp, fontFamily = t.ui),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submit(query, viaVoice = false) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (query.isNotEmpty() && !listening) {
                GlyphButton("x", "Borrar") { query = "" }
            }
            MicButton(listening = listening || talkState.phase == TalkPhase.Speaking, level = level) {
                if (talk.busy) talk.stop() else startVoice()
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 28.dp),
        ) {
            if (query.isNotBlank() && !listening) {
                item {
                    ResultRow(
                        glyph = "spark",
                        title = "Pedírselo a Monso: «${query.trim()}»",
                        subtitle = if (aiReady) null else "Sin IA solo entiendo órdenes sencillas",
                        accent = true,
                    ) { submit(query, viaVoice = false) }
                }
                val answer = results.answer
                if (answer != null) {
                    item { ResultRow(glyph = "calc", title = answer, accent = false) {} }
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
                    ResultRow(glyph = "globe", title = "Buscar «${query.trim()}» en internet") { vm.webSearch(query) }
                }
            } else {
                if (runs.isNotEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label("Conversación")
                            Spacer(Modifier.weight(1f))
                            if (!busy) T("Borrar", size = 13.sp, color = c.muted, modifier = Modifier.clickable { assistant.clearRuns() }.padding(6.dp))
                        }
                    }
                    items(runs, key = { "r" + it.id }) { run ->
                        // Las opciones de «¿a cuál?» solo en la última respuesta (si ya se eligió o se pidió otra cosa, no).
                        val choosing = run.choices.isNotEmpty() && run.id == runs.firstOrNull()?.id
                        RunCard(run, onChoose = if (choosing) { choice -> submit(choice, viaVoice = false) } else null) { assistant.stop(run.id) }
                    }
                }
                item { GoalsBlock(vm, cfg) }
                if (runs.isEmpty()) {
                    item { Examples(aiReady) { submit(it, viaVoice = false) } }
                }
                if (log.isNotEmpty()) {
                    item { LogBlock(log.take(8).map { it.time to it.text }) { assistant.clearLog() } }
                }
            }
        }
    }
}

@Composable
private fun Orb(active: Boolean) {
    val c = LocalMonso.current
    val pulse = rememberInfiniteTransition(label = "orb")
    val scale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (active) 1.6f else 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "orbScale",
    )
    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
        if (active) {
            Box(
                Modifier
                    .size(10.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        alpha = 0.35f
                    }
                    .clip(CircleShape)
                    .background(c.accent),
            )
        }
        Box(Modifier.size(10.dp).clip(CircleShape).background(c.accent))
    }
}

@Composable
private fun MicButton(listening: Boolean, level: Float, onClick: () -> Unit) {
    val c = LocalMonso.current
    Box(
        Modifier
            .size(44.dp)
            .graphicsLayer {
                val s = if (listening) 1f + level * 0.18f else 1f
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(c.accent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(Glyphs.get(if (listening) "x" else "mic"), c.onAccent, 20.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RunCard(run: AssistantRun, onChoose: ((String) -> Unit)? = null, onStop: () -> Unit) {
    val c = LocalMonso.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(shape)
            .background(c.ink)
            .border(1.dp, c.line, shape)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(Glyphs.get(if (run.viaVoice) "mic" else "spark"), c.muted, 14.dp)
            Spacer(Modifier.width(8.dp))
            T(run.query, size = 15.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 3)
            if (run.status == RunStatus.Running) {
                Spacer(Modifier.width(8.dp))
                Pill("Parar", accent = true, onClick = onStop)
            }
        }
        if (run.steps.isNotEmpty()) {
            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                run.steps.forEach { step ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val mark = when (step.state) {
                            StepState.Done -> Modifier.background(c.accent)
                            StepState.Failed -> Modifier.border(1.5.dp, c.muted, CircleShape)
                            StepState.Doing -> Modifier.border(1.5.dp, c.accent, CircleShape)
                        }
                        Box(Modifier.size(14.dp).clip(CircleShape).then(mark), contentAlignment = Alignment.Center) {
                            if (step.state == StepState.Done) Glyph(Glyphs.get("check"), c.onAccent, 10.dp)
                        }
                        Spacer(Modifier.width(10.dp))
                        T(step.text, size = 13.sp, color = if (step.state == StepState.Doing) c.paper else c.muted, maxLines = 2)
                    }
                }
            }
        }
        val answer = run.answer
        when {
            !answer.isNullOrBlank() -> T(
                answer,
                size = 15.sp,
                color = if (run.status == RunStatus.Done) c.paper else c.muted,
                modifier = Modifier.padding(top = 10.dp),
                lineHeight = 21.sp,
            )
            run.status == RunStatus.Running && run.steps.isEmpty() -> T("Pensando…", size = 13.sp, color = c.muted, modifier = Modifier.padding(top = 8.dp))
        }
        if (onChoose != null) {
            FlowRow(
                Modifier.padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                run.choices.forEach { choice -> Pill(choice, accent = true) { onChoose(choice) } }
                Pill("Ninguno") { onChoose("Ninguno") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Examples(aiReady: Boolean, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
        Label(if (aiReady) "Prueba a pedirle" else "Sin IA entiendo cosas como")
        Spacer(Modifier.height(10.dp))
        val list = if (aiReady) EXAMPLES else listOf("Abre Spotify", "Alarma a las 7:30", "Llama a mamá", "Concentración 1 hora", "Temporizador de 10 minutos", "18% de 240")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            list.forEach { example -> Pill(example) { onPick(example) } }
        }
    }
}

@Composable
private fun LogBlock(entries: List<Pair<Long, String>>, onClear: () -> Unit) {
    val c = LocalMonso.current
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("Lo que ha hecho Monso")
            Spacer(Modifier.weight(1f))
            T(if (open) "Ocultar" else "Ver", size = 13.sp, color = c.muted)
        }
        if (open) {
            entries.forEach { (time, text) ->
                val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault())
                Row(Modifier.padding(vertical = 4.dp)) {
                    T("%02d:%02d".format(dt.hour, dt.minute), size = 13.sp, weight = FontWeight.SemiBold, modifier = Modifier.width(48.dp))
                    T(text, size = 13.sp, color = c.muted)
                }
            }
            T("Borrar el registro", size = 13.sp, color = c.accent, modifier = Modifier.clickable(onClick = onClear).padding(vertical = 8.dp))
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
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .then(if (accent) Modifier.background(c.accent) else Modifier.border(1.dp, c.line, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(Glyphs.get(glyph), if (accent) c.onAccent else c.paper, 18.dp)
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
    var days by remember { mutableStateOf<List<Int>?>(null) }
    val focus = remember { FocusRequester() }
    fun add() {
        vm.addGoal(text, days)
        text = ""
        days = null
        adding = false
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Label("Objetivos de hoy · ${goals.count { it.done }}/${goals.size}")
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            goals.forEach { goal ->
                StitchChip(goal.text, goal.done, onClick = { vm.toggleGoal(goal.id) }, onLongClick = { vm.removeGoal(goal.id) }, repeats = goal.routine != null)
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
                        keyboardActions = KeyboardActions(onDone = { add() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Pill("Añadir", selected = true) { add() }
            }
            Spacer(Modifier.height(10.dp))
            com.monso.launcher.ui.home.RepeatChoice(days, { days = it })
        }
        if (goals.isNotEmpty()) {
            T("Toca para marcarlo como hecho. Mantén pulsado para quitarlo de hoy (los fijos vuelven su día).", size = 12.sp, color = c.muted, modifier = Modifier.padding(top = 8.dp))
        }
    }
}
