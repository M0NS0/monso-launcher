package com.monso.launcher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monso.launcher.data.config.Goal
import com.monso.launcher.data.config.GoalRoutine
import com.monso.launcher.ui.sheets.BottomCard
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.LocalMonsoType
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.T
import com.monso.launcher.wellbeing.GoalPlan
import kotlinx.coroutines.delay

/** Cuándo se repite un objetivo: solo hoy (null), cada día, entre semana, los fines de semana o los días que se elijan. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RepeatChoice(days: List<Int>?, onChange: (List<Int>?) -> Unit, allowToday: Boolean = true) {
    val c = LocalMonso.current
    var custom by remember { mutableStateOf(days != null && days != GoalPlan.EVERY_DAY && days != GoalPlan.WEEKDAYS && days != GoalPlan.WEEKEND) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (allowToday) Pill("Solo hoy", selected = days == null && !custom) { custom = false; onChange(null) }
        Pill("Cada día", selected = days == GoalPlan.EVERY_DAY && !custom) { custom = false; onChange(GoalPlan.EVERY_DAY) }
        Pill("Entre semana", selected = days == GoalPlan.WEEKDAYS && !custom) { custom = false; onChange(GoalPlan.WEEKDAYS) }
        Pill("Fines de semana", selected = days == GoalPlan.WEEKEND && !custom) { custom = false; onChange(GoalPlan.WEEKEND) }
        Pill("Elegir días", selected = custom) {
            custom = true
            if (days == null) onChange(listOf(java.time.LocalDate.now().dayOfWeek.value))
        }
    }
    if (custom) {
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GoalPlan.INITIALS.forEachIndexed { i, letter ->
                val day = i + 1
                val on = days?.contains(day) == true
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .then(if (on) Modifier.background(c.accent) else Modifier.border(1.dp, c.line, CircleShape))
                        .clickable {
                            val now = days.orEmpty()
                            val next = if (on) now - day else (now + day).sorted()
                            onChange(next.ifEmpty { null })
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    T(letter, size = 14.sp, weight = FontWeight.SemiBold, color = if (on) c.onAccent else c.paper, scale = false)
                }
            }
        }
    }
    if (days != null) {
        T("Se pondrá solo ${GoalPlan.describe(days)}.", size = 12.sp, color = c.muted, modifier = Modifier.padding(top = 8.dp))
    }
}

/**
 * Añadir un objetivo, con el teclado ya abierto, y elegir si es solo para hoy o se repite (antes, el «+» del inicio
 * abría un cuadro en el que no se podía escribir).
 */
@Composable
fun AddGoalSheet(onAdd: (String, List<Int>?) -> Unit, onDismiss: () -> Unit, initialDays: List<Int>? = null) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    var text by remember { mutableStateOf("") }
    var days by remember { mutableStateOf(initialDays) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
    fun add() {
        if (text.isBlank()) return
        onAdd(text.trim(), days)
        onDismiss()
    }
    BottomCard(onDismiss) {
        Label(if (initialDays != null) "Nuevo objetivo fijo" else "Nuevo objetivo", color = c.accent)
        val field = RoundedCornerShape(50)
        Box(
            Modifier
                .padding(top = 12.dp)
                .fillMaxWidth()
                .clip(field)
                .border(1.dp, c.accent, field)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (text.isEmpty()) T("Por ejemplo: estudiar", size = 16.sp, color = c.muted, maxLines = 1)
            BasicTextField(
                value = text,
                onValueChange = { text = it.take(60) },
                singleLine = true,
                textStyle = TextStyle(color = c.paper, fontSize = 16.sp, fontFamily = t.ui),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        Spacer(Modifier.height(14.dp))
        Label("Cuándo")
        Spacer(Modifier.height(8.dp))
        RepeatChoice(days, { days = it }, allowToday = initialDays == null)
        Spacer(Modifier.height(16.dp))
        val button = RoundedCornerShape(26.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(button)
                .background(if (text.isBlank()) c.ink3 else c.accent)
                .clickable { add() },
            contentAlignment = Alignment.Center,
        ) {
            T("Añadir", size = 16.sp, weight = FontWeight.SemiBold, color = if (text.isBlank()) c.muted else c.onAccent)
        }
    }
}

/** Al mantener pulsado un objetivo: quitarlo de hoy, dejar de repetirlo o hacer que se repita. */
@Composable
fun GoalActionsSheet(
    goal: Goal,
    routine: GoalRoutine?,
    onRemoveToday: () -> Unit,
    onStopRepeating: () -> Unit,
    onRepeat: (List<Int>) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalMonso.current
    var days by remember { mutableStateOf(routine?.days) }
    BottomCard(onDismiss) {
        Label(if (routine != null) "Objetivo fijo" else "Objetivo de hoy", color = c.accent)
        T(goal.text, size = 20.sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        if (routine != null) T("Se pone solo ${GoalPlan.describe(routine.days)}.", size = 13.sp, color = c.muted, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(14.dp))
        Label(if (routine != null) "Repetir" else "¿Que se repita?")
        Spacer(Modifier.height(8.dp))
        RepeatChoice(days, { days = it }, allowToday = false)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val chosen = days
            if (chosen != null && chosen != routine?.days) {
                Pill("Guardar", selected = true, glyph = "repeat") {
                    onRepeat(chosen)
                    onDismiss()
                }
            }
            Pill("Quitar de hoy", glyph = "x") {
                onRemoveToday()
                onDismiss()
            }
            if (routine != null) {
                Pill("Dejar de repetir") {
                    onStopRepeating()
                    onDismiss()
                }
            }
        }
    }
}
