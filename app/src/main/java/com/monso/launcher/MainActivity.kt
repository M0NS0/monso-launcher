package com.monso.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monso.launcher.system.SystemActions
import com.monso.launcher.ui.LauncherHost
import com.monso.launcher.ui.LauncherViewModel
import com.monso.launcher.ui.LocalHost
import com.monso.launcher.ui.home.HomeScreen
import com.monso.launcher.ui.sheets.Onboarding
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.MonsoTheme

class MainActivity : ComponentActivity(), LauncherHost {
    private val vm: LauncherViewModel by viewModels()

    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.onPermissionsChanged()
    }

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.onPermissionsChanged()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // En la pantalla de inicio, «atrás» no cierra nada salvo las capas abiertas.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })
        setContent {
            val cfg by vm.config.collectAsStateWithLifecycle()
            MonsoTheme(cfg.look) {
                val colors = LocalMonso.current
                SideEffect {
                    val bars = WindowCompat.getInsetsController(window, window.decorView)
                    bars.isAppearanceLightStatusBars = colors.light
                    bars.isAppearanceLightNavigationBars = colors.light
                }
                CompositionLocalProvider(LocalHost provides this) {
                    if (cfg.onboardingDone) HomeScreen(vm, cfg) else Onboarding(vm, cfg)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) vm.onHomePressed()
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    override fun requestHomeRole() {
        val intent = SystemActions.homeRoleIntent(this)
        val launched = intent != null && runCatching { roleRequest.launch(intent) }.isSuccess
        if (!launched) SystemActions.openHomeSettings(this)
    }

    override fun askPermissions(permissions: Array<String>) {
        runCatching { permissionRequest.launch(permissions) }
    }
}
