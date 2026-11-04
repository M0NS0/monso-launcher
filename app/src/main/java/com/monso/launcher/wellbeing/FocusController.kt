package com.monso.launcher.wellbeing

import android.content.Context
import com.monso.launcher.data.config.ConfigStore
import com.monso.launcher.data.notifications.NotificationsHub
import com.monso.launcher.system.DeviceActions

/**
 * Modo concentración: pasa al espacio de concentración, pausa los avisos de Monso y,
 * si se permite, activa No molestar del sistema hasta que acabe el tiempo.
 */
class FocusController(private val context: Context, private val config: ConfigStore) {
    private val prefs = context.getSharedPreferences("focus", Context.MODE_PRIVATE)

    fun focusIndex(): Int = config.current.spaces.indexOfFirst { it.focus }

    fun isActive(): Boolean {
        val c = config.current
        return c.spaces.getOrNull(c.activeSpace)?.focus == true && c.focusUntil > System.currentTimeMillis()
    }

    /** Empieza (o alarga) la concentración durante [minutes] minutos. */
    fun start(minutes: Int) {
        val index = focusIndex()
        if (index < 0) return
        val until = System.currentTimeMillis() + minutes.coerceIn(1, MAX_MINUTES) * 60_000L
        config.update { c ->
            val previous = if (c.spaces.getOrNull(c.activeSpace)?.focus == true) c.spaceBeforeFocus else c.activeSpace
            c.copy(activeSpace = index, focusUntil = until, spaceBeforeFocus = previous)
        }
        if (config.current.wellbeing.focusDnd && !prefs.contains("previousFilter")) {
            DeviceActions.setDnd(context, true)?.let { prefs.edit().putInt("previousFilter", it).apply() }
        }
        Scheduler.scheduleFocusEnd(context, until)
    }

    /** Alarga (o acorta, con [minutes] negativo) la concentración en marcha. Si se queda sin tiempo, termina. */
    fun extend(minutes: Int) {
        if (!isActive()) return
        val now = System.currentTimeMillis()
        val until = (config.current.focusUntil + minutes * 60_000L).coerceAtMost(now + MAX_MINUTES * 60_000L)
        if (until <= now + 30_000L) {
            end(notify = false)
            return
        }
        config.update { it.copy(focusUntil = until) }
        Scheduler.scheduleFocusEnd(context, until)
    }

    /** Termina la concentración y vuelve al espacio de antes. */
    fun end(notify: Boolean) {
        Scheduler.cancelFocusEnd(context)
        if (prefs.contains("previousFilter")) {
            DeviceActions.restoreDnd(context, prefs.getInt("previousFilter", android.app.NotificationManager.INTERRUPTION_FILTER_ALL))
            prefs.edit().remove("previousFilter").apply()
        }
        val wasFocus = config.current.let { c -> c.spaces.getOrNull(c.activeSpace)?.focus == true }
        config.update { c ->
            val back = c.spaceBeforeFocus.coerceIn(0, (c.spaces.size - 1).coerceAtLeast(0))
            if (c.spaces.getOrNull(c.activeSpace)?.focus == true) c.copy(activeSpace = back, focusUntil = 0L) else c.copy(focusUntil = 0L)
        }
        if (notify && wasFocus) {
            val waiting = NotificationsHub.items.value.size
            Notifier.post(
                context,
                Notifier.GOALS,
                Notifier.ID_FOCUS,
                "Concentración terminada",
                if (waiting > 0) "Tienes $waiting avisos esperando. Bien hecho." else "No te has perdido nada. Bien hecho.",
            )
        }
    }

    companion object {
        /** Como mucho, doce horas seguidas. */
        const val MAX_MINUTES = 12 * 60
    }
}
