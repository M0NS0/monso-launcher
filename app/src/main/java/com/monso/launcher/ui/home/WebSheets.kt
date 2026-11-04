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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monso.launcher.data.config.WebLink
import com.monso.launcher.data.config.WebLinks
import com.monso.launcher.ui.sheets.BottomCard
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.LocalMonsoType
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.T

@Composable
private fun Field(value: String, hint: String, keyboard: KeyboardOptions, onChange: (String) -> Unit, onDone: () -> Unit) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, c.line, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (value.isEmpty()) T(hint, size = 15.sp, color = c.muted, maxLines = 1)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = c.paper, fontSize = 15.sp, fontFamily = t.ui),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = keyboard,
            keyboardActions = KeyboardActions(onDone = { onDone() }, onGo = { onDone() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Añadir (o cambiar, con [editing]) un acceso a una web en el inicio, sin pasar por Chrome: las de Google con un toque,
 * o cualquiera escribiendo su dirección.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddWebSheet(editing: WebLink? = null, onSave: (name: String, address: String) -> Boolean, onDismiss: () -> Unit) {
    val c = LocalMonso.current
    var name by remember { mutableStateOf(editing?.name.orEmpty()) }
    var address by remember { mutableStateOf(editing?.url?.removePrefix("https://").orEmpty()) }
    var error by remember { mutableStateOf(false) }
    fun save() {
        if (onSave(name, address)) onDismiss() else error = true
    }
    BottomCard(onDismiss) {
        Label(if (editing != null) "Cambiar la web" else "Añadir una web al inicio", color = c.accent)
        if (editing == null) {
            T("Las de Google, con un toque:", size = 13.sp, color = c.muted, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WebLinks.GOOGLE.forEach { (label, url) ->
                    Pill(label, selected = address == url.removePrefix("https://"), glyph = "globe") {
                        name = label
                        address = url.removePrefix("https://")
                        error = false
                    }
                }
            }
            T("O cualquier otra:", size = 13.sp, color = c.muted, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
        } else {
            Spacer(Modifier.height(12.dp))
        }
        Field(
            value = address,
            hint = "Dirección: elpais.com, drive.google.com…",
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, autoCorrectEnabled = false),
            onChange = {
                address = it.take(300)
                error = false
            },
            onDone = {},
        )
        Spacer(Modifier.height(8.dp))
        Field(
            value = name,
            hint = WebLinks.normalize(address)?.let { "Nombre (si no, «${WebLinks.nameFor(it)}»)" } ?: "Nombre",
            keyboard = KeyboardOptions(imeAction = ImeAction.Done),
            onChange = { name = it.take(30) },
            onDone = { save() },
        )
        if (error) T("Esa dirección no parece una web.", size = 13.sp, color = c.accent, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(16.dp))
        val ready = WebLinks.normalize(address) != null
        val button = RoundedCornerShape(26.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(button)
                .background(if (ready) c.accent else c.ink3)
                .clickable { save() },
            contentAlignment = Alignment.Center,
        ) {
            T(if (editing != null) "Guardar" else "Añadir al inicio", size = 16.sp, weight = FontWeight.SemiBold, color = if (ready) c.onAccent else c.muted)
        }
    }
}

/** Al mantener pulsada una web del inicio: cambiarla o quitarla. */
@Composable
fun WebActionsSheet(link: WebLink, onOpen: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalMonso.current
    BottomCard(onDismiss) {
        Label("Web", color = c.accent)
        T(link.name, size = 20.sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        T(WebLinks.hostOf(link.url), size = 13.sp, color = c.muted)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Abrir", selected = true, glyph = "globe") {
                onOpen()
                onDismiss()
            }
            Pill("Cambiar", glyph = "edit", onClick = onEdit)
            Pill("Quitar", glyph = "trash") {
                onRemove()
                onDismiss()
            }
        }
    }
}
