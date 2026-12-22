package ke.co.converters.heycca.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.DeadObjectException
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

sealed interface PrivilegedResult {
    data object Dispatched : PrivilegedResult
    data class Failed(val reason: String) : PrivilegedResult
}

/**
 * Runs the single allowed operation, a restart, with Shizuku's shell identity.
 *
 * Shizuku runs the fixed command itself first. Its UserService is the backup: on the target
 * Redmi (HyperOS 3) that service never starts, although Shizuku is running and authorized.
 */
class PrivilegedCommandExecutor(context: Context) {
    private val args = Shizuku.UserServiceArgs(
        ComponentName(context.packageName, PrivilegedCommandUserService::class.java.name)
    ).daemon(false).processNameSuffix("privileged").tag("hey-p-privileged").version(SERVICE_VERSION)

    suspend fun reboot(): PrivilegedResult {
        val direct = withContext(Dispatchers.IO) { rebootDirectly() }
        if (direct == null) return PrivilegedResult.Dispatched
        Log.w(TAG, "Direct restart failed: $direct")
        return when (val backup = rebootWithUserService()) {
            PrivilegedResult.Dispatched -> backup
            is PrivilegedResult.Failed -> PrivilegedResult.Failed("$direct. Backup method: ${backup.reason}")
        }
    }

    /** Returns null once a restart command was accepted, otherwise why both were refused. */
    private fun rebootDirectly(): String? {
        val failures = mutableListOf<String>()
        for (command in REBOOT_COMMANDS) {
            val name = command.joinToString(" ")
            Log.i(TAG, "Asking Shizuku to run: $name")
            try {
                val shizuku = IShizukuService.Stub.asInterface(Shizuku.getBinder() ?: return "Shizuku disconnected")
                val process = shizuku.newProcess(command, null, null)
                if (!process.waitForTimeout(COMMAND_WAIT_SECONDS, TimeUnit.SECONDS.name)) {
                    // `reboot` normally never returns. Still being here means it may be stuck, so try the next one.
                    failures += "$name did not finish"
                    continue
                }
                val code = process.exitValue()
                if (code == 0) return null
                val error = ParcelFileDescriptor.AutoCloseInputStream(process.errorStream)
                    .bufferedReader().use { it.readText() }.trim().take(200)
                failures += "$name: exit code $code $error".trim()
            } catch (_: DeadObjectException) {
                // The system went down while the command was running.
                return null
            } catch (e: Exception) {
                failures += "$name: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        return failures.joinToString("; ")
    }

    private suspend fun rebootWithUserService(): PrivilegedResult {
        val connected = CompletableDeferred<IBinder>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null && binder.pingBinder()) connected.complete(binder)
                else connected.completeExceptionally(IllegalStateException("Shizuku returned a dead connection"))
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                connected.completeExceptionally(IllegalStateException("The Shizuku service disconnected"))
            }
        }
        var dispatched = false
        return try {
            Shizuku.bindUserService(args, connection)
            val binder = withTimeout(BIND_TIMEOUT_MS) { connected.await() }
            val answer = withContext(Dispatchers.IO) {
                try {
                    IPrivilegedCommandService.Stub.asInterface(binder).reboot()
                } catch (_: DeadObjectException) {
                    // The system went down while the call was in progress.
                    PrivilegedCommandUserService.DISPATCHED
                }
            }
            dispatched = answer == PrivilegedCommandUserService.DISPATCHED
            if (dispatched) PrivilegedResult.Dispatched else PrivilegedResult.Failed(answer ?: "no answer")
        } catch (_: TimeoutCancellationException) {
            PrivilegedResult.Failed("Shizuku did not start the service within ${BIND_TIMEOUT_MS / 1000} seconds")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PrivilegedResult.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            // Removing the service kills its process, so leave a pending reboot alone.
            if (!dispatched) {
                try {
                    Shizuku.unbindUserService(args, connection, true)
                } catch (_: Exception) {
                }
            }
        }
    }

    private companion object {
        const val TAG = "HeyP"
        const val COMMAND_WAIT_SECONDS = 6L
        val REBOOT_COMMANDS = listOf(arrayOf("/system/bin/reboot"), arrayOf("/system/bin/svc", "power", "reboot"))
        const val SERVICE_VERSION = 10
        const val BIND_TIMEOUT_MS = 12_000L
    }
}
