package ke.co.converters.heycca

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ke.co.converters.heycca.security.PermissionManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Android 14+ forbids starting microphone services at boot, so P asks for one tap instead. */
class BootReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val graph = (context.applicationContext as HeyPApplication).graph
        val pending = goAsync()
        graph.scope.launch {
            try {
                if (graph.settings.flow.first().wakeWordEnabled && PermissionManager.hasNotifications(context)) {
                    val open = PendingIntent.getActivity(
                        context, 3, Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    NotificationManagerCompat.from(context).notify(
                        REMINDER_ID,
                        NotificationCompat.Builder(context, Notifications.CHANNEL_REMINDER)
                            .setSmallIcon(R.drawable.ic_notification)
                            .setContentTitle(context.getString(R.string.boot_title))
                            .setContentText(context.getString(R.string.boot_text))
                            .setContentIntent(open).setAutoCancel(true).build()
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val REMINDER_ID = 4202
    }
}
