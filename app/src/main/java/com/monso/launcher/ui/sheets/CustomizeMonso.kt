package com.monso.launcher.ui.sheets

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.text.selection.SelectionContainer
import com.monso.launcher.agent.MonsoAccessibility
import com.monso.launcher.bridge.BridgeControl
import com.monso.launcher.bridge.BridgeStatus
import com.monso.launcher.brain.BrainFile
import com.monso.launcher.brain.BrainStatus
import com.monso.launcher.data.apps.AppEntry
import com.monso.launcher.data.config.AiConfig
import com.monso.launcher.data.config.LauncherConfig
import com.monso.launcher.data.config.SecretStore
import com.monso.launcher.data.config.WellbeingConfig
import com.monso.launcher.system.DeviceActions
import com.monso.launcher.system.SystemActions
import com.monso.launcher.ui.LauncherViewModel
import com.monso.launcher.ui.LocalHost
import com.monso.launcher.ui.home.AppIcon
import com.monso.launcher.ui.theme.Choice
import com.monso.launcher.ui.theme.GlyphButton
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.LocalMonsoType
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.Section
import com.monso.launcher.ui.theme.T
import com.monso.launcher.ui.theme.ToggleRow
import com.monso.launcher.voice.ModelState
import com.monso.launcher.voice.Training
import com.monso.launcher.voice.VoiceModel
import com.monso.launcher.voice.WakeStatus
import com.monso.launcher.wellbeing.DayUsage
import com.monso.launcher.wellbeing.formatMinutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.monso.launcher.wellbeing.GoalPlan
import com.monso.launcher.wellbeing.FocusController
import androidx.compose.ui.text.style.TextAlign
import com.monso.launcher.ui.theme.Glyph
import com.monso.launcher.ui.theme.Glyphs

private fun open(context: android.content.Context, url: String) {
    SystemActions.start(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
}

// ---------------------------------------------------------------- Monso (IA y asistente)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MonsoTab(vm: LauncherViewModel, cfg: LauncherConfig, apps: List<AppEntry>, onPickProtected: () -> Unit) {
    val c = LocalMonso.current
    val context = LocalContext.current
    val host = LocalHost.current
    val scope = rememberCoroutineScope()
    val ai = cfg.ai
    val tick by vm.permissionTick.collectAsStateWithLifecycle()
    val secretsVersion by vm.secrets.changes.collectAsStateWithLifecycle()
    val accessibility by vm.accessibilityRunning.collectAsStateWithLifecycle()
    fun set(transform: (AiConfig) -> AiConfig) = vm.update { it.copy(ai = transform(it.ai)) }

    Section("Inteligencia artificial") {
        T(
            "Con IA, Monso entiende cualquier petición, conversa contigo y usa apps por ti. Claude y Gemini son lo más listo y rápido (contestan en un segundo y no ocupan memoria): usan tu propia clave y pagas lo que uses, muy poco. «En el móvil» es gratis y privado, pero más lento y ocupa unos 2 GB de memoria mientras piensa. Las órdenes claras («alarma a las 7», «apaga el wifi») van al momento con cualquiera.",
            size = 13.sp,
            color = c.muted,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        Choice(listOf("none" to "Sin IA", "local" to "En el móvil", "anthropic" to "Claude", "gemini" to "Gemini"), ai.provider) { v ->
            if (v == "local") vm.useLocalBrain() else set { it.copy(provider = v) }
        }
        if (ai.provider == "local") {
            LocalBrainBlock(vm, ai)
        } else if (ai.provider != "none") {
            val keyName = if (ai.provider == "gemini") SecretStore.GEMINI else SecretStore.ANTHROPIC
            val hasKey = remember(secretsVersion, ai.provider) { vm.secrets.has(keyName) }
            var key by remember(ai.provider) { mutableStateOf("") }
            var status by remember(ai.provider) { mutableStateOf<String?>(null) }
            var models by remember(ai.provider) { mutableStateOf<List<String>>(emptyList()) }
            Spacer(Modifier.height(12.dp))
            Label(if (ai.provider == "gemini") "Clave de Google AI Studio" else "Clave de la consola de Anthropic")
            Spacer(Modifier.height(8.dp))
            SecretField(
                value = key,
                placeholder = if (hasKey) "Clave guardada · escribe otra para cambiarla" else "Pega aquí tu clave",
                onChange = { key = it.trim() },
            )
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (key.isNotBlank()) {
                    Pill("Guardar clave", selected = true) {
                        vm.saveKey(keyName, key)
                        key = ""
                        status = "Clave guardada en el móvil, cifrada."
                    }
                }
                if (hasKey) {
                    Pill("Probar", glyph = "spark") {
                        status = "Probando…"
                        scope.launch {
                            val (ok, list) = vm.testAi()
                            models = list
                            status = if (ok) "Funciona. ${list.size} modelos disponibles." else "No funciona: revisa la clave."
                        }
                    }
                    Pill("Borrar clave") {
                        vm.saveKey(keyName, "")
                        status = "Clave borrada."
                    }
                }
                Pill("Conseguir una clave", glyph = "globe") {
                    open(context, if (ai.provider == "gemini") "https://aistudio.google.com/apikey" else "https://console.anthropic.com/settings/keys")
                }
            }
            status?.let { T(it, size = 13.sp, color = c.accent, modifier = Modifier.padding(top = 8.dp)) }

            val fast = if (ai.provider == "gemini") ai.geminiModel else ai.anthropicModel
            val agent = if (ai.provider == "gemini") ai.geminiAgentModel else ai.anthropicAgentModel
            Spacer(Modifier.height(14.dp))
            ModelField("Modelo para hablar y resumir", fast, models) { v ->
                set { if (it.provider == "gemini") it.copy(geminiModel = v) else it.copy(anthropicModel = v) }
            }
            Spacer(Modifier.height(10.dp))
            ModelField("Modelo para usar apps", agent, models) { v ->
                set { if (it.provider == "gemini") it.copy(geminiAgentModel = v) else it.copy(anthropicAgentModel = v) }
            }
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                "Sin internet, el cerebro del móvil",
                ai.brainReserve,
                "Si no hay conexión (o ${if (ai.provider == "gemini") "Gemini" else "Claude"} no responde), contesta el cerebro del móvil, si está descargado. Con conexión no se carga, así que no ocupa memoria.",
            ) { vm.setBrainReserve(it) }
            if (ai.brainReserve) LocalBrainBlock(vm, ai, reserve = true)
        }
    }

    Section("Voz") {
        Label("Monso te responde en voz alta")
        Spacer(Modifier.height(8.dp))
        Choice(listOf("voice" to "Si le hablo", "always" to "Siempre", "never" to "Nunca"), ai.speak) { v -> set { it.copy(speak = v) } }
        Spacer(Modifier.height(4.dp))
        ToggleRow(
            "Conversación seguida",
            ai.conversation,
            "Tras contestarte por voz vuelve a escucharte, también encima de otras apps. Termina cuando le das las gracias o te quedas callado.",
        ) { vm.setConversation(it) }
        if (ai.conversation) {
            ToggleRow(
                "Escucha continua",
                ai.liveListening,
                "No cierra el micrófono entre frase y frase: ves lo que entiende mientras hablas, hace las órdenes según las dices y puedes cortarle hablando. Si tu móvil no lo admite, escucha por turnos.",
            ) { vm.setLiveListening(it) }
        }
        val mic = remember(tick) { granted(context, Manifest.permission.RECORD_AUDIO) }
        Spacer(Modifier.height(8.dp))
        PermissionLine("Micrófono", "Para hablarle a Monso", mic) { host?.askPermissions(arrayOf(Manifest.permission.RECORD_AUDIO)) }
    }

    WakeWordSection(vm, ai, tick, accessibility)

    Section("Resumen de avisos") {
        ToggleRow(
            "Resumir mis avisos con IA",
            ai.summary,
            if (ai.provider == "local") "Solo con Claude o Gemini: con el cerebro del móvil gastaría batería con cada aviso." else "Arriba, en una o dos frases. Nunca incluye apps protegidas.",
        ) { v -> set { it.copy(summary = v) } }
    }

    Section("Usar otras apps por ti") {
        T(
            "Para tocar, escribir y deslizar en otras apps, Monso usa el servicio de accesibilidad. También lo necesita para los límites de uso y para avisarte encima de otras apps.",
            size = 13.sp,
            color = c.muted,
        )
        Spacer(Modifier.height(8.dp))
        PermissionLine("Servicio de accesibilidad", if (accessibility) "Activo" else "En Accesibilidad › Apps descargadas › Monso", accessibility) {
            MonsoAccessibility.openSettings(context)
        }
        if (!accessibility) {
            T(
                "Si aparece bloqueado por ser un «ajuste restringido», abre la información de Monso, toca ⋮ y «Permitir ajustes restringidos».",
                size = 12.sp,
                color = c.muted,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (ai.provider != "local") {
            ToggleRow("Enviar capturas a la IA", ai.screenshots, "Ayuda a entender apps difíciles; gasta algo más.") { v -> set { it.copy(screenshots = v) } }
        }
        if (DeviceActions.isXiaomi()) {
            T(
                "En HyperOS, permite también «Mostrar ventanas emergentes en segundo plano» e «Inicio automático» para que Monso pueda abrir apps y seguir activo.",
                size = 12.sp,
                color = c.muted,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("Otros permisos") { DeviceActions.openXiaomiPermissions(context) }
                Pill("Inicio automático") { DeviceActions.openXiaomiAutostart(context) }
            }
        }
    }

    BridgeSection(vm, ai, accessibility, secretsVersion)

    Section("Acciones del asistente") {
        val phone = remember(tick) { granted(context, Manifest.permission.CALL_PHONE) }
        val sms = remember(tick) { granted(context, Manifest.permission.SEND_SMS) }
        val calendar = remember(tick) { granted(context, Manifest.permission.WRITE_CALENDAR) }
        val notify = remember(tick) { granted(context, Manifest.permission.POST_NOTIFICATIONS) }
        val dnd = remember(tick) { DeviceActions.dndAccess(context) }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PermissionLine("Llamar directamente", "Sin pasar por el marcador", phone) { host?.askPermissions(arrayOf(Manifest.permission.CALL_PHONE)) }
            PermissionLine("Enviar SMS", "Mandar SMS en segundo plano", sms) { host?.askPermissions(arrayOf(Manifest.permission.SEND_SMS)) }
            PermissionLine("Escribir en el calendario", "Crear eventos por ti", calendar) {
                host?.askPermissions(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
            }
            PermissionLine("Notificaciones de Monso", "Recordatorios y resultados", notify) { host?.askPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }
            PermissionLine("No molestar", "Para la concentración y el modo silencio", dnd) { DeviceActions.openDndAccess(context) }
            val write = remember(tick) { vm.canWriteSettings() }
            PermissionLine("Modificar ajustes del sistema", "Para el brillo y la rotación", write) { vm.openWriteSettings() }
        }
    }

    Section("Botón de encendido") {
        T(
            "1. En Ajustes › Aplicaciones › Aplicaciones predeterminadas › Asistente digital, elige Monso.\n2. En Ajustes adicionales › Atajos de gestos, haz que mantener el botón de encendido abra el asistente.\nTambién puedes añadir el botón «Monso» a los ajustes rápidos.",
            size = 13.sp,
            color = c.muted,
            lineHeight = 19.sp,
        )
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("Asistente predeterminado") {
                SystemActions.start(context, Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) ||
                    SystemActions.start(context, Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS"))
            }
        }
    }

    Section("Apps protegidas") {
        T(
            "Monso nunca lee sus avisos ni las usa por ti. Las de banca y pagos se protegen solas.",
            size = 13.sp,
            color = c.muted,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        val protectedApps = remember(apps, ai.protectedApps) { apps.filter { !it.isWork && vm.isProtected(it.packageName) }.distinctBy { it.packageName } }
        protectedApps.forEach { app ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app, "mono", 28.dp)
                Spacer(Modifier.width(10.dp))
                T(cfg.renamed[app.key] ?: app.label, size = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
                if (app.packageName in ai.protectedApps) {
                    GlyphButton("x", "Quitar", size = 34.dp) { vm.toggleProtected(app.packageName) }
                } else {
                    Label("Auto")
                }
            }
        }
        Row(Modifier.padding(top = 8.dp)) { Pill("Proteger otra app", glyph = "lock", onClick = onPickProtected) }
    }

    Section("Diagnóstico") {
        T(
            "Si algo no va bien (la GPU, la voz…), comparte este informe para que se pueda ver qué pasa: la versión, el móvil, cómo va el cerebro y el registro de Monso. No lleva tus claves ni tus mensajes.",
            size = 13.sp,
            color = c.muted,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Row { Pill("Compartir el diagnóstico") { vm.shareDiagnostics() } }
    }
}

/** El cerebro del móvil: descarga, estado y borrado. */
@Composable
private fun LocalBrainBlock(vm: LauncherViewModel, ai: AiConfig, reserve: Boolean = false) {
    val c = LocalMonso.current
    val file by vm.brain.model.states.collectAsStateWithLifecycle()
    val status by vm.brain.statuses.collectAsStateWithLifecycle()
    // Por qué no va con la GPU (se vuelve a mirar cada vez que cambia el estado).
    val gpuProblem = remember(status) { vm.brain.gpuProblem() }
    Spacer(Modifier.height(12.dp))
    T(
        if (reserve) "Gemma 4 de Google, dentro del móvil: solo se usa sin conexión. Ocupa 2,6 GB de almacenamiento."
        else "Gemma 4 de Google (libre y gratis) funcionando en tu POCO, con su GPU. Lo que le dices no sale del móvil y funciona sin conexión. Ocupa 2,6 GB.",
        size = 13.sp,
        color = c.muted,
    )
    val line = when (val f = file) {
        BrainFile.Missing -> "Falta descargarlo (2,6 GB, mejor con wifi)."
        is BrainFile.Waiting -> f.reason + "."
        is BrainFile.Downloading -> "Descargando… %d %% (%.1f de %.1f GB)".format((f.done * 100 / f.total.coerceAtLeast(1)).toInt(), f.done / 1e9, f.total / 1e9)
        is BrainFile.Checking -> "Comprobando que el archivo está bien… ${(f.progress * 100).toInt()} %"
        is BrainFile.Failed -> f.message
        BrainFile.Ready -> when (val st = status) {
            BrainStatus.Off ->
                if (reserve) "Listo para cuando no haya conexión. Mientras tanto no ocupa memoria."
                else if (ai.brainKeep) "Listo. Se carga al abrir Monso y se queda en la memoria media hora sin usarlo."
                else "Listo. Se carga solo cuando hace falta y se libera al poco de terminar, para que el móvil vaya fluido."
            BrainStatus.Loading -> "Cargándolo en la memoria…"
            is BrainStatus.Ready ->
                (if (st.gpu) "Cargado y pensando con la GPU." else "Cargado con el procesador, así que irá más lento." + (gpuProblem?.let { " La GPU no ha podido: $it." } ?: "")) +
                    (st.info?.let { " La última vez $it." } ?: "")
            is BrainStatus.Failed -> st.message
        }
    }
    T(line, size = 13.sp, color = c.accent, modifier = Modifier.padding(top = 8.dp))
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        when (file) {
            BrainFile.Missing, is BrainFile.Failed -> Pill("Descargar", glyph = "globe", accent = true) { vm.downloadBrain() }
            is BrainFile.Waiting, is BrainFile.Downloading -> Pill("Cancelar la descarga") { vm.cancelBrainDownload() }
            BrainFile.Ready -> {
                if (status == BrainStatus.Off && !reserve) Pill("Cargarlo ahora", accent = true) { vm.assistant.prepareBrain() }
                if (gpuProblem != null || (status as? BrainStatus.Ready)?.gpu == false) {
                    Pill("Probar con la GPU", accent = true) { vm.retryBrainGpu() }
                }
                Pill("Borrar el cerebro") { vm.deleteBrain() }
            }
            is BrainFile.Checking -> Unit
        }
    }
    if (file !is BrainFile.Ready) {
        ToggleRow("Descargar también con datos móviles", ai.brainMobileData, "Si no, la descarga espera a que tengas wifi") { vm.setBrainMobileData(it) }
    } else if (!reserve) {
        ToggleRow(
            "Tenerlo siempre listo",
            ai.brainKeep,
            "Contesta antes, pero ocupa unos 2 GB de memoria hasta media hora después de usarlo. Apagado, se carga solo cuando hace falta (tarda unos segundos más) y se libera al terminar, para que el móvil vaya fluido.",
        ) { vm.setBrainKeep(it) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WakeWordSection(vm: LauncherViewModel, ai: AiConfig, tick: Int, accessibility: Boolean) {
    val c = LocalMonso.current
    val context = LocalContext.current
    val host = LocalHost.current
    val modelState by vm.wake.model.states.collectAsStateWithLifecycle()
    val status by vm.wake.status.collectAsStateWithLifecycle()
    val training by vm.wake.training.collectAsStateWithLifecycle()
    val lastHeard by vm.wake.lastHeard.collectAsStateWithLifecycle()
    val mic = remember(tick) { granted(context, Manifest.permission.RECORD_AUDIO) }
    val battery = remember(tick) { DeviceActions.batteryUnrestricted(context) }

    // Cuando termina la descarga con los ajustes abiertos, se empieza a escuchar sin esperar.
    LaunchedEffect(modelState, ai.wakeWord, mic) {
        if (modelState == ModelState.Ready && ai.wakeWord && mic) vm.wake.sync(context, force = true)
    }

    Section("«Oye Monso»") {
        T(
            "Di «Oye Monso» y Monso se abre escuchándote, sin tocar el móvil. La frase se reconoce dentro del propio móvil: el audio no sale de él.",
            size = 13.sp,
            color = c.muted,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        ToggleRow("Activar «Oye Monso»", ai.wakeWord, "Con la pantalla encendida") { on ->
            if (on && !mic) host?.askPermissions(arrayOf(Manifest.permission.RECORD_AUDIO))
            vm.setWakeWord(on)
        }
        if (ai.wakeWord) {
            val line = when (val m = modelState) {
                ModelState.Missing -> "Falta el modelo de voz en español (${VoiceModel.SIZE_MB} MB)."
                is ModelState.Downloading ->
                    if (m.progress >= 0f) "Descargando el modelo de voz… ${(m.progress * 100).toInt()} %" else "Descargando el modelo de voz…"
                ModelState.Unpacking -> "Preparando el modelo de voz…"
                is ModelState.Failed -> m.message
                ModelState.Ready -> when (val w = status) {
                    WakeStatus.Listening -> "Escuchando. Prueba a decir «Oye Monso»."
                    WakeStatus.Loading -> "Arrancando…"
                    is WakeStatus.Paused -> "En pausa: ${w.reason.replaceFirstChar { it.lowercase() }}."
                    is WakeStatus.Failed -> w.message
                    WakeStatus.Waiting, WakeStatus.Off ->
                        if (!mic) "Falta el permiso del micrófono." else "Empezará a escuchar en cuanto vuelvas al inicio."
                }
            }
            T(line, size = 13.sp, color = c.accent, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
            if (modelState is ModelState.Missing || modelState is ModelState.Failed) {
                Row(Modifier.padding(bottom = 6.dp)) { Pill("Descargar el modelo", glyph = "globe", accent = true) { vm.wake.model.ensure() } }
            }
            // Enseñarle cómo lo dices: cada voz suena distinta y el modelo no conoce «Monso».
            val t = training
            if (modelState == ModelState.Ready && (status == WakeStatus.Listening || t != null)) {
                when {
                    t == null -> {
                        if (ai.wakeLearned.isNotEmpty()) {
                            T("Ya conoce cómo lo dices tú.", size = 12.sp, color = c.muted, modifier = Modifier.padding(bottom = 4.dp))
                        }
                        FlowRow(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Pill(if (ai.wakeLearned.isEmpty()) "Enséñale cómo lo dices" else "Volver a enseñárselo", glyph = "mic", accent = ai.wakeLearned.isEmpty()) {
                                vm.wake.startTraining()
                            }
                            if (ai.wakeLearned.isNotEmpty()) Pill("Olvidar mi voz") { vm.wake.forgetVoice() }
                        }
                    }
                    !t.done -> {
                        T(
                            "Di «Oye Monso» con naturalidad y haz una pausa (${t.heard.size + 1} de ${Training.SAMPLES})",
                            size = 15.sp,
                            color = c.accent,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        lastHeard?.let { T("He oído: «$it»", size = 13.sp, color = c.muted) }
                        Row(Modifier.padding(vertical = 6.dp)) { Pill("Cancelar") { vm.wake.stopTraining() } }
                    }
                    else -> {
                        T(
                            "Listo. Así te entiende: " + t.heard.joinToString(", ") { "«$it»" } + ".",
                            size = 13.sp,
                            color = c.accent,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        Row(Modifier.padding(vertical = 6.dp)) { Pill("Hecho", selected = true) { vm.wake.stopTraining() } }
                    }
                }
            }
            if (!mic) {
                PermissionLine("Micrófono", "Para oír la frase", false) { host?.askPermissions(arrayOf(Manifest.permission.RECORD_AUDIO)) }
            }
            ToggleRow("También con la pantalla apagada", ai.wakeScreenOff, "Te oye con el móvil en reposo, pero gasta bastante más batería") { vm.setWakeScreenOff(it) }
            ToggleRow(
                "En otras apps, contestar en una burbuja",
                ai.wakeBubble,
                "Sin tapar lo que estás usando (necesita el servicio de accesibilidad). Si lo apagas, se abre Monso entero.",
            ) { v -> vm.update { it.copy(ai = it.ai.copy(wakeBubble = v)) } }
            PermissionLine("Batería sin restricciones", "Para que el ahorro de batería no lo cierre", battery) { DeviceActions.openBatterySettings(context) }
            if (!accessibility) {
                T(
                    "Para que Monso se abra encima de otras apps al oírte, activa el servicio de accesibilidad (más arriba). Sin él, te avisará con una notificación.",
                    size = 12.sp,
                    color = c.accent,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            T(
                "Mientras escucha, Android muestra un aviso fijo y el punto verde del micrófono. Se pausa solo en las llamadas y con Monso abierto.",
                size = 12.sp,
                color = c.muted,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (modelState == ModelState.Ready) {
            Row(Modifier.padding(top = 8.dp)) { Pill("Borrar el modelo de voz") { vm.deleteVoiceModel() } }
        }
    }
}

/** El puente de Muse: interruptor, estado y la clave para emparejarlo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BridgeSection(vm: LauncherViewModel, ai: AiConfig, accessibility: Boolean, secretsVersion: Int) {
    val c = LocalMonso.current
    val context = LocalContext.current
    val status by vm.bridgeStatus.collectAsStateWithLifecycle()
    var showKey by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    // La clave se lee (o se crea) solo al enseñarla.
    val key = remember(showKey, secretsVersion) { if (showKey) vm.bridgeToken() else null }
    val address = remember(status) { vm.bridgeAddress() }

    Section("Puente de Muse") {
        T(
            "Deja que Muse, el agente de tu ordenador, use el móvil desde allí: lee la pantalla, toca y escribe como Monso, con los mismos límites (ni apps protegidas, ni contraseñas, ni pagos). Solo entra por Tailscale y con la clave de aquí abajo.",
            size = 13.sp,
            color = c.muted,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        ToggleRow("Encender el puente", ai.bridgeEnabled, "Mientras está encendido verás un aviso fijo «Puente de Muse activo»") { on ->
            note = null
            vm.setBridge(on)
        }
        if (ai.bridgeEnabled) {
            val line = when (val s = status) {
                BridgeStatus.Active -> "Activo en " + (address?.let { "$it:${BridgeControl.PORT}" } ?: "el puerto ${BridgeControl.PORT} (no veo Tailscale conectado)") + "."
                BridgeStatus.Off -> "Arrancando…"
                is BridgeStatus.Waiting -> s.reason + "."
                is BridgeStatus.Failed -> s.message + "."
            }
            T(line, size = 13.sp, color = c.accent, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
            if (!accessibility) {
                T(
                    "Para que Muse pueda leer y tocar la pantalla hace falta el servicio de accesibilidad (más arriba).",
                    size = 12.sp,
                    color = c.accent,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Label("Clave del puente")
        Spacer(Modifier.height(6.dp))
        if (key != null) {
            SelectionContainer {
                T(key, size = 15.sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 4.dp))
            }
        } else {
            T("Oculta. Va en MONSO_MOVIL_TOKEN en la máquina de Muse.", size = 13.sp, color = c.muted)
        }
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill(if (showKey) "Ocultar" else "Mostrar la clave") { showKey = !showKey }
            if (key != null) {
                Pill("Copiar", accent = true) {
                    copySecret(context, "Clave del puente de Muse", key)
                    note = "Copiada. Pégala en la máquina de Muse y borra el portapapeles."
                }
            }
            Pill("Nueva clave") {
                vm.regenerateBridgeToken()
                showKey = true
                note = "Clave nueva: la anterior ya no vale. Cámbiala también en Muse."
            }
        }
        note?.let { T(it, size = 13.sp, color = c.accent, modifier = Modifier.padding(top = 8.dp)) }
    }
}

/** Copia al portapapeles marcándolo como dato sensible (Android no lo enseña en la vista previa). */
private fun copySecret(context: android.content.Context, label: String, value: String) {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    val clip = android.content.ClipData.newPlainText(label, value)
    clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    runCatching { clipboard.setPrimaryClip(clip) }
}

@Composable
private fun SecretField(value: String, placeholder: String, onChange: (String) -> Unit) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, c.line, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (value.isEmpty()) T(placeholder, size = 14.sp, color = c.muted, maxLines = 1)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = c.paper, fontSize = 14.sp, fontFamily = t.ui),
            cursorBrush = SolidColor(c.accent),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelField(title: String, value: String, models: List<String>, onChange: (String) -> Unit) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    var text by remember(value) { mutableStateOf(value) }
    Label(title)
    Spacer(Modifier.height(6.dp))
    val shape = RoundedCornerShape(14.dp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f)
                .clip(shape)
                .border(1.dp, c.line, shape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            BasicTextField(
                value = text,
                onValueChange = { text = it.trim() },
                singleLine = true,
                textStyle = TextStyle(color = c.paper, fontSize = 14.sp, fontFamily = t.ui),
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (text != value && text.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Pill("Usar", selected = true) { onChange(text) }
        }
    }
    if (models.isNotEmpty()) {
        val suggestions = models.filter { m -> !m.contains("embed") && !m.contains("tts") && !m.contains("image") && !m.contains("audio") }.take(12)
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            suggestions.forEach { m -> Pill(m, selected = m == value) { onChange(m) } }
        }
    }
}

@Composable
fun PermissionLine(title: String, subtitle: String, done: Boolean, onEnable: () -> Unit) {
    val c = LocalMonso.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(title, size = 15.sp)
            T(subtitle, size = 12.sp, color = c.muted)
        }
        if (done) Label("Activo", color = c.accent) else Pill("Activar", accent = true, onClick = onEnable)
    }
}

// ---------------------------------------------------------------- Bienestar

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WellbeingTab(vm: LauncherViewModel, cfg: LauncherConfig, apps: List<AppEntry>, onPickLimit: () -> Unit, onAddRoutine: () -> Unit) {
    val c = LocalMonso.current
    val context = LocalContext.current
    val host = LocalHost.current
    val tick by vm.permissionTick.collectAsStateWithLifecycle()
    val accessibility by vm.accessibilityRunning.collectAsStateWithLifecycle()
    val hasUsage = remember(tick) { vm.usage.hasAccess() }
    val w = cfg.wellbeing
    fun set(transform: (WellbeingConfig) -> WellbeingConfig) {
        vm.update { it.copy(wellbeing = transform(it.wellbeing)) }
        vm.rescheduleReminders()
    }

    Section("Hoy") {
        if (!hasUsage) {
            PermissionLine("Acceso al uso", "Para saber cuánto usas cada app", false) { vm.usage.openAccessSettings() }
        } else {
            val day by produceState<DayUsage?>(initialValue = null, tick) {
                value = withContext(Dispatchers.IO) { vm.usage.today() }
            }
            val usage = day
            if (usage == null) {
                T("Calculando…", size = 14.sp, color = c.muted)
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    T(formatMinutes(usage.totalMinutes), size = 34.sp, weight = FontWeight.Light, family = LocalMonsoType.current.clock, scale = false)
                    Spacer(Modifier.width(10.dp))
                    T("${usage.unlocks} desbloqueos", size = 13.sp, color = c.muted, modifier = Modifier.padding(bottom = 6.dp))
                }
                Spacer(Modifier.height(10.dp))
                val top = usage.apps.filter { it.minutes > 0 }.take(7)
                val max = (top.maxOfOrNull { maxOf(it.minutes, cfg.limits[it.packageName] ?: 0) } ?: 1).coerceAtLeast(1)
                if (top.isEmpty()) T("Todavía no has usado ninguna app hoy.", size = 13.sp, color = c.muted)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    top.forEach { a ->
                        val limit = cfg.limits[a.packageName]
                        val over = limit != null && a.minutes >= limit
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T(vm.labelForPackage(a.packageName), size = 13.sp, maxLines = 1, modifier = Modifier.width(96.dp))
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(c.ink3)) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(a.minutes.toFloat() / max)
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (over) c.accent else c.muted),
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            T(formatMinutes(a.minutes), size = 12.sp, color = if (over) c.accent else c.muted, modifier = Modifier.width(64.dp), maxLines = 1)
                        }
                    }
                }
                if (top.any { cfg.limits[it.packageName] != null }) {
                    T("En amarillo, las apps que ya han pasado su límite.", size = 12.sp, color = c.muted, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }

    Section("Límites diarios") {
        if (!accessibility) {
            T(
                "Para avisarte al pasar un límite, activa el servicio de accesibilidad en la pestaña Monso.",
                size = 12.sp,
                color = c.accent,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        if (cfg.limits.isEmpty()) {
            T("Ninguno todavía.", size = 14.sp, color = c.muted)
        }
        cfg.limits.entries.sortedBy { vm.labelForPackage(it.key) }.forEach { (pkg, minutes) ->
            val app = apps.firstOrNull { it.packageName == pkg && !it.isWork }
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                if (app != null) AppIcon(app, "mono", 28.dp) else Spacer(Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                T(vm.labelForPackage(pkg), size = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
                GlyphButton("minus", "Menos", size = 34.dp) { vm.setLimit(pkg, (minutes - 5).coerceAtLeast(5)) }
                T(formatMinutes(minutes), size = 13.sp, modifier = Modifier.width(58.dp), maxLines = 1)
                GlyphButton("plus", "Más", size = 34.dp) { vm.setLimit(pkg, minutes + 5) }
                GlyphButton("x", "Quitar", size = 34.dp) { vm.setLimit(pkg, null) }
            }
        }
        Row(Modifier.padding(top = 8.dp)) { Pill("Añadir un límite", accent = true, glyph = "timer", onClick = onPickLimit) }
    }

    Section("Concentración") {
        Label("Duración de serie")
        Spacer(Modifier.height(8.dp))
        DurationPicker(w.focusMinutes) { v -> set { it.copy(focusMinutes = v) } }
        ToggleRow("Preguntar cuánto tiempo al entrar", w.focusAsk, "Al pasar al espacio Concentración desde el inicio") { v -> set { it.copy(focusAsk = v) } }
        ToggleRow("Activar No molestar del sistema", w.focusDnd, "Solo dejará pasar lo que marques como prioritario") { v -> set { it.copy(focusDnd = v) } }
        val dndAllowed = remember(tick) { DeviceActions.dndAccess(context) }
        if (w.focusDnd && !dndAllowed) {
            PermissionLine("Permiso de No molestar", "Para activarlo y quitarlo solo", false) { DeviceActions.openDndAccess(context) }
        }
        Row(Modifier.padding(top = 8.dp)) { Pill("Empezar ahora · ${formatMinutes(w.focusMinutes)}", selected = true, glyph = "moon") { vm.startFocus(w.focusMinutes) } }
        T(
            "Con la concentración en marcha, toca el nombre del espacio arriba en el inicio para alargarla, acortarla o terminarla.",
            size = 12.sp,
            color = c.muted,
            modifier = Modifier.padding(top = 8.dp),
        )
    }

    Section("Objetivos del día") {
        ToggleRow("Preguntar por la mañana", w.morningPrompt, "La primera vez que miras el móvil") { v -> set { it.copy(morningPrompt = v) } }
        ToggleRow("Recordármelos", w.reminders, "Si quedan pendientes") { v -> set { it.copy(reminders = v) } }
        if (w.reminders) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(10, 12, 13, 16, 18, 20).forEach { h ->
                    Pill("$h:00", selected = h in w.reminderHours) {
                        set { it.copy(reminderHours = if (h in it.reminderHours) it.reminderHours - h else (it.reminderHours + h).sorted()) }
                    }
                }
            }
        }
        ToggleRow("Resumen del día", w.nightSummary, "A las ${clockText(w.nightMinutes)}: objetivos y uso del día") { v -> set { it.copy(nightSummary = v) } }
        if (w.nightSummary) {
            TimePicker(w.nightMinutes, listOf(20 * 60, 21 * 60, 21 * 60 + 30, 22 * 60, 22 * 60 + 30, 23 * 60, 23 * 60 + 30)) { v ->
                set { it.copy(nightMinutes = v) }
            }
            Spacer(Modifier.height(6.dp))
        }
        ToggleRow("Recordatorio en apps de ocio", w.leisureNudge, "Tras 10 minutos en redes o vídeos, si tienes algo pendiente") { v -> set { it.copy(leisureNudge = v) } }
        val notify = remember(tick) { granted(context, Manifest.permission.POST_NOTIFICATIONS) }
        if (!notify) {
            PermissionLine("Notificaciones de Monso", "Para los recordatorios", false) { host?.askPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }
        }
    }

    Section("Objetivos fijos") {
        T("Se ponen solos los días que toca, sin escribirlos cada vez.", size = 12.sp, color = c.muted, modifier = Modifier.padding(bottom = 8.dp))
        if (cfg.routines.isEmpty()) T("Ninguno todavía.", size = 14.sp, color = c.muted)
        cfg.routines.forEach { r ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(Glyphs.get("repeat"), c.muted, 16.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    T(r.text, size = 15.sp, maxLines = 1)
                    T(GoalPlan.describe(r.days).replaceFirstChar { it.uppercaseChar() }, size = 12.sp, color = c.muted, maxLines = 1)
                }
                GlyphButton("x", "Quitar", size = 34.dp) { vm.stopRoutine(r.id) }
            }
        }
        Row(Modifier.padding(top = 8.dp)) { Pill("Añadir un objetivo fijo", accent = true, glyph = "repeat", onClick = onAddRoutine) }
    }
}

/** «21:30». */
private fun clockText(minutes: Int): String = "%02d:%02d".format((minutes / 60) % 24, minutes % 60)

/** Duraciones típicas y, para afinar, − y + de 5 en 5 minutos (de 5 minutos a 12 horas). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DurationPicker(minutes: Int, onChange: (Int) -> Unit) {
    val c = LocalMonso.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(25, 45, 60, 90, 120, 180, 240).forEach { m -> Pill(formatMinutes(m), selected = m == minutes) { onChange(m) } }
    }
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        GlyphButton("minus", "Cinco minutos menos", size = 40.dp, tint = c.paper) { onChange((minutes - 5).coerceAtLeast(5)) }
        T(formatMinutes(minutes), size = 20.sp, weight = FontWeight.SemiBold, align = TextAlign.Center, modifier = Modifier.width(120.dp))
        GlyphButton("plus", "Cinco minutos más", size = 40.dp, tint = c.paper) { onChange((minutes + 5).coerceAtMost(FocusController.MAX_MINUTES)) }
    }
}

/** Unas horas a mano y − y + de 15 en 15 minutos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimePicker(minutes: Int, presets: List<Int>, onChange: (Int) -> Unit) {
    val c = LocalMonso.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        presets.forEach { m -> Pill(clockText(m), selected = m == minutes) { onChange(m) } }
    }
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        GlyphButton("minus", "Un cuarto de hora antes", size = 40.dp, tint = c.paper) { onChange(((minutes - 15) + 24 * 60) % (24 * 60)) }
        T(clockText(minutes), size = 20.sp, weight = FontWeight.SemiBold, align = TextAlign.Center, modifier = Modifier.width(120.dp))
        GlyphButton("plus", "Un cuarto de hora después", size = 40.dp, tint = c.paper) { onChange((minutes + 15) % (24 * 60)) }
    }
}
