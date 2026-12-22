package ke.co.converters.heycca.device

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.util.Log

class OwnerReceiver : DeviceAdminReceiver()

sealed interface OwnerReboot {
    data object NotOwner : OwnerReboot
    data object Dispatched : OwnerReboot
    data class Refused(val message: String) : OwnerReboot
}

/** Android's own restart command. It needs a one-time setup and works without Shizuku or Wi-Fi. */
class DeviceOwner(private val context: Context) {
    private val policy = context.getSystemService(DevicePolicyManager::class.java)
    private val admin = ComponentName(context, OwnerReceiver::class.java)

    val isActive: Boolean get() = policy.isDeviceOwnerApp(context.packageName)

    fun reboot(): OwnerReboot {
        if (!isActive) return OwnerReboot.NotOwner
        return try {
            Log.i("HeyP", "Restarting as device owner")
            policy.reboot(admin)
            OwnerReboot.Dispatched
        } catch (_: IllegalStateException) {
            OwnerReboot.Refused("Android won't restart the phone during a call. Ask me again when it ends.")
        } catch (e: Exception) {
            Log.w("HeyP", "Device owner restart failed", e)
            OwnerReboot.NotOwner
        }
    }

    @Suppress("DEPRECATION")
    fun release(): Boolean = try {
        policy.clearDeviceOwnerApp(context.packageName)
        !isActive
    } catch (_: SecurityException) {
        false
    }

    companion object {
        const val SETUP_COMMAND = "dpm set-device-owner ke.co.converters.heycca/.device.OwnerReceiver"
    }
}
