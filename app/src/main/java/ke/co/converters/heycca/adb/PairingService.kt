package ke.co.converters.heycca.adb

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import ke.co.converters.heycca.HeyPApplication
import ke.co.converters.heycca.MainActivity
import ke.co.converters.heycca.Notifications
import ke.co.converters.heycca.R
import ke.co.converters.heycca.security.PermissionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Takes the pairing code through a notification. Android closes the code window as soon as the
 * user leaves Settings, so the code can't be typed into the app itself.
 */
class PairingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val adb get() = (application as HeyPApplication).graph.localAdb
    private var search: Job? = null
    private var pairing: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val code = intent?.let(RemoteInput::getResultsFromIntent)?.getCharSequence(KEY_CODE)?.filter(Char::isDigit)?.toString()
        show(
            if (code != null) notification(getString(R.string.pairing_checking))
            else notification(getString(R.string.pairing_waiting))
        )
        val port = intent?.getIntExtra(EXTRA_PORT, 0) ?: 0
        if (code != null && port != 0) pair(port, code) else waitForCodeWindow()
        return START_NOT_STICKY
    }

    private fun show(notification: Notification) {
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun waitForCodeWindow() {
        search?.cancel()
        search = scope.launch {
            launch {
                delay(TIMEOUT_MS)
                finish(getString(R.string.pairing_timeout))
            }
            try {
                val port = adb.findPairingPort()
                show(notification(getString(R.string.pairing_enter), port))
            } catch (e: java.io.IOException) {
                finish(e.message.orEmpty())
            }
        }
    }

    private fun pair(port: Int, code: String) {
        if (pairing?.isActive == true) return
        search?.cancel()
        pairing = scope.launch { finish(adb.pair(port, code) ?: getString(R.string.pairing_done)) }
    }

    private fun finish(result: String) {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (PermissionManager.hasNotifications(this)) {
            @Suppress("MissingPermission")
            NotificationManagerCompat.from(this).notify(RESULT_ID, builder(result).setAutoCancel(true).build())
        }
        stopSelf()
    }

    private fun builder(text: String) = NotificationCompat.Builder(this, Notifications.CHANNEL_SETUP)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(getString(R.string.pairing_title))
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setContentIntent(
            PendingIntent.getActivity(
                this, 5, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        )

    private fun notification(text: String, port: Int? = null): Notification {
        val builder = builder(text).setOngoing(true)
        if (port != null) {
            val label = getString(R.string.pairing_action)
            // Replies need a mutable intent. It is explicit, so only this service can receive it.
            val reply = PendingIntent.getForegroundService(
                this, 6, Intent(this, PairingService::class.java).putExtra(EXTRA_PORT, port),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            builder.addAction(
                NotificationCompat.Action.Builder(0, label, reply)
                    .addRemoteInput(RemoteInput.Builder(KEY_CODE).setLabel(label).build()).build()
            )
        }
        return builder.build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 4203
        private const val RESULT_ID = 4204
        private const val KEY_CODE = "code"
        private const val EXTRA_PORT = "port"
        private const val TIMEOUT_MS = 5 * 60_000L

        /** Call while the app is on screen. */
        fun start(context: Context) {
            NotificationManagerCompat.from(context).cancel(RESULT_ID)
            ContextCompat.startForegroundService(context, Intent(context, PairingService::class.java))
        }
    }
}
