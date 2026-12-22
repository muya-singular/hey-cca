package ke.co.converters.heycca.device

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import java.text.DateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

class DeviceStatusManager(private val context: Context) {
    fun batteryPercent(): Int =
        context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    fun battery(): ActionResult {
        val level = batteryPercent()
        if (level !in 0..100) return ActionResult(false, "I couldn't read the battery level.")
        val charging = context.getSystemService(BatteryManager::class.java).isCharging
        return ActionResult(true, "Your battery is at $level percent" + if (charging) " and charging." else ".")
    }

    /** "Wi-Fi", "Mobile data", another transport, or null when offline. */
    fun networkName(): String? {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return null
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return null
        return when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            else -> "Another connection"
        }
    }

    fun network(): ActionResult = ActionResult(
        true, networkName()?.let { "You're online using ${if (it == "Wi-Fi") it else it.lowercase()}." } ?: "You're offline."
    )

    fun time() = ActionResult(true, "It's ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())}.")
    fun date() = ActionResult(
        true, "Today is ${LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))}."
    )
}
