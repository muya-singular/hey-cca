package ke.co.converters.heycca.voice

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground microphone service that waits for the wake phrase. Audio is processed on the phone and is
 * neither stored nor sent anywhere.
 */
class WakeWordService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val graph get() = (application as HeyPApplication).graph
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var failed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            graph.scope.launch { graph.settings.update { it.copy(wakeWordEnabled = false) } }
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, notification(getString(R.string.wake_notification_starting)),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (e: Exception) {
            fail(e.message ?: "Android refused microphone access in the background")
            return START_NOT_STICKY
        }
        if (job == null) job = scope.launch { listen() }
        // Android would refuse a background restart of a microphone service anyway.
        return START_NOT_STICKY
    }

    @SuppressLint("WakelockTimeout")
    private suspend fun listen() {
        // Needed for detection with the screen off. Released as soon as the service stops.
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HeyP:WakeWord").apply { acquire() }
        try {
            val settings = graph.settings.flow.first()
            withContext(Dispatchers.Default) {
                WakeWordDetector(assets, settings.wakePhrase, settings.wakeSensitivity).use { detector ->
                    while (isActive) {
                        graph.wakeWord.paused.first { !it }
                        if (record(detector)) {
                            graph.wakeWord.pauseFromDetector()
                            withContext(Dispatchers.Main) { graph.engine.onWakeWord() }
                        }
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            // UnsatisfiedLinkError and model errors are not Exceptions.
            Log.e("HeyP", "Wake-word listener stopped", e)
            fail(e.message ?: e.javaClass.simpleName)
        }
    }

    /** Records until paused (false) or until the phrase is heard (true). Always frees the microphone. */
    @SuppressLint("MissingPermission")
    private suspend fun record(detector: WakeWordDetector): Boolean {
        check(PermissionManager.hasMicrophone(this)) { "Microphone permission was removed" }
        val minimum = AudioRecord.getMinBufferSize(
            WakeWordDetector.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        check(minimum > 0) { "This phone can't record at 16 kHz" }
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, WakeWordDetector.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minimum * 2, WakeWordDetector.SAMPLE_RATE * 2),
        )
        try {
            check(recorder.state == AudioRecord.STATE_INITIALIZED) { "The microphone is in use" }
            recorder.startRecording()
            check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "The microphone is in use" }
            detector.reset()
            graph.wakeWord.report(WakeStatus.Listening, usingMicrophone = true)
            notifyText(getString(R.string.wake_notification_listening))

            val buffer = ShortArray(WakeWordDetector.CHUNK_SAMPLES)
            while (currentCoroutineContext().isActive && !graph.wakeWord.paused.value) {
                val count = recorder.read(buffer, 0, buffer.size)
                check(count >= 0) { "Microphone read failed ($count)" }
                if (count > 0 && detector.accept(FloatArray(count) { buffer[it] / 32768f })) return true
            }
            return false
        } finally {
            try {
                recorder.stop()
            } catch (_: IllegalStateException) {
            }
            recorder.release()
            graph.wakeWord.report(WakeStatus.Paused, usingMicrophone = false)
        }
    }

    private fun fail(reason: String) {
        failed = true
        graph.wakeWord.report(WakeStatus.Failed(reason), usingMicrophone = false)
        stopSelf()
    }

    private fun notifyText(text: String) {
        if (PermissionManager.hasNotifications(this)) {
            @SuppressLint("MissingPermission")
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification(text))
        }
    }

    private fun notification(text: String): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), flags)
        val stop = PendingIntent.getService(
            this, 2, Intent(this, WakeWordService::class.java).setAction(ACTION_STOP), flags
        )
        return NotificationCompat.Builder(this, Notifications.CHANNEL_WAKE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.wake_notification_title))
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, getString(R.string.wake_notification_stop), stop)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        graph.wakeWord.resume()
        if (!failed) graph.wakeWord.report(WakeStatus.Off, usingMicrophone = false)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "ke.co.converters.heycca.STOP_WAKE_LISTENER"
        private const val NOTIFICATION_ID = 4201
    }
}
