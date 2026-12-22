package com.monso.launcher.wellbeing

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.monso.launcher.MainActivity
import com.monso.launcher.MonsoApp
import com.monso.launcher.R
import com.monso.launcher.bridge.BridgeControl
import com.monso.launcher.data.config.LauncherConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Notificaciones propias de Monso: objetivos, recordatorios y avisos del asistente. */
object Notifier {
    const val GOALS = "objetivos"
    const val REMINDERS = "recordatorios"
    const val ASSISTANT = "asistente"
    const val LISTEN = "escucha"
    const val VOICE = "voz"
    const val BRIDGE = "puente"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(GOALS, "Objetivos del día", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(REMINDERS, "Recordatorios", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(ASSISTANT, "Monso trabajando", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(
            NotificationChannel(LISTEN, "Escuchando «Oye Monso»", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) },
        )
        nm.createNotificationChannel(NotificationChannel(VOICE, "Te he oído", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(
            NotificationChannel(BRIDGE, "Puente de Muse", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) },
        )
    }

    fun canPost(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun post(context: Context, channel: String, id: Int, title: String, text: String, ongoing: Boolean = false) {
        if (!canPost(context)) return
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_monso)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .setColor(0xFFE9C857.toInt())
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
    }

    fun cancel(context: Context, id: Int) {
        runCatching { NotificationManagerCompat.from(context).cancel(id) }
    }

    const val ID_GOALS = 4101
    const val ID_NIGHT = 4102
    const val ID_FOCUS = 4103
    const val ID_ASSISTANT = 4104
    const val ID_REMINDER_BASE = 5000
}

@Serializable
data class UserReminder(val id: Int, val at: Long, val text: String)

/** Programa los avisos con la alarma del sistema, también con el móvil en reposo. */
object Scheduler {
    const val ACTION_GOALS = "com.monso.launcher.GOALS"
    const val ACTION_NIGHT = "com.monso.launcher.NIGHT"
    const val ACTION_REMINDER = "com.monso.launcher.REMINDER"
    const val ACTION_FOCUS_END = "com.monso.launcher.FOCUS_END"
    private val json = Json { ignoreUnknownKeys = true }
    private val listSerializer = ListSerializer(UserReminder.serializer())

    private fun pending(context: Context, action: String, code: Int, extras: Intent.() -> Unit = {}): PendingIntent {
        val intent = Intent(context, MonsoReceiver::class.java).setAction(action).apply(extras)
        return PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun alarm(context: Context, at: Long, pi: PendingIntent, exact: Boolean) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        try {
            if (exact && am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            am.set(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun cancelAlarm(context: Context, pi: PendingIntent) {
        context.getSystemService(AlarmManager::class.java)?.cancel(pi)
    }

    private fun nextAt(hour: Int, minute: Int): Long {
        val now = LocalDateTime.now()
        var at = LocalDate.now().atTime(LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59)))
        if (!at.isAfter(now)) at = at.plusDays(1)
        return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    /** Vuelve a programar los recordatorios de objetivos y el resumen de la noche. */
    fun scheduleDaily(context: Context, cfg: LauncherConfig) {
        val w = cfg.wellbeing
        val goals = pending(context, ACTION_GOALS, 1)
        if (w.reminders && w.reminderHours.isNotEmpty()) {
            alarm(context, w.reminderHours.minOf { nextAt(it, 0) }, goals, exact = false)
        } else {
            cancelAlarm(context, goals)
        }
        val night = pending(context, ACTION_NIGHT, 2)
        val at = w.nightMinutes.coerceIn(0, 24 * 60 - 1)
        if (w.nightSummary) alarm(context, nextAt(at / 60, at % 60), night, exact = false) else cancelAlarm(context, night)
    }

    fun scheduleFocusEnd(context: Context, at: Long) = alarm(context, at, pending(context, ACTION_FOCUS_END, 3), exact = true)

    fun cancelFocusEnd(context: Context) = cancelAlarm(context, pending(context, ACTION_FOCUS_END, 3))

    // ------------------------------------------------ recordatorios del usuario

    private fun prefs(context: Context) = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    fun reminders(context: Context): List<UserReminder> = runCatching {
        json.decodeFromString(listSerializer, prefs(context).getString("list", "[]") ?: "[]")
    }.getOrDefault(emptyList())

    private fun save(context: Context, list: List<UserReminder>) {
        prefs(context).edit().putString("list", json.encodeToString(listSerializer, list)).apply()
    }

    fun addReminder(context: Context, at: Long, text: String): UserReminder {
        val list = reminders(context).filter { it.at > System.currentTimeMillis() - 60_000L }
        val id = Notifier.ID_REMINDER_BASE + ((list.maxOfOrNull { it.id - Notifier.ID_REMINDER_BASE } ?: 0) + 1) % 900
        val reminder = UserReminder(id, at, text)
        save(context, list + reminder)
        armReminder(context, reminder)
        return reminder
    }

    fun removeReminder(context: Context, id: Int) {
        val list = reminders(context)
        list.firstOrNull { it.id == id }?.let { cancelAlarm(context, reminderIntent(context, it)) }
        save(context, list.filterNot { it.id == id })
    }

    private fun reminderIntent(context: Context, r: UserReminder) = pending(context, ACTION_REMINDER, r.id) {
        putExtra("id", r.id)
        putExtra("text", r.text)
    }

    private fun armReminder(context: Context, r: UserReminder) = alarm(context, r.at, reminderIntent(context, r), exact = true)

    fun rearmAll(context: Context, cfg: LauncherConfig) {
        scheduleDaily(context, cfg)
        val now = System.currentTimeMillis()
        val list = reminders(context)
        list.filter { it.at > now }.forEach { armReminder(context, it) }
        save(context, list.filter { it.at > now - 24 * 3_600_000L })
        if (cfg.focusUntil > now) scheduleFocusEnd(context, cfg.focusUntil)
    }
}

/** Recibe las alarmas de Monso y el arranque del móvil. */
class MonsoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? MonsoApp ?: return
        val graph = app.graph
        val cfg = graph.config.current
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                Scheduler.rearmAll(context, cfg)
                // Desde Android 15 un dataSync no puede arrancar desde el encendido: entonces se queda esperando y
                // se enciende al aparecer el inicio (ver BridgeService).
                runCatching { BridgeControl.ensure(context) }
            }
            Scheduler.ACTION_GOALS -> {
                val today = LocalDate.now().toString()
                val pending = if (cfg.goals.day == today) cfg.goals.items.filterNot { it.done } else emptyList()
                if (pending.isNotEmpty()) {
                    val first = pending.first().text
                    val more = if (pending.size > 1) " y ${pending.size - 1} más" else ""
                    Notifier.post(context, Notifier.GOALS, Notifier.ID_GOALS, "Te queda por hacer", "«$first»$more. ¿Buen momento para avanzar?")
                }
                Scheduler.scheduleDaily(context, cfg)
            }
            Scheduler.ACTION_NIGHT -> {
                val today = LocalDate.now().toString()
                val goals = if (cfg.goals.day == today) cfg.goals.items else emptyList()
                val usage = graph.wellbeing.usage.today()
                val parts = ArrayList<String>()
                if (goals.isNotEmpty()) parts += "Objetivos: ${goals.count { it.done }} de ${goals.size}."
                if (usage.totalMinutes > 0) {
                    parts += "Móvil: ${formatMinutes(usage.totalMinutes)}, ${usage.unlocks} desbloqueos."
                    usage.apps.firstOrNull()?.let { top -> parts += "Lo que más: ${graph.labelFor(top.packageName)} (${formatMinutes(top.minutes)})." }
                }
                if (parts.isNotEmpty()) Notifier.post(context, Notifier.GOALS, Notifier.ID_NIGHT, "Tu día", parts.joinToString(" "))
                Scheduler.scheduleDaily(context, cfg)
            }
            Scheduler.ACTION_REMINDER -> {
                val id = intent.getIntExtra("id", Notifier.ID_REMINDER_BASE)
                val text = intent.getStringExtra("text").orEmpty()
                Notifier.post(context, Notifier.REMINDERS, id, "Recordatorio", text.ifBlank { "Tenías algo pendiente" })
                Scheduler.removeReminder(context, id)
            }
            Scheduler.ACTION_FOCUS_END -> graph.focus.end(notify = true)
        }
    }
}

fun formatMinutes(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}
