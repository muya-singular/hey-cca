package ke.co.converters.heycca.shizuku

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

enum class ShizukuState { NOT_INSTALLED, NOT_RUNNING, UNSUPPORTED, NEEDS_PERMISSION, DENIED, READY }

/** Watches the Shizuku server and this app's authorization. Purely event driven: no polling. */
class ShizukuManager(private val context: Context) {
    private val _state = MutableStateFlow(ShizukuState.NOT_RUNNING)
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    private val onReceived = Shizuku.OnBinderReceivedListener { refresh() }
    private val onDead = Shizuku.OnBinderDeadListener { refresh() }
    private val onPermission = Shizuku.OnRequestPermissionResultListener { code, _ ->
        if (code == REQUEST_CODE) refresh()
    }

    fun start() {
        Shizuku.addBinderReceivedListenerSticky(onReceived)
        Shizuku.addBinderDeadListener(onDead)
        Shizuku.addRequestPermissionResultListener(onPermission)
        refresh()
    }

    /** Also called whenever the screen returns, since authorization can be revoked in Shizuku. */
    fun refresh(): ShizukuState = readState().also { _state.value = it }

    private fun readState(): ShizukuState = try {
        when {
            !Shizuku.pingBinder() -> if (installedVersion() == null) ShizukuState.NOT_INSTALLED else ShizukuState.NOT_RUNNING
            Shizuku.isPreV11() -> ShizukuState.UNSUPPORTED
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> ShizukuState.READY
            Shizuku.shouldShowRequestPermissionRationale() -> ShizukuState.DENIED
            else -> ShizukuState.NEEDS_PERMISSION
        }
    } catch (_: Exception) {
        // The server can die between the ping and the next call.
        ShizukuState.NOT_RUNNING
    }

    fun requestPermission() {
        if (refresh() == ShizukuState.NEEDS_PERMISSION) {
            try {
                Shizuku.requestPermission(REQUEST_CODE)
            } catch (_: Exception) {
                refresh()
            }
        }
    }

    fun installedVersion(): String? = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0).versionName
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    fun diagnostics(): List<Pair<String, String>> {
        val rows = mutableListOf("Shizuku app" to (installedVersion() ?: "Not installed"))
        rows += "Server" to if (Shizuku.pingBinder()) "Running" else "Not running"
        try {
            if (Shizuku.pingBinder()) {
                rows += "Server API" to Shizuku.getVersion().toString()
                rows += "Runs as" to when (val uid = Shizuku.getUid()) {
                    0 -> "root"
                    2000 -> "shell (ADB)"
                    else -> "uid $uid"
                }
            }
        } catch (_: Exception) {
            rows += "Server API" to "Connection lost"
        }
        rows += "Wireless debugging" to readWirelessDebugging()
        return rows
    }

    /** Read only. This app never toggles debugging settings. */
    private fun readWirelessDebugging(): String = try {
        when (Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled")) {
            1 -> "On"
            else -> "Off"
        }
    } catch (_: Exception) {
        "Hidden by Android"
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE = 7301
    }
}
