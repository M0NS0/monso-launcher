package com.monso.launcher.system

import android.annotation.SuppressLint
import android.app.SearchManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import com.monso.launcher.service.MonsoNotificationListener

/** Acciones del sistema que usa el launcher. */
object SystemActions {
    private var torchOn = false

    fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        false
    }

    /** Abre el panel de notificaciones (necesita EXPAND_STATUS_BAR). */
    @SuppressLint("WrongConstant")
    fun expandNotifications(context: Context): Boolean = try {
        val service = context.getSystemService("statusbar")
        Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(service)
        true
    } catch (e: Throwable) {
        false
    }

    fun openCamera(context: Context): Boolean =
        start(context, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) || start(context, Intent(MediaStore.ACTION_IMAGE_CAPTURE))

    fun openDialer(context: Context): Boolean = start(context, Intent(Intent.ACTION_DIAL))

    fun openClock(context: Context): Boolean = start(context, Intent(AlarmClock.ACTION_SHOW_ALARMS))

    fun openCalendar(context: Context, eventId: Long?): Boolean {
        val intent = if (eventId != null) {
            Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId))
        } else {
            Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build())
        }
        return start(context, intent)
    }

    fun webSearch(context: Context, query: String): Boolean =
        start(context, Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)) ||
            start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))))

    fun openWeather(context: Context): Boolean =
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode("el tiempo"))))

    fun toggleTorch(context: Context): Boolean = try {
        val manager = context.getSystemService(CameraManager::class.java)
        val id = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        if (id == null) {
            false
        } else {
            torchOn = !torchOn
            manager.setTorchMode(id, torchOn)
            true
        }
    } catch (e: Exception) {
        false
    }

    fun isDefaultLauncher(context: Context): Boolean =
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true

    fun homeRoleIntent(context: Context): Intent? {
        val roles = context.getSystemService(RoleManager::class.java) ?: return null
        return if (roles.isRoleAvailable(RoleManager.ROLE_HOME)) roles.createRequestRoleIntent(RoleManager.ROLE_HOME) else null
    }

    fun openHomeSettings(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_HOME_SETTINGS)) || start(context, Intent(Settings.ACTION_SETTINGS))

    fun notificationAccess(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun openNotificationAccess(context: Context): Boolean {
        val component = ComponentName(context, MonsoNotificationListener::class.java)
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
        return start(context, detail) || start(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun rebindNotifications(context: Context) {
        runCatching { NotificationListenerService.requestRebind(ComponentName(context, MonsoNotificationListener::class.java)) }
    }

    fun openAppDetails(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
}
