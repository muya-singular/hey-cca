package ke.co.converters.heycca.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.DeadObjectException
import android.os.IBinder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku

sealed interface PrivilegedResult {
    data object Dispatched : PrivilegedResult
    data class Failed(val reason: String) : PrivilegedResult
}

/** Binds the Shizuku UserService, runs the single allowed operation and cleans up. */
class PrivilegedCommandExecutor(context: Context) {
    private val args = Shizuku.UserServiceArgs(
        ComponentName(context.packageName, PrivilegedCommandUserService::class.java.name)
    ).daemon(false).processNameSuffix("privileged").tag("hey-p-privileged").version(SERVICE_VERSION)

    suspend fun reboot(): PrivilegedResult {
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
        const val SERVICE_VERSION = 10
        const val BIND_TIMEOUT_MS = 12_000L
    }
}
