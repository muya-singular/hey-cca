package ke.co.converters.heycca.integrations.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import ke.co.converters.heycca.HeyPApplication

/** Active only if the user turns on notification access. Ignores every app except WhatsApp and Gmail. */
class MessageNotificationListener : NotificationListenerService() {
    private val store get() = (application as HeyPApplication).graph.messages

    override fun onListenerConnected() {
        store.clear()
        try {
            activeNotifications?.forEach(::remember)
        } catch (_: SecurityException) {
        }
    }

    override fun onListenerDisconnected() = store.clear()
    override fun onNotificationPosted(notification: StatusBarNotification) = remember(notification)
    override fun onNotificationRemoved(notification: StatusBarNotification) = store.remove(notification.key)

    private fun remember(posted: StatusBarNotification) {
        val source = MessageSource.entries.firstOrNull { posted.packageName in it.packages } ?: return
        val notification = posted.notification
        val flags = Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT
        if (notification.flags and flags != 0) return
        val sender = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return
        store.put(NotificationMessage(posted.key, source, sender, text, posted.postTime))
    }
}
