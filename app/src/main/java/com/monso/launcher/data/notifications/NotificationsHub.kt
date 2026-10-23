package com.monso.launcher.data.notifications

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.UserHandle
import com.monso.launcher.service.MonsoNotificationListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Una notificación lista para mostrarse en la pantalla de inicio. */
data class NotifItem(
    val key: String,
    val packageName: String,
    val user: UserHandle,
    val title: String,
    val text: String,
    val time: Long,
    val important: Boolean,
    val reply: Notification.Action?,
    val contentIntent: PendingIntent?,
    val autoCancel: Boolean,
) {
    val userKey: String get() = "$packageName|${user.hashCode()}"
}

/** Puente entre el servicio que escucha notificaciones y la interfaz. */
object NotificationsHub {
    private val itemsState = MutableStateFlow<List<NotifItem>>(emptyList())
    val items: StateFlow<List<NotifItem>> = itemsState.asStateFlow()

    private val connectedState = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = connectedState.asStateFlow()

    @Volatile
    internal var service: MonsoNotificationListener? = null

    internal fun publish(list: List<NotifItem>) {
        itemsState.value = list
    }

    internal fun setConnected(value: Boolean) {
        connectedState.value = value
        if (!value) itemsState.value = emptyList()
    }

    fun dismiss(item: NotifItem) {
        runCatching { service?.cancelNotification(item.key) }
        itemsState.update { list -> list.filterNot { it.key == item.key } }
    }

    fun dismissAll(items: List<NotifItem>) {
        val keys = items.map { it.key }.toSet()
        runCatching { service?.cancelNotifications(keys.toTypedArray()) }
        itemsState.update { list -> list.filterNot { it.key in keys } }
    }

    fun open(context: Context, item: NotifItem): Boolean {
        val intent = item.contentIntent ?: return false
        return try {
            intent.send(context, 0, null, null, null, null, startOptions())
            if (item.autoCancel) dismiss(item)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun reply(context: Context, item: NotifItem, text: String): Boolean {
        val action = item.reply ?: return false
        val inputs = action.remoteInputs ?: return false
        val intent = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        val results = Bundle()
        for (input in inputs) results.putCharSequence(input.resultKey, text)
        RemoteInput.addResultsToIntent(inputs, intent, results)
        return try {
            action.actionIntent.send(context, 0, intent, null, null, null, startOptions())
            true
        } catch (e: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun startOptions(): Bundle? =
        if (Build.VERSION.SDK_INT >= 34) {
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle()
        } else {
            null
        }
}
