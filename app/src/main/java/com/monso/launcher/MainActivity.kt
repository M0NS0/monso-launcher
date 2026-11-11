package com.monso.launcher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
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

    private val exportRequest = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        val ok = runCatching {
            contentResolver.openOutputStream(uri)?.use { it.write(vm.exportConfig().toByteArray(Charsets.UTF_8)) } != null
        }.getOrDefault(false)
        vm.toast(if (ok) "Copia guardada" else "No se ha podido guardar la copia")
    }

    private val importRequest = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val text = runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        vm.toast(if (text != null && vm.importConfig(text)) "Configuración restaurada" else "Ese archivo no es una copia de Monso")
    }

    /** Widget que se está añadiendo mientras Android pide permiso o se configura. */
    private var pendingWidget: Pair<Int, AppWidgetProviderInfo>? = null

    private val bindRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val (id, info) = pendingWidget ?: return@registerForActivityResult
        if (result.resultCode == RESULT_OK) {
            configureOrAdd(id, info)
        } else {
            vm.widgets.delete(id)
            pendingWidget = null
        }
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

    override fun onStart() {
        super.onStart()
        vm.widgets.startListening()
    }

    override fun onStop() {
        super.onStop()
        vm.widgets.stopListening()
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    override fun addWidget(provider: AppWidgetProviderInfo) {
        val id = vm.widgets.allocate()
        pendingWidget = id to provider
        if (vm.widgets.bindIfAllowed(id, provider)) {
            configureOrAdd(id, provider)
        } else {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, provider.profile)
            runCatching { bindRequest.launch(intent) }.onFailure {
                vm.widgets.delete(id)
                pendingWidget = null
                vm.toast("No se ha podido añadir el widget")
            }
        }
    }

    override fun exportConfig() {
        // Con la fecha en el nombre, para que una copia nueva no pise a la anterior.
        runCatching { exportRequest.launch("monso-configuracion-${java.time.LocalDate.now()}.json") }
    }

    override fun importConfig() {
        runCatching { importRequest.launch(arrayOf("application/json", "text/plain", "*/*")) }
    }

    private fun configureOrAdd(id: Int, info: AppWidgetProviderInfo) {
        if (vm.widgets.needsConfiguration(info) && vm.widgets.startConfiguration(this, id, REQUEST_CONFIGURE)) return
        vm.addWidgetToSpace(id)
        pendingWidget = null
    }

    @Deprecated("La configuración de widgets del sistema todavía usa onActivityResult")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CONFIGURE) return
        val (id, _) = pendingWidget ?: return
        if (resultCode == RESULT_OK) vm.addWidgetToSpace(id) else vm.widgets.delete(id)
        pendingWidget = null
    }

    private companion object {
        const val REQUEST_CONFIGURE = 7301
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
