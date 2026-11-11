package com.monso.launcher.ui.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.monso.launcher.ui.theme.Glyph
import com.monso.launcher.ui.theme.Glyphs
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.T

/** La batería de ahora: nivel (0–100), si está cargando y cuántos minutos le quedan para llenarse (si Android lo sabe). */
data class BatteryNow(val level: Int, val charging: Boolean, val minutesToFull: Int?)

/** Sigue la batería mientras el inicio está a la vista (Android avisa con cada cambio de nivel o de cargador). */
@Composable
fun rememberBattery(enabled: Boolean): State<BatteryNow?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<BatteryNow?>(null) }
    DisposableEffect(enabled) {
        if (!enabled) {
            state.value = null
            return@DisposableEffect onDispose { }
        }
        val manager = context.getSystemService(BatteryManager::class.java)
        fun read(intent: Intent?) {
            intent ?: return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = plugged || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            val remaining = if (charging) runCatching { manager?.computeChargeTimeRemaining() ?: -1L }.getOrDefault(-1L) else -1L
            state.value = BatteryNow(
                level = if (level < 0) -1 else level * 100 / scale,
                charging = charging,
                minutesToFull = if (remaining > 0) ((remaining + 59_999L) / 60_000L).toInt() else null,
            )
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) = read(intent)
        }
        // Es un aviso «pegajoso»: al apuntarse llega ya el estado de ahora.
        val sticky = runCatching {
            ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        read(sticky.getOrNull())
        onDispose { if (sticky.isSuccess) runCatching { context.unregisterReceiver(receiver) } }
    }
    return state
}

/** Un dato de la línea de estado: icono y texto; [warn] lo pinta con el acento (batería baja). */
data class StatusItem(val glyph: String, val text: String, val warn: Boolean = false, val onClick: (() -> Unit)? = null)

/**
 * Bajo el reloj, solo cuando hay algo que contar: la próxima alarma, si va a llover hoy y la batería si está
 * cargando o baja. Tocar la alarma abre el Reloj; la lluvia, el tiempo.
 */
@Composable
fun StatusLine(items: List<StatusItem>) {
    if (items.isEmpty()) return
    val c = LocalMonso.current
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val color: Color = if (item.warn) c.accent else c.muted
            val click = item.onClick
            Row(
                if (click != null) {
                    Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = click)
                } else {
                    Modifier
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(Glyphs.get(item.glyph), color, 14.dp)
                Spacer(Modifier.width(5.dp))
                T(item.text, size = 13.sp, color = if (item.warn) c.accent else c.paper, maxLines = 1)
            }
        }
    }
}
