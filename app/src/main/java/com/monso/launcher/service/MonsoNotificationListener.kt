package com.monso.launcher.service

import android.app.Notification
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.monso.launcher.data.media.MediaHub
import com.monso.launcher.data.notifications.NotifItem
import com.monso.launcher.data.notifications.NotificationsHub

/** Lee las notificaciones activas para mostrarlas bajo cada app. */
class MonsoNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        NotificationsHub.service = this
        NotificationsHub.setConnected(true)
        refresh()
        MediaHub.attach(this)
    }

    override fun onListenerDisconnected() {
        handler.removeCallbacksAndMessages(null)
        scheduled = false
        NotificationsHub.service = null
        NotificationsHub.setConnected(false)
        MediaHub.detach()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = schedule()

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = schedule()

    private val handler = Handler(Looper.getMainLooper())
    private var scheduled = false

    /**
     * Las ráfagas (un grupo de WhatsApp que se llena, una descarga que avanza) se leen juntas: como mucho una vez cada
     * 150 ms, en vez de releer todos los avisos con cada cambio.
     */
    private fun schedule() {
        if (scheduled) return
        scheduled = true
        handler.postDelayed({
            scheduled = false
            refresh()
        }, 150L)
    }

    private fun refresh() {
        val active: Array<StatusBarNotification> = try {
            activeNotifications ?: return
        } catch (e: Exception) {
            return
        }
        val list = active.mapNotNull { toItem(it) }.sortedByDescending { it.time }
        // Si no cambia nada de lo que se ve (p. ej. avanza una descarga, que no sale en el inicio), no se redibuja.
        if (signature(list) == signature(NotificationsHub.items.value)) return
        NotificationsHub.publish(list)
    }

    private fun signature(list: List<NotifItem>): List<Any> =
        list.map { listOf(it.key, it.title, it.text, it.time, it.important, it.reply != null) }

    private fun toItem(sbn: StatusBarNotification): NotifItem? {
        val n = sbn.notification ?: return null
        if (sbn.packageName == packageName) return null
        if (sbn.isOngoing || !sbn.isClearable) return null
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return null

        val extras = n.extras
        var title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        var text = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras?.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()

        val style = runCatching { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n) }.getOrNull()
        val last = style?.messages?.lastOrNull()
        if (style != null && last != null) {
            val sender = last.person?.name?.toString()
            val conversation = style.conversationTitle?.toString()
            title = when {
                !conversation.isNullOrBlank() && !sender.isNullOrBlank() && style.isGroupConversation -> "$conversation · $sender"
                !sender.isNullOrBlank() -> sender
                else -> title
            }
            text = last.text?.toString() ?: text
        }
        if (title.isBlank() && text.isBlank()) return null

        val reply = n.actions?.firstOrNull { action -> action.remoteInputs?.any { it.allowFreeFormInput } == true }
        val important = style != null || reply != null || n.category in IMPORTANT_CATEGORIES
        return NotifItem(
            key = sbn.key,
            packageName = sbn.packageName,
            user = sbn.user,
            title = title.trim(),
            text = text.trim().replace('\n', ' '),
            time = sbn.postTime,
            important = important,
            reply = reply,
            contentIntent = n.contentIntent,
            autoCancel = (n.flags and Notification.FLAG_AUTO_CANCEL) != 0,
        )
    }

    private companion object {
        val IMPORTANT_CATEGORIES = setOf(
            Notification.CATEGORY_MESSAGE,
            Notification.CATEGORY_EMAIL,
            Notification.CATEGORY_CALL,
            Notification.CATEGORY_MISSED_CALL,
            Notification.CATEGORY_REMINDER,
            Notification.CATEGORY_EVENT,
            Notification.CATEGORY_ALARM,
        )
    }
}
