package com.monso.launcher.wellbeing

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.provider.Settings
import com.monso.launcher.system.SystemActions
import java.time.LocalDate
import java.time.ZoneId

data class AppUsage(val packageName: String, val minutes: Int, val opens: Int)

data class DayUsage(val totalMinutes: Int, val unlocks: Int, val apps: List<AppUsage>) {
    fun minutesOf(pkg: String): Int = apps.firstOrNull { it.packageName == pkg }?.minutes ?: 0
}

/** Tiempo de uso de hoy por app, a partir de los eventos de uso de Android. */
class UsageRepository(private val context: Context) {

    fun hasAccess(): Boolean = try {
        val ops = context.getSystemService(AppOpsManager::class.java)
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) {
        false
    }

    fun openAccessSettings(): Boolean =
        SystemActions.start(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + context.packageName))) ||
            SystemActions.start(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))

    /** Minutos de hoy en una app, o null si no hay acceso al uso. */
    fun minutesToday(pkg: String): Int? = if (!hasAccess()) null else today().minutesOf(pkg)

    fun today(): DayUsage {
        if (!hasAccess()) return DayUsage(0, 0, emptyList())
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return DayUsage(0, 0, emptyList())
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        val events = runCatching { usm.queryEvents(start, now) }.getOrNull() ?: return DayUsage(0, 0, emptyList())

        val ignored = ignoredPackages()
        val resumed = HashMap<String, MutableSet<String>>()
        val since = HashMap<String, Long>()
        val total = HashMap<String, Long>()
        val opens = HashMap<String, Int>()
        var lastForeground: String? = null
        var unlocks = 0
        val e = UsageEvents.Event()

        fun close(pkg: String, at: Long) {
            val from = since.remove(pkg) ?: return
            total[pkg] = (total[pkg] ?: 0L) + (at - from).coerceAtLeast(0L)
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val pkg = e.packageName ?: continue
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    val set = resumed.getOrPut(pkg) { HashSet() }
                    if (set.isEmpty()) {
                        since[pkg] = e.timeStamp
                        if (pkg != lastForeground && pkg !in ignored) opens[pkg] = (opens[pkg] ?: 0) + 1
                    }
                    set += e.className ?: ""
                    lastForeground = pkg
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val set = resumed[pkg] ?: continue
                    set -= e.className ?: ""
                    if (set.isEmpty()) close(pkg, e.timeStamp)
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                    for (p in since.keys.toList()) close(p, e.timeStamp)
                    resumed.values.forEach { it.clear() }
                    lastForeground = null
                }
                UsageEvents.Event.KEYGUARD_HIDDEN -> unlocks++
            }
        }
        for (p in since.keys.toList()) close(p, now)

        // Solo cuentan las apps que se pueden abrir: instaladores, permisos y piezas del sistema no son «uso».
        val pm = context.packageManager
        val apps = total.entries
            .filter { it.key !in ignored }
            .filter { runCatching { pm.getLaunchIntentForPackage(it.key) != null }.getOrDefault(false) }
            .map { AppUsage(it.key, (it.value / 60_000L).toInt(), opens[it.key] ?: 0) }
            .filter { it.minutes > 0 || it.opens > 0 }
            .sortedByDescending { it.minutes }
        return DayUsage(apps.sumOf { it.minutes }, unlocks, apps)
    }

    private fun ignoredPackages(): Set<String> {
        val home = runCatching {
            context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                .map { it.activityInfo.packageName }
        }.getOrDefault(emptyList())
        return (home + listOf(context.packageName, "com.android.systemui", "android")).toSet()
    }
}
