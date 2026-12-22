package ke.co.converters.heycca

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import ke.co.converters.heycca.adb.LocalAdb
import ke.co.converters.heycca.assistant.AiInterpreter
import ke.co.converters.heycca.assistant.AssistantEngine
import ke.co.converters.heycca.assistant.CommandRouter
import ke.co.converters.heycca.data.history.HistoryRepository
import ke.co.converters.heycca.data.memory.MemoryRepository
import ke.co.converters.heycca.data.settings.SettingsRepository
import ke.co.converters.heycca.device.AppLauncher
import ke.co.converters.heycca.device.ContactResolver
import ke.co.converters.heycca.device.DeviceOwner
import ke.co.converters.heycca.device.DeviceStatusManager
import ke.co.converters.heycca.device.MusicController
import ke.co.converters.heycca.device.PhoneController
import ke.co.converters.heycca.device.WebAndMaps
import ke.co.converters.heycca.integrations.whatsapp.WhatsAppController
import ke.co.converters.heycca.shizuku.PrivilegedCommandExecutor
import ke.co.converters.heycca.shizuku.RebootController
import ke.co.converters.heycca.shizuku.ShizukuManager
import ke.co.converters.heycca.shizuku.ShizukuState
import ke.co.converters.heycca.voice.AudioRouter
import ke.co.converters.heycca.voice.SpeechRecognitionManager
import ke.co.converters.heycca.voice.TextToSpeechManager
import ke.co.converters.heycca.voice.WakeWordManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class HeyPApplication : Application() {
    val graph by lazy { AppGraph(this) }
    private var visibleActivities = 0
    val isVisible: Boolean get() = visibleActivities > 0

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { visibleActivities++ }
            override fun onActivityStopped(activity: Activity) { visibleActivities-- }
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        graph.shizuku.start()
        graph.scope.launch {
            graph.shizuku.state.collect { if (it == ShizukuState.READY) graph.engine.onRestartAvailable() }
        }
        graph.scope.launch { graph.localAdb.ready.collect { if (it) graph.engine.onRestartAvailable() } }
    }
}

/** Everything that outlives a screen. */
class AppGraph(app: HeyPApplication) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = SettingsRepository(app)
    val history = HistoryRepository(app)
    val memory = MemoryRepository(app)
    val audio = AudioRouter(app)
    val shizuku = ShizukuManager(app)
    val owner = DeviceOwner(app)
    val localAdb = LocalAdb(app)
    val status = DeviceStatusManager(app)
    val wakeWord = WakeWordManager(app)
    val tts = TextToSpeechManager(app).apply { start() }
    private val contacts = ContactResolver(app)
    private val launcher = AppLauncher(app) { app.isVisible }
    private val privileged = PrivilegedCommandExecutor(app)
    val engine = AssistantEngine(
        scope = scope,
        speech = SpeechRecognitionManager(app),
        tts = tts,
        wakeWord = wakeWord,
        router = CommandRouter(
            reboot = RebootController(owner::reboot, shizuku::refresh, privileged::reboot, localAdb::reboot),
            apps = launcher,
            phone = PhoneController(app, contacts),
            status = status,
            whatsApp = WhatsAppController(app, contacts, launcher),
            web = WebAndMaps(app, launcher),
            music = MusicController(app, launcher),
            memory = memory,
        ),
        ai = AiInterpreter(),
        settings = settings,
        history = history,
        country = contacts::country,
        memory = memory,
        audio = audio,
    )
}

object Notifications {
    const val CHANNEL_WAKE = "wake_listener"
    const val CHANNEL_REMINDER = "reminders"
    const val CHANNEL_SETUP = "setup"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_WAKE, context.getString(R.string.channel_wake), NotificationManager.IMPORTANCE_LOW)
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_REMINDER, context.getString(R.string.channel_reminder), NotificationManager.IMPORTANCE_DEFAULT)
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_SETUP, context.getString(R.string.channel_setup), NotificationManager.IMPORTANCE_HIGH)
        )
        // Channel left behind by the Hey CCA version.
        manager.deleteNotificationChannel("heycca_wake_listener")
    }
}
