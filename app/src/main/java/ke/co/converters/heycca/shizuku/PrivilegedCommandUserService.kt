package ke.co.converters.heycca.shizuku

import android.os.RemoteException
import ke.co.converters.heycca.shizuku.IPrivilegedCommandService
import java.io.IOException

/**
 * Runs inside Shizuku's shell-identity UserService process.
 * Exposes only a fixed reboot operation; arbitrary shell strings are never accepted.
 */
class PrivilegedCommandUserService : IPrivilegedCommandService.Stub() {

    @Throws(RemoteException::class)
    override fun reboot(): String {
        return try {
            // Starting this fixed executable is the dispatch boundary. The device may
            // terminate this Binder connection immediately as the reboot begins.
            Runtime.getRuntime().exec(arrayOf("reboot"))
            "REBOOT_DISPATCHED"
        } catch (error: IOException) {
            throw RemoteException("Unable to dispatch reboot: ${error.message}")
        } catch (error: SecurityException) {
            throw RemoteException("Shell identity cannot execute reboot: ${error.message}")
        }
    }

    override fun destroy() {
        System.exit(0)
    }
}
