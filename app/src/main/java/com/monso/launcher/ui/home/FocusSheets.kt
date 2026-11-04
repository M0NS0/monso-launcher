package com.monso.launcher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monso.launcher.ui.sheets.BottomCard
import com.monso.launcher.ui.sheets.DurationPicker
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.T
import com.monso.launcher.ui.theme.ToggleRow
import com.monso.launcher.wellbeing.formatMinutes
import java.time.LocalTime

/** «hasta las 17:45». */
private fun untilText(minutes: Int): String {
    val end = LocalTime.now().plusMinutes(minutes.toLong())
    return "hasta las %02d:%02d".format(end.hour, end.minute)
}

/** Al entrar en Concentración: cuánto tiempo (las típicas o − y + de 5 en 5, hasta 12 horas). */
@Composable
fun FocusStartSheet(
    defaultMinutes: Int,
    dnd: Boolean,
    onDnd: (Boolean) -> Unit,
    onStart: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalMonso.current
    var minutes by remember { mutableIntStateOf(defaultMinutes.coerceIn(5, 12 * 60)) }
    BottomCard(onDismiss) {
        Label("Concentración", color = c.accent)
        T("¿Cuánto tiempo?", size = 24.sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
        DurationPicker(minutes) { minutes = it }
        T(untilText(minutes).replaceFirstChar { it.uppercaseChar() }, size = 13.sp, color = c.muted, modifier = Modifier.padding(top = 6.dp))
        ToggleRow("Silenciar el móvil", dnd, "No molestar del sistema mientras dure") { onDnd(it) }
        Spacer(Modifier.height(8.dp))
        val button = RoundedCornerShape(26.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(button)
                .background(c.accent)
                .clickable {
                    onStart(minutes)
                    onDismiss()
                },
            contentAlignment = Alignment.Center,
        ) {
            T("Empezar · ${formatMinutes(minutes)}", size = 16.sp, weight = FontWeight.SemiBold, color = c.onAccent)
        }
    }
}

/** Con la concentración en marcha: alargarla, acortarla o terminarla. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusActiveSheet(minutesLeft: Int, onExtend: (Int) -> Unit, onEnd: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalMonso.current
    BottomCard(onDismiss) {
        Label("Concentración", color = c.accent)
        T("Quedan ${formatMinutes(minutesLeft)}", size = 24.sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        T(untilText(minutesLeft).replaceFirstChar { it.uppercaseChar() }, size = 13.sp, color = c.muted)
        Spacer(Modifier.height(14.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("+15 min", glyph = "plus") { onExtend(15) }
            Pill("+30 min", glyph = "plus") { onExtend(30) }
            Pill("+1 h", glyph = "plus") { onExtend(60) }
            if (minutesLeft > 15) Pill("−15 min", glyph = "minus") { onExtend(-15) }
        }
        Spacer(Modifier.height(16.dp))
        val button = RoundedCornerShape(26.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(button)
                .border(1.dp, c.accent, button)
                .clickable {
                    onEnd()
                    onDismiss()
                },
            contentAlignment = Alignment.Center,
        ) {
            T("Terminar ahora", size = 16.sp, weight = FontWeight.SemiBold, color = c.accent)
        }
    }
}
