package com.monso.launcher.ui.sheets

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.monsoSurface

/** Hoja que sube desde abajo, con fondo oscurecido y asa para cerrarla deslizando. */
@Composable
fun SheetScaffold(
    onDismiss: () -> Unit,
    heightFraction: Float = 0.94f,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalMonso.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val progress by animateFloatAsState(if (shown) 1f else 0f, animationSpec = tween(260), label = "sheet")
    var drag by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress }
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(interactionSource = null, indication = null, onClick = onDismiss),
        )
        val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(heightFraction)
                .graphicsLayer { translationY = (1f - progress) * size.height + drag }
                .clip(shape)
                .monsoSurface(c.ink2)
                .border(1.dp, c.line, shape)
                .clickable(interactionSource = null, indication = null) {}
                .windowInsetsPadding(WindowInsets.navigationBars)
                .imePadding(),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .pointerInput(Unit) {
                        val limit = 90.dp.toPx()
                        detectVerticalDragGestures(
                            onDragEnd = { if (drag > limit) onDismiss() else drag = 0f },
                            onDragCancel = { drag = 0f },
                        ) { _, amount -> drag = (drag + amount).coerceAtLeast(0f) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width = 42.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(c.line))
            }
            content()
        }
    }
}

/**
 * Tarjeta pequeña abajo, encima del teclado si sale (para escribir algo corto o elegir entre pocas cosas). Tocar fuera
 * o «atrás» la cierra.
 */
@Composable
fun BottomCard(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalMonso.current
    BackHandler(onBack = onDismiss)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(interactionSource = null, indication = null, onClick = onDismiss)
            .windowInsetsPadding(WindowInsets.systemBars)
            .imePadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val shape = RoundedCornerShape(26.dp)
        Column(
            Modifier
                .padding(12.dp)
                .fillMaxWidth()
                .clip(shape)
                .clickable(interactionSource = null, indication = null) {}
                .monsoSurface(c.ink2)
                .border(1.dp, c.line, shape)
                .padding(20.dp),
            content = content,
        )
    }
}
