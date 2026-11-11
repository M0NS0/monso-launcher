package com.monso.launcher.data.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

/** Una actividad que se puede abrir desde el launcher, en un perfil concreto. */
data class AppEntry(
    val key: String,
    val packageName: String,
    val component: ComponentName,
    val user: UserHandle,
    val label: String,
    val isWork: Boolean,
    val info: LauncherActivityInfo,
    /** Cuándo se instaló (para marcar las nuevas unos días). */
    val installedAt: Long = 0L,
    /** De qué perfil es: main, work (trabajo), clone (apps duales de Xiaomi) o private (espacio privado). */
    val profile: String = if (isWork) "work" else "main",
) {
    /** Paquete + usuario, para casar apps con sus notificaciones. */
    val userKey: String get() = "$packageName|${user.hashCode()}"

    /** Cómo se llama su perfil junto al nombre: «trabajo», «doble» o «privado» (null en el perfil principal). */
    val profileLabel: String?
        get() = when (profile) {
            "work" -> "trabajo"
            "clone" -> "doble"
            "private" -> "privado"
            else -> null
        }

    /** Instalada hace menos de tres días: sale marcada como «nueva» en las listas. */
    fun isNew(now: Long): Boolean = installedAt > 0L && now - installedAt in 0..NEW_FOR_MS

    companion object {
        const val NEW_FOR_MS = 3 * 24 * 3_600_000L
    }
}

class AppsRepository(private val context: Context, private val scope: CoroutineScope) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val collator: Collator = Collator.getInstance(Locale.forLanguageTag("es-ES")).apply { strength = Collator.PRIMARY }
    private val state = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = state.asStateFlow()
    private var job: Job? = null

    /** Se avisa de los paquetes que han cambiado (instalados, actualizados o quitados), p. ej. para rehacer su icono. */
    var onPackagesChanged: ((List<String>) -> Unit)? = null

    private fun changed(vararg packages: String?) {
        val list = packages.filterNotNull()
        if (list.isNotEmpty()) runCatching { onPackagesChanged?.invoke(list) }
        refresh()
    }

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String?, user: UserHandle?) = changed(packageName)
        override fun onPackageAdded(packageName: String?, user: UserHandle?) = changed(packageName)
        override fun onPackageChanged(packageName: String?, user: UserHandle?) = changed(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) = changed(*packageNames.orEmpty())
        override fun onPackagesUnavailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) = changed(*packageNames.orEmpty())
    }

    init {
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        refresh()
    }

    fun refresh() {
        job?.cancel()
        job = scope.launch(Dispatchers.Default) {
            val list = runCatching { load() }.getOrNull()
            if (list != null) state.value = list
        }
    }

    private fun load(): List<AppEntry> {
        val me = context.packageName
        val main = Process.myUserHandle()
        val result = ArrayList<AppEntry>()
        for (user in launcherApps.profiles) {
            // Perfiles en pausa (trabajo) o bloqueados (espacio privado): sus apps no se muestran.
            if (user != main && runCatching { userManager.isQuietModeEnabled(user) }.getOrDefault(false)) continue
            val serial = userManager.getSerialNumberForUser(user)
            val profile = profileOf(user, main)
            val activities = runCatching { launcherApps.getActivityList(null, user) }.getOrNull() ?: continue
            for (info in activities) {
                val pkg = info.componentName.packageName
                if (pkg == me) continue
                val label = info.label?.toString()?.trim().orEmpty()
                result += AppEntry(
                    key = info.componentName.flattenToShortString() + "#" + serial,
                    packageName = pkg,
                    component = info.componentName,
                    user = user,
                    label = label.ifEmpty { pkg },
                    isWork = user != main,
                    info = info,
                    // Solo las que instalas tú: las del sistema «se instalan» al estrenar el móvil y saldrían todas nuevas.
                    installedAt = if ((info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0) 0L else runCatching { info.firstInstallTime }.getOrDefault(0L),
                    profile = profile,
                )
            }
        }
        return result.sortedWith { a, b -> collator.compare(a.label, b.label) }
    }

    /**
     * De qué tipo es un perfil que no es el principal. Antes todos salían como «trabajo»; en Xiaomi, las apps duales
     * (un segundo WhatsApp) viven en otro perfil y salían con el maletín.
     */
    private fun profileOf(user: UserHandle, main: UserHandle): String {
        if (user == main) return "main"
        if (Build.VERSION.SDK_INT >= 35) {
            val type = runCatching { launcherApps.getLauncherUserInfo(user)?.userType }.getOrNull().orEmpty().lowercase()
            when {
                "private" in type -> return "private"
                "clone" in type -> return "clone"
                "managed" in type -> return "work"
            }
        }
        // HyperOS y MIUI ponen las «Aplicaciones duales» en el usuario 999.
        if (user.hashCode() == 999) return "clone"
        return "work"
    }

    fun launch(app: AppEntry, bounds: Rect?, options: Bundle?): Boolean = try {
        launcherApps.startMainActivity(app.component, app.user, bounds, options)
        true
    } catch (e: Exception) {
        false
    }

    fun openAppInfo(app: AppEntry): Boolean = try {
        launcherApps.startAppDetailsActivity(app.component, app.user, null, null)
        true
    } catch (e: Exception) {
        false
    }

    fun uninstall(app: AppEntry): Boolean = try {
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (app.user != Process.myUserHandle()) intent.putExtra(Intent.EXTRA_USER, app.user)
        context.startActivity(intent)
        true
    } catch (e: Exception) {
        false
    }

    fun hasShortcutAccess(): Boolean = runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)

    fun shortcuts(app: AppEntry): List<ShortcutInfo> {
        if (!hasShortcutAccess()) return emptyList()
        val query = LauncherApps.ShortcutQuery()
            .setPackage(app.packageName)
            .setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
            )
        val list: List<ShortcutInfo> = runCatching { launcherApps.getShortcuts(query, app.user) }.getOrNull() ?: emptyList()
        // Primero los que has fijado tú (p. ej. un chat de WhatsApp), luego los de la app.
        return list
            .filter { it.isEnabled }
            .distinctBy { it.id }
            .sortedWith(compareBy<ShortcutInfo>({ if (it.isPinned) 0 else if (it.isDeclaredInManifest) 1 else 2 }, { it.rank }))
            .take(6)
    }

    /** Quita un acceso fijado («Añadir a la pantalla de inicio» desde otra app). */
    fun unpin(shortcut: ShortcutInfo): Boolean = try {
        val query = LauncherApps.ShortcutQuery()
            .setPackage(shortcut.`package`)
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
        val pinned = launcherApps.getShortcuts(query, shortcut.userHandle).orEmpty().map { it.id }
        launcherApps.pinShortcuts(shortcut.`package`, pinned.filter { it != shortcut.id }, shortcut.userHandle)
        true
    } catch (e: Exception) {
        false
    }

    fun startShortcut(shortcut: ShortcutInfo): Boolean = try {
        launcherApps.startShortcut(shortcut, null, null)
        true
    } catch (e: Exception) {
        false
    }

    fun shortcutIcon(shortcut: ShortcutInfo, density: Int): Drawable? =
        runCatching { launcherApps.getShortcutIconDrawable(shortcut, density) }.getOrNull()
}
