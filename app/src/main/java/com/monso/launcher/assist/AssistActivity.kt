package com.monso.launcher.assist

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monso.launcher.system.SystemActions
import com.monso.launcher.ui.LauncherHost
import com.monso.launcher.ui.LauncherViewModel
import com.monso.launcher.ui.LocalHost
import com.monso.launcher.ui.sheets.MonsoSheet
import com.monso.launcher.ui.theme.MonsoTheme

/**
 * Monso encima de cualquier app: se abre manteniendo el botón de encendido (si Monso es el
 * asistente predeterminado), con el botón de los ajustes rápidos o desde un acceso directo.
 */
class AssistActivity : ComponentActivity(), LauncherHost {
    private val vm: LauncherViewModel by viewModels()

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.onPermissionsChanged()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val voice = intent?.action in VOICE_ACTIONS || intent?.getBooleanExtra(EXTRA_VOICE, false) == true
        setContent {
            val cfg by vm.config.collectAsStateWithLifecycle()
            val apps by vm.apps.collectAsStateWithLifecycle()
            MonsoTheme(cfg.look) {
                CompositionLocalProvider(LocalHost provides this) {
                    Box(Modifier.fillMaxSize()) {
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
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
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
        private val VOICE_ACTIONS = setOf(Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND, "android.intent.action.VOICE_ASSIST")
    }
}
