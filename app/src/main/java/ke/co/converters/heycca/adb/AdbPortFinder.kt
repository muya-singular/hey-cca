package ke.co.converters.heycca.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.io.IOException
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket

/**
 * Finds the port Wireless debugging uses on this phone. Announcements from any other device on the
 * network are ignored, and callers connect to the loopback address only.
 */
class AdbPortFinder(private val context: Context) {
    @Suppress("DEPRECATION")
    fun ports(type: String): Flow<Int> = callbackFlow {
        val nsd = context.getSystemService(NsdManager::class.java)

        fun resolve(service: NsdServiceInfo, attempt: Int) {
            nsd.resolveService(service, object : NsdManager.ResolveListener {
                override fun onServiceResolved(info: NsdServiceInfo) {
                    if (isThisPhone(info) && isInUse(info.port)) trySend(info.port)
                }

                override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
                    // Only one lookup may run at a time on older versions.
                    if (attempt < 5) context.mainThreadHandler.postDelayed({ resolve(service, attempt + 1) }, 400)
                }
            })
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(service: NsdServiceInfo) = resolve(service, 0)
            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) {
                close(IOException("Android couldn't search for Wireless debugging (error $error)"))
            }
        }
        nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
        awaitClose {
            try {
                nsd.stopServiceDiscovery(listener)
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun isThisPhone(info: NsdServiceInfo): Boolean {
        val host = info.host ?: return false
        return try {
            NetworkInterface.getByInetAddress(host) != null
        } catch (_: IOException) {
            false
        }
    }

    /** An old announcement can outlive its port, so check that something really listens there. */
    private fun isInUse(port: Int): Boolean = try {
        ServerSocket().use { it.bind(InetSocketAddress(LOOPBACK, port), 1) }
        false
    } catch (_: IOException) {
        true
    }

    companion object {
        const val LOOPBACK = "127.0.0.1"
        const val PAIRING = "_adb-tls-pairing._tcp"
        const val CONNECT = "_adb-tls-connect._tcp"
    }
}

private val Context.mainThreadHandler get() = android.os.Handler(mainLooper)
