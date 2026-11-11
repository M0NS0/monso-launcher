package com.monso.launcher.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.monso.launcher.MonsoApp
import com.monso.launcher.data.apps.AppEntry
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.LocalMonsoType
import com.monso.launcher.ui.theme.T

/** Icono de una app con el estilo elegido: mono, original, dot, letter o none ([label]: el nombre que se ve). */
@Composable
fun AppIcon(app: AppEntry, style: String, size: Dp, modifier: Modifier = Modifier, label: String? = null) {
    val c = LocalMonso.current
    val graph = (LocalContext.current.applicationContext as MonsoApp).graph
    when (style) {
        "none" -> Unit
        "dot" -> {
            val color by produceState(initialValue = c.muted, app) { value = Color(graph.icons.dotColor(app)) }
            Box(modifier.size(size), contentAlignment = Alignment.Center) {
                Box(Modifier.size(size * 0.3f).clip(CircleShape).background(color))
            }
        }
        "letter" -> {
            Box(modifier.size(size).border(1.dp, c.line, CircleShape), contentAlignment = Alignment.Center) {
                // La inicial del nombre que se ve (antes, la del original aunque la hubieras renombrado).
                val shown = label ?: graph.config.current.renamed[app.key] ?: app.label
                T(
                    shown.trim().take(1).uppercase(),
                    size = (size.value * 0.42f).sp,
                    family = LocalMonsoType.current.dot,
                    weight = FontWeight.Bold,
                    scale = false,
                )
            }
        }
        else -> {
            val px = with(LocalDensity.current) { size.roundToPx() }
            val tint = c.paper.toArgb()
            val pack = LocalMonsoType.current.iconPack
            // Con la app entera como clave: al actualizarse, se pide su icono otra vez (el nuevo).
            val bitmap by produceState<Bitmap?>(graph.icons.peek(app, style, px, tint, pack), app, style, px, tint, pack) {
                value = graph.icons.icon(app, style, px, tint, pack)
            }
            val ring = if (style == "mono") Modifier.border(1.dp, c.line, CircleShape) else Modifier
            Box(modifier.size(size).then(ring), contentAlignment = Alignment.Center) {
                bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.size(size)) }
            }
        }
    }
}
