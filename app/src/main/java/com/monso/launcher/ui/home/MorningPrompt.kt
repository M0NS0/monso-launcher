package com.monso.launcher.ui.home

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monso.launcher.data.config.Goal
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.LocalMonsoType
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.StitchChip
import com.monso.launcher.ui.theme.T
import com.monso.launcher.ui.theme.monsoSurface

/** Con el primer vistazo del día: «¿Qué quieres conseguir hoy?». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MorningPrompt(goals: List<Goal>, onAdd: (String) -> Unit, onToggle: (Goal) -> Unit, onDone: () -> Unit, onLater: () -> Unit) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    var text by remember { mutableStateOf("") }
    // Tocar fuera o «atrás» lo deja para luego: si tienes prisa, no te bloquea el inicio.
    BackHandler(onBack = onLater)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f))
            .clickable(interactionSource = null, indication = null, onClick = onLater)
            .windowInsetsPadding(WindowInsets.systemBars)
            .imePadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val shape = RoundedCornerShape(26.dp)
        Column(
            Modifier
                .padding(16.dp)
                .fillMaxWidth()
                .clip(shape)
                .clickable(interactionSource = null, indication = null) {}
                .monsoSurface(c.ink2)
                .border(1.dp, c.line, shape)
                .padding(22.dp),
        ) {
            Label("Buenos días", color = c.accent)
            BasicText(
                "¿Qué quieres conseguir hoy?",
                style = TextStyle(color = c.paper, fontFamily = t.clock, fontWeight = FontWeight.Medium, fontSize = 34.sp, lineHeight = 36.sp),
                modifier = Modifier.padding(top = 8.dp),
            )
            val pending = goals.filterNot { it.done }
            if (pending.isNotEmpty()) {
                T("Te quedan de antes:", size = 13.sp, color = c.muted, modifier = Modifier.padding(top = 12.dp))
                FlowRow(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    goals.forEach { goal -> StitchChip(goal.text, goal.done, onClick = { onToggle(goal) }, onLongClick = {}) }
                }
            } else if (goals.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    goals.forEach { goal -> StitchChip(goal.text, goal.done, onClick = { onToggle(goal) }, onLongClick = {}) }
                }
            }
            val field = RoundedCornerShape(50)
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(field)
                        .border(1.dp, c.accent, field)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                ) {
                    if (text.isEmpty()) T("Por ejemplo: salir a correr", size = 15.sp, color = c.muted, maxLines = 1)
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it.take(50) },
                        singleLine = true,
                        textStyle = TextStyle(color = c.paper, fontSize = 15.sp, fontFamily = t.ui),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            if (text.isNotBlank()) onAdd(text)
                            text = ""
                        }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Pill("Añadir", accent = true) {
                    if (text.isNotBlank()) onAdd(text)
                    text = ""
                }
            }
            Spacer(Modifier.height(16.dp))
            val button = RoundedCornerShape(26.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(button)
                    .background(c.accent)
                    .clickable {
                        if (text.isNotBlank()) onAdd(text)
                        onDone()
                    },
                contentAlignment = Alignment.Center,
            ) {
                T(if (goals.isEmpty() && text.isBlank()) "Hoy no, gracias" else "Listo", size = 16.sp, weight = FontWeight.SemiBold, color = c.onAccent)
            }
            T(
                "Te los recordaré a lo largo del día, sin agobiar.",
                size = 12.sp,
                color = c.muted,
                modifier = Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally),
            )
        }
    }
}
