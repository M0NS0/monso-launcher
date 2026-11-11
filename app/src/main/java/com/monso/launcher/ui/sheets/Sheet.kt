package com.monso.launcher.ui.sheets

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

/**
 * Cierra la hoja en la que se está con su animación (bajando), en vez de quitarla de golpe. Lo usan los botones de
 * «Cerrar» de dentro de cada hoja; fuera de una hoja es null.
 */
val LocalSheetDismiss = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Hoja que sube desde abajo, con fondo oscurecido. Se cierra tocando fuera, con el asa o deslizando hacia abajo desde
 * cualquier parte de su contenido cuando está arriba del todo (en HyperOS el gesto de «atrás» no siempre llega a otro
 * launcher), y al cerrarse baja en vez de desaparecer de golpe.
 */
@Composable
fun SheetScaffold(
    onDismiss: () -> Unit,
    heightFraction: Float = 0.94f,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalMonso.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    var shown by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val progress by animateFloatAsState(
        if (shown && !closing) 1f else 0f,
        animationSpec = tween(if (closing) 200 else 260),
        label = "sheet",
    )
    var drag by remember { mutableFloatStateOf(0f) }
    val close: () -> Unit = remember {
        {
            if (!closing) {
                closing = true
                scope.launch {
                    delay(210)
                    dismiss()
                }
            }
        }
    }
    val limit = with(density) { 110.dp.toPx() }
    fun settle(velocity: Float) {
        if (drag > limit || (drag > 0f && velocity > 1800f)) {
            close()
        } else if (drag > 0f) {
            scope.launch { animate(drag, 0f, animationSpec = spring()) { value, _ -> drag = value } }
        }
    }
    // Deslizar hacia abajo cuando la lista ya está arriba del todo baja la hoja con el dedo; al soltar, se cierra si
    // ha bajado bastante (o rápido) y si no, vuelve a su sitio.
    val pullToClose = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && drag > 0f && available.y < 0f) {
                    val used = maxOf(available.y, -drag)
                    drag += used
                    return Offset(0f, used)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f && !closing) {
                    drag += available.y
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drag <= 0f) return Velocity.Zero
                settle(available.y)
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (drag > 0f && !closing) settle(0f)
                return Velocity.Zero
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress }
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(interactionSource = null, indication = null, onClick = close),
        )
        val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(heightFraction)
                .graphicsLayer { translationY = (1f - progress) * size.height + drag }
                .nestedScroll(pullToClose)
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
                        var velocity = 0f
                        var lastTime = 0L
                        detectVerticalDragGestures(
                            onDragStart = {
                                velocity = 0f
                                lastTime = 0L
                            },
                            onDragEnd = { settle(velocity) },
                            onDragCancel = { settle(0f) },
                        ) { change, amount ->
                            val t = change.uptimeMillis
                            if (lastTime > 0L && t > lastTime) velocity = amount / (t - lastTime) * 1000f
                            lastTime = t
                            drag = (drag + amount).coerceAtLeast(0f)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width = 42.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(c.line))
            }
            CompositionLocalProvider(LocalSheetDismiss provides close) {
                content()
            }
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
