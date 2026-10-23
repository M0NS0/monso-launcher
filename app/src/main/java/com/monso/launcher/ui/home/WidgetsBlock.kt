package com.monso.launcher.ui.home

import android.appwidget.AppWidgetHostView
import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.monso.launcher.ui.sheets.SheetScaffold
import com.monso.launcher.ui.theme.Choice
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.T
import com.monso.launcher.widgets.WidgetRepository

/** Widgets de otras apps puestos en el espacio activo. Mantén pulsado uno para cambiarlo. */
@Composable
fun WidgetsBlock(
    ids: List<Int>,
    heights: Map<Int, Int>,
    repo: WidgetRepository,
    onMenu: (Int) -> Unit,
    bounds: MutableMap<Int, Rect>,
) {
    val density = LocalDensity.current
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ids.forEach { id ->
            key(id) {
                val info = remember(id) { repo.info(id) }
                if (info != null) {
                    val defaultDp = with(density) { info.minHeight.toDp().value }.toInt().coerceIn(72, 220)
                    val heightDp = (heights[id] ?: defaultDp).coerceIn(64, 360)
                    BoxWithConstraints(
                        Modifier
                            .fillMaxWidth()
                            .height(heightDp.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .onGloballyPositioned { bounds[id] = it.boundsInRoot() },
                    ) {
                        val widthDp = maxWidth.value
                        AndroidView(
                            factory = { ctx -> repo.createView(ctx, id) { onMenu(id) } ?: View(ctx) },
                            modifier = Modifier.fillMaxSize(),
                            update = { v -> if (v is AppWidgetHostView) repo.updateSize(v, widthDp, heightDp.toFloat()) },
                        )
                    }
                }
            }
        }
    }
}

/** Opciones de un widget: altura, orden y quitarlo. */
@Composable
fun WidgetMenu(id: Int, height: Int?, onHeight: (Int) -> Unit, onMove: (Int) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalMonso.current
    SheetScaffold(onDismiss = onDismiss, heightFraction = 0.42f) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            T("Widget", size = 18.sp)
            Spacer(Modifier.height(14.dp))
            Label("Altura")
            Spacer(Modifier.height(8.dp))
            Choice(listOf(96 to "Baja", 150 to "Media", 210 to "Alta", 280 to "Muy alta"), height ?: -1) { onHeight(it) }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill("Subir", glyph = "up") { onMove(-1) }
                Spacer(Modifier.width(6.dp))
                Pill("Bajar", glyph = "down") { onMove(1) }
                Spacer(Modifier.weight(1f))
                Pill("Quitar", accent = true, glyph = "trash", onClick = onRemove)
            }
            T(
                "Para añadir otro, mantén pulsada una app y elige «Widget».",
                size = 12.sp,
                color = c.muted,
                modifier = Modifier.padding(top = 14.dp),
            )
        }
    }
}
