package com.monso.launcher.ui.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.dp
import kotlin.math.abs

enum class SwipeDir { Up, Down, Left, Right }

/** Lo comparten los gestos de la pantalla y las filas que tienen su propia pulsación larga. */
class GestureCoordinator {
    @Volatile
    var childLongPressed: Boolean = false
}

/**
 * Gestos de la pantalla de inicio: deslizar en las cuatro direcciones, dos dedos a los lados
 * y mantener pulsado en una zona vacía. Los toques simples los atienden los elementos de debajo.
 */
fun Modifier.homeGestures(
    coordinator: GestureCoordinator,
    enabled: () -> Boolean,
    onSwipe: (SwipeDir) -> Unit,
    onTwoFinger: (Float) -> Unit,
    onLongPress: () -> Unit,
    excluded: (Offset) -> Boolean = { false },
    onDoubleTap: () -> Unit = {},
): Modifier = composed {
    // Los gestos se instalan una vez; así siempre llaman a la versión más reciente de cada acción.
    val isEnabled by rememberUpdatedState(enabled)
    val swipe by rememberUpdatedState(onSwipe)
    val twoFinger by rememberUpdatedState(onTwoFinger)
    val longPress by rememberUpdatedState(onLongPress)
    val isExcluded by rememberUpdatedState(excluded)
    val doubleTap by rememberUpdatedState(onDoubleTap)
    homeGestureInput(coordinator, { isEnabled() }, { swipe(it) }, { twoFinger(it) }, { longPress() }, { isExcluded(it) }, { doubleTap() })
}

private fun Modifier.homeGestureInput(
    coordinator: GestureCoordinator,
    enabled: () -> Boolean,
    onSwipe: (SwipeDir) -> Unit,
    onTwoFinger: (Float) -> Unit,
    onLongPress: () -> Unit,
    excluded: (Offset) -> Boolean,
    onDoubleTap: () -> Unit,
): Modifier = this.pointerInput(Unit) {
    // Último toque suelto en un hueco, para reconocer el doble toque.
    var lastTapAt = 0L
    var lastTapPos = Offset.Zero
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!enabled()) return@awaitEachGesture
        // Los gestos que empiezan sobre un widget son del widget.
        if (excluded(down.position)) return@awaitEachGesture
        coordinator.childLongPressed = false
        val slop = viewConfiguration.touchSlop
        val start = down.position
        var last: Offset = start
        var multi = false
        var multiStartX = 0f
        var multiLastX = 0f
        var moved = false
        var released = false

        val result = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis + 150L) {
            while (true) {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2) {
                    multi = true
                    multiStartX = pressed.map { it.position.x }.average().toFloat()
                    multiLastX = multiStartX
                    break
                }
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed) {
                    released = true
                    if (change != null) {
                        last = change.position
                        // Un toque que no ha atendido nada de debajo (un hueco): ¿es el segundo?
                        if (!change.isConsumed && (last - start).getDistance() <= slop) {
                            val now = change.uptimeMillis
                            if (lastTapAt > 0 && now - lastTapAt <= viewConfiguration.doubleTapTimeoutMillis &&
                                (last - lastTapPos).getDistance() < 48.dp.toPx()
                            ) {
                                lastTapAt = 0L
                                onDoubleTap()
                            } else {
                                lastTapAt = now
                                lastTapPos = last
                            }
                        }
                    }
                    break
                }
                last = change.position
                if ((change.position - start).getDistance() > slop) {
                    moved = true
                    break
                }
            }
            true
        }

        if (result == null) {
            // Mantener pulsado sin moverse: solo si ninguna fila lo ha atendido ya.
            if (!coordinator.childLongPressed) onLongPress()
            while (true) {
                val event = awaitPointerEvent()
                event.changes.forEach { it.consume() }
                if (event.changes.none { it.pressed }) break
            }
            return@awaitEachGesture
        }
        if (released) {
            // Un deslizamiento muy rápido (o un móvil ocupado) puede llegar sin pasos intermedios:
            // si el dedo se ha levantado lejos de donde empezó, también cuenta.
            if ((last - start).getDistance() <= slop) return@awaitEachGesture
        } else {
            while (true) {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2) {
                    if (!multi) {
                        multi = true
                        multiStartX = pressed.map { it.position.x }.average().toFloat()
                    }
                    multiLastX = pressed.map { it.position.x }.average().toFloat()
                }
                event.changes.firstOrNull { it.id == down.id }?.let { last = it.position }
                if (moved || multi) {
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
                if (event.changes.none { it.pressed }) break
            }
        }

        if (multi) {
            val dx = multiLastX - multiStartX
            if (abs(dx) > 60.dp.toPx()) onTwoFinger(dx)
            return@awaitEachGesture
        }
        val dx = last.x - start.x
        val dy = last.y - start.y
        val min = 56.dp.toPx()
        when {
            abs(dy) > min && abs(dy) > abs(dx) * 1.3f -> onSwipe(if (dy < 0) SwipeDir.Up else SwipeDir.Down)
            abs(dx) > min && abs(dx) > abs(dy) * 1.3f -> onSwipe(if (dx < 0) SwipeDir.Left else SwipeDir.Right)
        }
    }
}
