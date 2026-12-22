package ke.co.converters.heycca.shizuku

import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Runs in a separate process under Shizuku's shell identity. It exposes one fixed operation and
 * never accepts a command string from the app.
 */
class PrivilegedCommandUserService : IPrivilegedCommandService.Stub() {

    override fun reboot(): String {
        val first = run("/system/bin/reboot")
        if (first == null) return DISPATCHED
        // Same operation through the system power service, in case the binary was refused.
        val second = run("/system/bin/svc", "power", "reboot")
        return if (second == null) DISPATCHED else "reboot: $first; svc power reboot: $second"
    }

    /** Returns null if the command was accepted, otherwise the reason it failed. */
    private fun run(vararg command: String): String? {
        var process: Process? = null
        return try {
            process = ProcessBuilder(*command).redirectErrorStream(true).start()
            process.outputStream.close()
            // On success `reboot` waits for the system to go down, so still running means accepted.
            if (!process.waitFor(WAIT_SECONDS, TimeUnit.SECONDS)) return null
            val code = process.exitValue()
            if (code == 0) return null
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim().take(200)
            "exit code $code $output".trim()
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        } finally {
            // A finished process only needs its streams closed. A pending reboot must not be killed.
            process?.takeIf { !it.isAlive }?.destroy()
        }
    }

    override fun destroy() {
        exitProcess(0)
    }

    companion object {
        const val DISPATCHED = "REBOOT_DISPATCHED"
        const val WAIT_SECONDS = 3L
    }
}
