package ke.co.converters.heycca.adb

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import android.util.Log
import io.github.muntashirakon.adb.AdbPairingRequiredException
import ke.co.converters.heycca.shizuku.PrivilegedResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * Restarts the phone through its own Wireless debugging, without the Shizuku app.
 *
 * The connection exists only while a restart is being sent. Exactly two requests can ever be made:
 * the restart, and granting this app the permission to switch Wireless debugging on.
 */
class LocalAdb(private val context: Context) {
    private val preferences = context.getSharedPreferences("local_adb", Context.MODE_PRIVATE)
    private val ports = AdbPortFinder(context)
    private val lock = Mutex()
    private var identity: AdbIdentity? = null

    private val _ready = MutableStateFlow(readReady())
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private fun readReady() = preferences.getBoolean(PAIRED, false) && hasPermission()

    private fun hasPermission() =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private fun identity() = identity ?: AdbIdentity.loadOrCreate(context).also { identity = it }

    fun refresh() {
        _ready.value = readReady()
    }

    suspend fun findPairingPort(): Int = ports.ports(AdbPortFinder.PAIRING).first()

    /** Returns null when setup is complete, otherwise what went wrong. */
    suspend fun pair(port: Int, code: String): String? = lock.withLock {
        withContext(Dispatchers.IO) {
            try {
                identity().pair(AdbPortFinder.LOOPBACK, port, code)
            } catch (e: Exception) {
                Log.w(TAG, "Pairing failed", e)
                return@withContext "The code wasn't accepted. Close the code window, open a new one and try again."
            }
            preferences.edit().putBoolean(PAIRED, true).apply()
            Log.i(TAG, "Paired with Wireless debugging")
            try {
                if (!connect(15_000)) return@withContext "Paired, but Wireless debugging didn't answer. Turn it off and on, then pair again."
                if (!hasPermission()) grantPermission()
            } catch (e: Exception) {
                Log.w(TAG, "Setup after pairing failed", e)
                return@withContext "Paired, but the connection failed: ${e.message}"
            } finally {
                disconnect()
            }
            refresh()
            if (ready.value) null
            else "Paired, but Android refused one permission. Turn on USB debugging (Security settings) in Developer options, then pair again."
        }
    }

    private suspend fun grantPermission() {
        val stream = identity().openStream("shell:pm grant ${context.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}")
        val output = try {
            stream.openInputStream().bufferedReader().readText().trim()
        } catch (_: IOException) {
            // The library reports the normal end of a command as an error.
            ""
        }
        if (output.isNotEmpty()) Log.w(TAG, "Permission request answered: ${output.take(200)}")
        withTimeoutOrNull(3_000) { while (!hasPermission()) delay(100) }
    }

    /** Null when this method was never set up. */
    suspend fun reboot(): PrivilegedResult? {
        refresh()
        if (!ready.value) return null
        return lock.withLock { withContext(Dispatchers.IO) { rebootOnce() } }
    }

    private suspend fun rebootOnce(): PrivilegedResult {
        if (!onWifi()) return PrivilegedResult.Failed("Connect to your usual Wi-Fi first, then ask me again")
        val wasOn = wirelessDebugging
        if (!wasOn) {
            preferences.edit().putBoolean(TURNED_ON, true).commit()
            wirelessDebugging = true
        }
        var sent = false
        try {
            var connected = connect(10_000)
            if (!connected) {
                // One fresh start per command, never a loop.
                Log.i(TAG, "Switching Wireless debugging off and on once")
                wirelessDebugging = false
                delay(1_500)
                wirelessDebugging = true
                connected = connect(15_000)
            }
            if (!connected) {
                return PrivilegedResult.Failed(
                    if (wirelessDebugging) "Wireless debugging is on but didn't answer"
                    else "Android switched Wireless debugging off. Allow it on this Wi-Fi network in Developer options"
                )
            }
            Log.i(TAG, "Restarting through this phone's Wireless debugging")
            identity().openStream("reboot:")
            sent = true
            delay(4_000)
            return PrivilegedResult.Dispatched
        } catch (_: AdbPairingRequiredException) {
            preferences.edit().putBoolean(PAIRED, false).apply()
            refresh()
            return PrivilegedResult.Failed("The pairing has expired. Pair Hey P again in my settings")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Wireless debugging restart failed", e)
            return PrivilegedResult.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            if (!sent) {
                disconnect()
                if (!wasOn) restoreWirelessDebugging()
            }
        }
    }

    private suspend fun connect(timeout: Long): Boolean {
        val port = withTimeoutOrNull(timeout) { ports.ports(AdbPortFinder.CONNECT).first() } ?: return false
        return try {
            identity().connect(AdbPortFinder.LOOPBACK, port)
            identity().isConnected
        } catch (e: AdbPairingRequiredException) {
            throw e
        } catch (e: IOException) {
            Log.w(TAG, "Connection attempt failed", e)
            false
        }
    }

    private fun disconnect() {
        try {
            identity?.disconnect()
        } catch (_: Exception) {
        }
    }

    /** Leaves debugging the way the user had it. Also called after the phone has restarted. */
    fun restoreWirelessDebugging() {
        if (!preferences.getBoolean(TURNED_ON, false)) return
        preferences.edit().remove(TURNED_ON).apply()
        if (hasPermission()) wirelessDebugging = false
    }

    fun forget() {
        preferences.edit().remove(PAIRED).apply()
        AdbIdentity.delete(context)
        identity = null
        refresh()
    }

    private var wirelessDebugging: Boolean
        get() = Settings.Global.getInt(context.contentResolver, WIRELESS_DEBUGGING, 0) == 1
        set(on) {
            Settings.Global.putInt(context.contentResolver, WIRELESS_DEBUGGING, if (on) 1 else 0)
        }

    private fun onWifi(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        return manager.allNetworks.any {
            manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }

    private companion object {
        const val TAG = "HeyP"
        const val PAIRED = "paired"
        const val TURNED_ON = "turned_on_by_p"
        const val WIRELESS_DEBUGGING = "adb_wifi_enabled"
    }
}
