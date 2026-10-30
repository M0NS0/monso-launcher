package com.monso.launcher.assist

import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monso.launcher.MonsoApp
import com.monso.launcher.system.SystemActions
import com.monso.launcher.ui.LauncherHost
import com.monso.launcher.ui.LauncherViewModel
import com.monso.launcher.ui.LocalHost
import com.monso.launcher.ui.sheets.AskRequest
import com.monso.launcher.ui.sheets.MonsoSheet
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.MonsoTheme
import com.monso.launcher.ui.theme.T

/**
 * Monso encima de cualquier app: se abre manteniendo el botón de encendido (si Monso es el
 * asistente predeterminado), con el botón de los ajustes rápidos o desde un acceso directo.
 */
class AssistActivity : ComponentActivity(), LauncherHost {
    private val vm: LauncherViewModel by viewModels()

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.onPermissionsChanged()
    }

    /** Con el móvil bloqueado, Monso no enseña ni hace nada hasta que lo desbloqueas. */
    private val unlocked = mutableStateOf(true)
    private val listenSignal = mutableIntStateOf(0)
    private val focusSignal = mutableIntStateOf(0)
    /** Orden ya dicha (con «Oye Monso, …» de corrido) para hacerla nada más abrir. */
    private val askRequest = mutableStateOf<AskRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val query = queryOf(intent)
        val voice = wantsVoice(intent) && query == null
        if (query != null) askRequest.value = AskRequest(1, query)
        askToUnlockIfNeeded(fromWakeWord = intent?.getBooleanExtra(EXTRA_WAKE, false) == true)
        setContent {
            val cfg by vm.config.collectAsStateWithLifecycle()
            val apps by vm.apps.collectAsStateWithLifecycle()
            MonsoTheme(cfg.look) {
                CompositionLocalProvider(LocalHost provides this) {
                    Box(Modifier.fillMaxSize()) {
                        if (!unlocked.value) {
                            LockedHint()
                        } else {
                            val visible = apps.filter { it.key !in cfg.hidden }
                            MonsoSheet(
                                vm = vm,
                                cfg = cfg,
                                apps = visible,
                                label = { cfg.renamed[it.key] ?: it.label },
                                iconStyle = { cfg.iconOverrides[it.key] ?: cfg.look.icons },
                                onLaunch = { app ->
                                    vm.launch(app, null, null)
                                    finish()
                                },
                                onDismiss = { finish() },
                                autoListen = voice,
                                listenSignal = listenSignal.intValue,
                                focusSignal = focusSignal.intValue,
                                ask = askRequest.value,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val query = queryOf(intent)
        when {
            query != null -> askRequest.value = AskRequest((askRequest.value?.id ?: 0) + 1, query)
            wantsVoice(intent) -> listenSignal.intValue++
            // Abierto otra vez (estaba detrás): el cursor, otra vez en el buscador.
            else -> focusSignal.intValue++
        }
    }

    private fun wantsVoice(intent: Intent?): Boolean =
        intent?.action in VOICE_ACTIONS || intent?.getBooleanExtra(EXTRA_VOICE, false) == true

    /**
     * La orden dicha con «Oye Monso, …» no viaja en el Intent (esta pantalla la puede abrir
     * cualquier app): se recoge del propio Monso, y solo si acaba de oírla.
     */
    private fun queryOf(intent: Intent?): String? =
        if (intent?.getBooleanExtra(EXTRA_WAKE, false) == true) (application as MonsoApp).graph.wake.takeCommand() else null

    private fun askToUnlockIfNeeded(fromWakeWord: Boolean) {
        val keyguard = getSystemService(KeyguardManager::class.java) ?: return
        if (!keyguard.isKeyguardLocked) return
        unlocked.value = false
        setShowWhenLocked(true)
        if (fromWakeWord) setTurnScreenOn(true)
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    unlocked.value = true
                }

                override fun onDismissCancelled() = finish()

                override fun onDismissError() = finish()
            },
        )
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    override fun onStart() {
        super.onStart()
        (application as MonsoApp).graph.assistant.overApp = true
    }

    override fun onStop() {
        (application as MonsoApp).graph.assistant.overApp = false
        super.onStop()
    }

    override fun requestHomeRole() {
        SystemActions.openHomeSettings(this)
    }

    override fun askPermissions(permissions: Array<String>) {
        runCatching { permissionRequest.launch(permissions) }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, android.R.anim.fade_out)
    }

    companion object {
        const val EXTRA_VOICE = "voice"
        /** Abierta al oír «Oye Monso». */
        const val EXTRA_WAKE = "wake"
        private val VOICE_ACTIONS = setOf(Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND, "android.intent.action.VOICE_ASSIST")
    }
}

@androidx.compose.runtime.Composable
private fun LockedHint() {
    val c = LocalMonso.current
    Box(Modifier.fillMaxSize().background(ComposeColor.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.BottomCenter) {
        T("Desbloquea el móvil para hablar con Monso", size = 15.sp, color = c.paper, modifier = Modifier.padding(bottom = 64.dp))
    }
}
