package ke.co.converters.heycca

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.lifecycleScope
import ke.co.converters.heycca.adb.PairingService
import ke.co.converters.heycca.data.memory.UserMemory
import ke.co.converters.heycca.data.settings.AssistantSettings
import ke.co.converters.heycca.security.PermissionManager
import ke.co.converters.heycca.shizuku.ShizukuManager
import ke.co.converters.heycca.shizuku.ShizukuState
import ke.co.converters.heycca.ui.screens.Access
import ke.co.converters.heycca.ui.screens.HistoryScreen
import ke.co.converters.heycca.ui.screens.HomeScreen
import ke.co.converters.heycca.ui.screens.SettingsActions
import ke.co.converters.heycca.ui.screens.SettingsScreen
import ke.co.converters.heycca.ui.theme.HeyPTheme
import ke.co.converters.heycca.voice.AssistantService
import ke.co.converters.heycca.voice.WakeStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    private enum class Screen { HOME, SETTINGS, HISTORY }

    private val graph get() = (application as HeyPApplication).graph
    private var refreshes by mutableIntStateOf(0)
    private var afterPermission: (() -> Unit)? = null

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        refreshes++
        val next = afterPermission
        afterPermission = null
        if (results[Manifest.permission.RECORD_AUDIO] == false) {
            toast("P needs the microphone to hear you. Allow it in App info.")
        } else {
            next?.invoke()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent {
            HeyPTheme { Surface(Modifier.fillMaxSize()) { Box(Modifier.safeDrawingPadding()) { Content() } } }
        }
        if (savedInstanceState == null) graph.engine.greetOnce()
    }

    override fun onResume() {
        super.onResume()
        refreshes++
        graph.shizuku.refresh()
        graph.localAdb.refresh()
        NotificationManagerCompat.from(this).cancel(BootReceiver.REMINDER_ID)
        lifecycleScope.launch {
            // Android only lets the microphone service start while the app is on screen.
            if (graph.settings.flow.first().wakeWordEnabled && PermissionManager.hasMicrophone(this@MainActivity)) {
                graph.wakeWord.start()
            }
        }
    }

    @Composable
    private fun Content() {
        var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
        val state by graph.engine.state.collectAsState()
        val shizuku by graph.shizuku.state.collectAsState()
        val paired by graph.localAdb.ready.collectAsState()
        val wake by graph.wakeWord.status.collectAsState()
        val settings by graph.settings.flow.collectAsState(AssistantSettings())
        BackHandler(screen != Screen.HOME) { screen = Screen.HOME }

        when (screen) {
            Screen.HOME -> {
                val battery = remember(refreshes, state.phase) { graph.status.batteryPercent() }
                val network = remember(refreshes, state.phase) { graph.status.networkName() }
                HomeScreen(
                    state, shizuku, paired || remember(refreshes) { graph.owner.isActive },
                    remember(refreshes) { AssistantService.isDefaultAssistant(this) }, wake, settings.wakePhrase.label, battery, network,
                    onMicrophone = { withPermissions(Manifest.permission.RECORD_AUDIO) { graph.engine.onMicrophoneButton() } },
                    onText = graph.engine::submitText,
                    onShizuku = { if (shizuku == ShizukuState.NEEDS_PERMISSION) graph.shizuku.requestPermission() else screen = Screen.SETTINGS },
                    onWakeToggle = ::setWakeWord,
                    onAssistantSetup = ::openAssistantSettings,
                    onHistory = { screen = Screen.HISTORY },
                    onSettings = { screen = Screen.SETTINGS },
                )
            }
            Screen.HISTORY -> {
                val entries by graph.history.entries.collectAsState(emptyList())
                HistoryScreen(entries, { launch { graph.history.clear() } }, { screen = Screen.HOME })
            }
            Screen.SETTINGS -> {
                val voices by graph.tts.voices.collectAsState()
                val memory by graph.memory.memory.collectAsState(UserMemory())
                SettingsScreen(
                    settings, voices, shizuku, remember(refreshes) { graph.owner.isActive }, paired, memory,
                    diagnostics = remember(refreshes, shizuku) { graph.shizuku.diagnostics() },
                    access = remember(refreshes) { accessList() },
                    actions = SettingsActions(
                        update = { change -> launch { graph.settings.update(change) } },
                        updateWake = { change -> launch { graph.settings.update(change); restartWakeWord() } },
                        saveKey = ::saveKey,
                        connectShizuku = graph.shizuku::requestPermission,
                        openShizuku = ::openShizuku,
                        releaseOwner = {
                            toast(if (graph.owner.release()) "Hey P is no longer the device owner" else "Android refused that change")
                            refreshes++
                        },
                        openDeveloperOptions = { open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) },
                        startPairing = ::startPairing,
                        forgetPairing = { graph.localAdb.forget() },
                        forgetMemory = { launch { graph.memory.clear() } },
                        clearHistory = { launch { graph.history.clear() }; toast("History cleared") },
                    ),
                    onBack = { screen = Screen.HOME },
                )
            }
        }
    }

    private fun launch(block: suspend () -> Unit) {
        graph.scope.launch { block() }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun withPermissions(vararg needed: String, then: () -> Unit) {
        val missing = needed.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) return then()
        afterPermission = then
        permissions.launch(missing.toTypedArray())
    }

    private fun setWakeWord(on: Boolean) {
        if (!on) {
            graph.wakeWord.stop()
            launch { graph.settings.update { it.copy(wakeWordEnabled = false) } }
            return
        }
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) needed += Manifest.permission.POST_NOTIFICATIONS
        withPermissions(*needed.toTypedArray()) {
            launch { graph.settings.update { it.copy(wakeWordEnabled = true) } }
            graph.wakeWord.start()?.let(::toast)
        }
    }

    private suspend fun restartWakeWord() {
        if (graph.wakeWord.status.value == WakeStatus.Off) return
        graph.wakeWord.stop()
        withTimeoutOrNull(3_000) { graph.wakeWord.status.first { it == WakeStatus.Off || it is WakeStatus.Failed } }
        graph.wakeWord.start()?.let(::toast)
    }

    private fun saveKey(key: String?) = launch {
        try {
            graph.settings.setOpenAiKey(key)
            toast(if (key == null) "Key removed" else "Key saved on this phone")
        } catch (_: Exception) {
            toast("The key couldn't be saved securely on this phone.")
        }
    }

    private fun openShizuku() {
        val launch = packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
        open(launch ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
    }

    private fun startPairing() {
        val begin = {
            PairingService.start(this)
            // Scrolls to, and highlights, the Wireless debugging row.
            val row = "toggle_adb_wireless"
            open(
                Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                    .putExtra(":settings:fragment_args_key", row)
                    .putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", row) })
            )
        }
        if (Build.VERSION.SDK_INT < 30) return toast("This needs Android 11 or later.")
        if (Build.VERSION.SDK_INT >= 33) withPermissions(Manifest.permission.POST_NOTIFICATIONS) {
            if (PermissionManager.hasNotifications(this)) begin() else toast("Allow notifications, because the code is entered there.")
        } else begin()
    }

    private fun openAssistantSettings() {
        toast("Choose Digital assistant app, then Hey P")
        open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            toast("This phone doesn't offer that screen.")
        }
    }

    @SuppressLint("BatteryLife")
    private fun accessList(): List<Access> {
        val self = Uri.parse("package:$packageName")
        val list = mutableListOf(
            Access("Default assistant", "Lets P listen again by itself after a restart", AssistantService.isDefaultAssistant(this)) {
                openAssistantSettings()
            },
            Access("Microphone", "To hear commands and the wake phrase", PermissionManager.hasMicrophone(this)) {
                withPermissions(Manifest.permission.RECORD_AUDIO) {}
            },
            Access("Calls and contacts", "For “call Dad” and WhatsApp messages", PermissionManager.hasCalls(this) && PermissionManager.hasContacts(this)) {
                withPermissions(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS) {}
            },
            Access("Display over other apps", "Lets P open apps while you use something else", PermissionManager.canOpenAppsInBackground(this)) {
                open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, self))
            },
            Access("Unrestricted battery", "Keeps background listening alive", PermissionManager.ignoresBatteryOptimization(this)) {
                open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            },
        )
        if (Build.VERSION.SDK_INT >= 33) list.add(
            2, Access("Notifications", "Shows when P is listening", PermissionManager.hasNotifications(this)) {
                withPermissions(Manifest.permission.POST_NOTIFICATIONS) {}
            }
        )
        return list
    }
}
