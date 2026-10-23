package com.monso.launcher.ui.sheets

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monso.launcher.data.config.LauncherConfig
import com.monso.launcher.system.SystemActions
import com.monso.launcher.ui.LauncherViewModel
import com.monso.launcher.ui.LocalHost
import com.monso.launcher.ui.theme.Glyph
import com.monso.launcher.ui.theme.Glyphs
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.LocalMonsoType
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.T

val INFO_PERMISSIONS = arrayOf(
    Manifest.permission.READ_CALENDAR,
    Manifest.permission.READ_CONTACTS,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

fun granted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/** Primera pantalla: tres pasos para que Monso funcione como pantalla de inicio. */
@Composable
fun Onboarding(vm: LauncherViewModel, cfg: LauncherConfig) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    val context = LocalContext.current
    val host = LocalHost.current
    val tick by vm.permissionTick.collectAsStateWithLifecycle()
    val isHome = remember(tick) { SystemActions.isDefaultLauncher(context) }
    val notifications = remember(tick) { SystemActions.notificationAccess(context) }
    val info = remember(tick) { INFO_PERMISSIONS.all { granted(context, it) } }

    Box(Modifier.fillMaxSize().background(c.ink)) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Spacer(Modifier.height(36.dp))
            Label("Bienvenida")
            BasicText(
                "Monso",
                style = TextStyle(color = c.paper, fontFamily = t.clock, fontWeight = FontWeight.Light, fontSize = 76.sp),
            )
            T(
                "Tu pantalla de inicio: lo importante a la vista y menos distracciones.",
                size = 17.sp,
                color = c.muted,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(30.dp))

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Step(
                    number = 1,
                    title = "Pantalla de inicio",
                    text = "Haz que el botón de inicio abra Monso.",
                    done = isHome,
                    action = "Usar Monso",
                ) { host?.requestHomeRole() }
                Step(
                    number = 2,
                    title = "Notificaciones",
                    text = "Para ver los avisos bajo cada app y el resumen de lo importante.",
                    done = notifications,
                    action = "Dar acceso",
                ) { SystemActions.openNotificationAccess(context) }
                if (!notifications) {
                    Column(Modifier.padding(horizontal = 6.dp)) {
                        T(
                            "Si Android dice que es un ajuste restringido: abre la información de Monso, toca ⋮ arriba a la derecha y «Permitir ajustes restringidos». Después vuelve a dar el acceso.",
                            size = 12.sp,
                            color = c.muted,
                        )
                        Row(Modifier.padding(top = 8.dp)) {
                            Pill("Información de Monso", glyph = "info") { SystemActions.openAppDetails(context) }
                        }
                    }
                }
                Step(
                    number = 3,
                    title = "Agenda, contactos y tiempo",
                    text = "Tu próximo evento, buscar contactos y el tiempo de tu zona.",
                    done = info,
                    action = "Permitir",
                ) { host?.askPermissions(INFO_PERMISSIONS) }
            }

            Spacer(Modifier.height(30.dp))
            val shape = RoundedCornerShape(28.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(shape)
                    .background(c.accent)
                    .clickable { vm.completeOnboarding() },
                contentAlignment = Alignment.Center,
            ) {
                T("Empezar", size = 17.sp, weight = FontWeight.SemiBold, color = c.onAccent)
            }
            T(
                "Puedes cambiar todo esto después en Personalizar.",
                size = 13.sp,
                color = c.muted,
                modifier = Modifier.padding(top = 12.dp, bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun Step(
    number: Int,
    title: String,
    text: String,
    done: Boolean,
    action: String,
    onAction: () -> Unit,
) {
    val c = LocalMonso.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, if (done) c.line else c.accent.copy(alpha = 0.55f), shape)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .then(if (done) Modifier.background(c.accent) else Modifier.border(1.dp, c.line, CircleShape)),
                contentAlignment = Alignment.Center,
            ) {
                if (done) {
                    Glyph(Glyphs.get("check"), c.onAccent, 16.dp)
                } else {
                    T(number.toString(), size = 13.sp, weight = FontWeight.Bold, family = LocalMonsoType.current.dot, scale = false)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                T(title, size = 16.sp, weight = FontWeight.SemiBold)
                T(text, size = 13.sp, color = c.muted)
            }
            Spacer(Modifier.width(8.dp))
            if (done) {
                Label("Hecho", color = c.accent)
            } else {
                Pill(action, accent = true, onClick = onAction)
            }
        }
    }
}
