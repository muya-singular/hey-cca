package ke.co.converters.heycca.shizuku

import android.os.RemoteException
import java.io.IOException

/**
 * Shizuku UserService. It deliberately exposes one fixed operation rather
 * than accepting arbitrary shell commands from the app.
 */
class PrivilegedCommandUserService : IPrivilegedCommandService.Stub() {

    @Throws(RemoteException::class)
    override fun reboot(): String {
        return try {
            Runtime.getRuntime().exec(arrayOf("reboot"))
            "REBOOT_DISPATCHED"
        } catch (e: IOException) {
            throw RemoteException("Could not start reboot: ${e.message}")
        } catch (e: SecurityException) {
            throw RemoteException("Reboot permission was denied: ${e.message}")
        }
    }

    override fun destroy() {
        System.exit(0)
    }
}
