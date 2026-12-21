package ke.co.converters.heycca

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * On-device "HEY CCA" keyword detector.
 * Microphone audio is processed locally by Sherpa-ONNX and is not uploaded.
 */
class WakeWordService : Service() {
    private val running = AtomicBoolean(false)
    private var recorder: AudioRecord? = null
    private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var spotter: KeywordSpotter? = null
    private var stream: com.k2fsa.sherpa.onnx.OnlineStream? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopDetector()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification())
        if (running.compareAndSet(false, true)) {
            worker = thread(name = "HeyCCA-WakeWord") { runDetector() }
        }
        return START_NOT_STICKY
    }

    private fun runDetector() {
        try {
            // Use the official FP32 GigaSpeech model variant. The previous mixed
            // INT8/FP32 mobile graph triggered an ONNX Reshape SIGABRT on-device.
            val modelDir = "sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01"
            val model = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "$modelDir/encoder-epoch-12-avg-2-chunk-16-left-64.onnx",
                    decoder = "$modelDir/decoder-epoch-12-avg-2-chunk-16-left-64.onnx",
                    joiner = "$modelDir/joiner-epoch-12-avg-2-chunk-16-left-64.onnx"
                ),
                tokens = "$modelDir/tokens.txt",
                numThreads = 1,
                provider = "cpu",
                modelType = "zipformer2"
            )
            spotter = KeywordSpotter(
                assetManager = assets,
                config = KeywordSpotterConfig(
                    featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                    modelConfig = model,
                    keywordsFile = "$modelDir/keywords.txt",
                    keywordsScore = 2.0f,
                    keywordsThreshold = 0.25f
                )
            )
            stream = spotter!!.createStream()

            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) throw IllegalStateException("Microphone buffer unavailable")

            recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer * 2, SAMPLE_RATE)
            )
            if (recorder?.state != AudioRecord.STATE_INITIALIZED) {
                throw IllegalStateException("Could not initialize microphone")
            }

            wakeLock = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "HeyCCA:WakeWord"
            ).apply { acquire() }

            recorder?.startRecording()
            if (recorder?.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IllegalStateException("Microphone did not enter recording state")
            }
            updateNotification("Listening for “Hey CCA” or “Hi CCA”. Audio stays on this phone.")
            val samplesBuffer = ShortArray(1600)

            while (running.get()) {
                val count = recorder?.read(samplesBuffer, 0, samplesBuffer.size) ?: -1
                if (count > 0) {
                    val samples = FloatArray(count) { samplesBuffer[it] / 32768.0f }
                    val currentStream = stream ?: break
                    val currentSpotter = spotter ?: break
                    currentStream.acceptWaveform(samples, sampleRate = SAMPLE_RATE)
                    while (currentSpotter.isReady(currentStream)) {
                        currentSpotter.decode(currentStream)
                        val keyword = currentSpotter.getResult(currentStream).keyword
                        if (keyword.contains("HEY_CCA", ignoreCase = true) ||
                            keyword.contains("HEY CCA", ignoreCase = true) ||
                            keyword.contains("HI_CCA", ignoreCase = true) ||
                            keyword.contains("HI CCA", ignoreCase = true)
                        ) {
                            currentSpotter.reset(currentStream)
                            onWakeWordDetected()
                            return
                        }
                    }
                } else if (count < 0) {
                    throw IllegalStateException("Microphone read failed: $count")
                }
            }
        } catch (error: Exception) {
            running.set(false)
            updateNotification("Wake-word listener stopped: ${error.message ?: "model or microphone error"}")
            stopSelf()
        } finally {
            releaseAudio()
            stream?.release()
            stream = null
            spotter?.release()
            spotter = null
        }
    }

    private fun onWakeWordDetected() {
        running.set(false)
        releaseAudio()
        val launch = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_WAKE_DETECTED, true)
        }
        try {
            startActivity(launch)
        } catch (_: Exception) {
            updateNotification("Wake phrase detected. Tap to continue.")
        }
        stopSelf()
    }

    private fun releaseAudio() {
        try { recorder?.stop() } catch (_: Exception) { }
        try { recorder?.release() } catch (_: Exception) { }
        recorder = null
        try { wakeLock?.release() } catch (_: Exception) { }
        wakeLock = null
    }

    private fun stopDetector() {
        running.set(false)
        releaseAudio()
        worker?.interrupt()
        worker = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Hey CCA hands-free listening",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when Hey CCA is listening for its wake phrase."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = PendingIntent.getService(
            this, 10, Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openIntent = PendingIntent.getActivity(
            this, 11, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Hey CCA is listening")
            .setContentText("Say “Hey CCA” or “Hi CCA” to activate your assistant. Audio stays on this phone.")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop listening", stopIntent)
            .build()
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Hey CCA")
            .setContentText(text)
            .setOngoing(false)
            .build())
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopDetector()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "ke.co.converters.heycca.STOP_WAKE_LISTENER"
        const val EXTRA_WAKE_DETECTED = "ke.co.converters.heycca.WAKE_DETECTED"
        private const val CHANNEL_ID = "heycca_wake_listener"
        private const val NOTIFICATION_ID = 4201
        private const val SAMPLE_RATE = 16000
    }
}
