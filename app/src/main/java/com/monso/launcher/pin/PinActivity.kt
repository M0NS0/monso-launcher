package com.monso.launcher.pin

import android.appwidget.AppWidgetManager
import android.content.pm.LauncherApps
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monso.launcher.ui.LauncherViewModel
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.MonsoTheme
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.T

/**
 * Cuando otra app pide «Añadir a la pantalla de inicio» (un chat de WhatsApp, una web, un widget),
 * Android se lo pregunta al launcher. Los accesos quedan en el menú de su app (mantener pulsada)
 * y los widgets, en el espacio actual.
 */
class PinActivity : ComponentActivity() {
    private val vm: LauncherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val launcherApps = getSystemService(LauncherApps::class.java)
        val request = runCatching { launcherApps?.getPinItemRequest(intent) }.getOrNull()
        if (request == null || !request.isValid) {
            finish()
            return
        }
        val density = resources.displayMetrics.densityDpi
        val item: PinItem = when (request.requestType) {
            LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT -> {
                val info = request.shortcutInfo
                if (info == null) {
                    finish()
                    return
                }
                PinItem(
                    title = (info.shortLabel ?: info.longLabel ?: "Acceso directo").toString(),
                    subtitle = "Aparecerá al mantener pulsada ${appLabel(info.`package`)}.",
                    icon = runCatching { launcherApps?.getShortcutIconDrawable(info, density)?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull(),
                    widget = false,
                )
            }
            LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET -> {
                val provider = request.getAppWidgetProviderInfo(this)
                if (provider == null) {
                    finish()
                    return
                }
                PinItem(
                    title = provider.loadLabel(packageManager).toString(),
                    subtitle = "Widget de ${appLabel(provider.provider.packageName)}. Se añadirá al espacio que tengas abierto.",
                    icon = runCatching { provider.loadIcon(this, density)?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull(),
                    widget = true,
                )
            }
            else -> {
                finish()
                return
            }
        }
        setContent {
            val cfg by vm.config.collectAsStateWithLifecycle()
            MonsoTheme(cfg.look) {
                PinDialog(
                    item = item,
                    onAccept = {
                        val ok = if (item.widget) {
                            val id = vm.widgets.allocate()
                            val accepted = runCatching {
                                request.accept(Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, id) })
                            }.getOrDefault(false)
                            if (accepted) vm.addWidgetToSpace(id) else vm.widgets.delete(id)
                            accepted
                        } else {
                            runCatching { request.accept() }.getOrDefault(false)
                        }
                        Toast.makeText(this, if (ok) "Añadido a Monso" else "No se ha podido añadir", Toast.LENGTH_SHORT).show()
                        finish()
                    },
                    onCancel = { finish() },
                )
            }
        }
    }

    private fun appLabel(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault("su app")

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, android.R.anim.fade_out)
    }
}

private data class PinItem(val title: String, val subtitle: String, val icon: ImageBitmap?, val widget: Boolean)

@Composable
private fun PinDialog(item: PinItem, onAccept: () -> Unit, onCancel: () -> Unit) {
    val c = LocalMonso.current
    Box(
        Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f))
            .clickable(interactionSource = null, indication = null, onClick = onCancel)
            .windowInsetsPadding(WindowInsets.systemBars),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val shape = RoundedCornerShape(26.dp)
        Column(
            Modifier
                .padding(16.dp)
                .fillMaxWidth()
                .clip(shape)
                .clickable(interactionSource = null, indication = null) {}
                .background(c.ink2)
                .border(1.dp, c.line, shape)
                .padding(22.dp),
        ) {
            Label(if (item.widget) "Añadir widget" else "Añadir acceso", color = c.accent)
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (item.icon != null) {
                    Image(item.icon, contentDescription = null, modifier = Modifier.size(44.dp).clip(CircleShape))
                    Spacer(Modifier.width(14.dp))
                }
                T(item.title, size = 22.sp, maxLines = 2)
            }
            T(item.subtitle, size = 14.sp, color = c.muted, modifier = Modifier.padding(top = 10.dp))
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                Pill("Cancelar", onClick = onCancel)
                Pill("Añadir", selected = true, onClick = onAccept)
            }
        }
    }
}
