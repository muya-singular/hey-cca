package ke.co.converters.heycca.shizuku

import ke.co.converters.heycca.device.OwnerReboot

sealed interface RebootOutcome {
    data object Dispatched : RebootOutcome
    data class Unavailable(val message: String) : RebootOutcome
}

/** Tries each restart method that is set up, and reports the most useful reason if none works. */
class RebootController(
    private val rebootAsOwner: () -> OwnerReboot,
    private val currentState: () -> ShizukuState,
    private val rebootWithShizuku: suspend () -> PrivilegedResult,
    /** Null when Hey P hasn't been paired with Wireless debugging. */
    private val rebootWithWirelessDebugging: suspend () -> PrivilegedResult?,
) {
    suspend fun reboot(): RebootOutcome {
        when (val owner = rebootAsOwner()) {
            OwnerReboot.Dispatched -> return RebootOutcome.Dispatched
            is OwnerReboot.Refused -> return RebootOutcome.Unavailable(owner.message)
            OwnerReboot.NotOwner -> Unit
        }
        // Shizuku is quickest while it happens to be running, because it is already connected.
        val state = currentState()
        val shizuku = if (state == ShizukuState.READY) rebootWithShizuku() else null
        if (shizuku == PrivilegedResult.Dispatched) return RebootOutcome.Dispatched

        return when (val direct = rebootWithWirelessDebugging()) {
            PrivilegedResult.Dispatched -> RebootOutcome.Dispatched
            is PrivilegedResult.Failed -> RebootOutcome.Unavailable("I couldn't restart the phone. ${direct.reason}.")
            null -> RebootOutcome.Unavailable(
                if (shizuku is PrivilegedResult.Failed) "The restart didn't go through. ${shizuku.reason}."
                else explain(state)
            )
        }
    }

    private fun explain(state: ShizukuState) = when (state) {
        ShizukuState.NEEDS_PERMISSION -> "I can't restart the phone yet. Allow Hey P in Shizuku first."
        ShizukuState.DENIED ->
            "I can't restart the phone because Shizuku access was denied. Turn on Hey P under authorized applications in Shizuku."
        ShizukuState.UNSUPPORTED -> "I can't restart the phone because this Shizuku version is too old."
        ShizukuState.NOT_INSTALLED ->
            "I can't restart the phone because Shizuku isn't installed. You can set up restarting without it in my settings."
        else -> "I can't restart the phone because Shizuku isn't running. You can set up restarting without it in my settings."
    }
}
