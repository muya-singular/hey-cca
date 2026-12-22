package ke.co.converters.heycca.shizuku

sealed interface RebootOutcome {
    data object Dispatched : RebootOutcome
    data class Unavailable(val message: String) : RebootOutcome
}

class RebootController(
    private val currentState: () -> ShizukuState,
    private val execute: suspend () -> PrivilegedResult,
) {
    suspend fun reboot(): RebootOutcome {
        when (currentState()) {
            ShizukuState.READY -> Unit
            ShizukuState.NOT_INSTALLED -> return RebootOutcome.Unavailable(
                "I can't restart the phone because Shizuku isn't installed."
            )
            ShizukuState.NOT_RUNNING -> return RebootOutcome.Unavailable(
                "I can't restart the phone because Shizuku isn't running. Open Shizuku and start it first."
            )
            ShizukuState.UNSUPPORTED -> return RebootOutcome.Unavailable(
                "I can't restart the phone because this Shizuku version is too old."
            )
            ShizukuState.NEEDS_PERMISSION -> return RebootOutcome.Unavailable(
                "I can't restart the phone yet. Allow Hey P in Shizuku first."
            )
            ShizukuState.DENIED -> return RebootOutcome.Unavailable(
                "I can't restart the phone because Shizuku access was denied. Turn on Hey P under authorized applications in Shizuku."
            )
        }
        return when (val result = execute()) {
            PrivilegedResult.Dispatched -> RebootOutcome.Dispatched
            is PrivilegedResult.Failed -> RebootOutcome.Unavailable("The restart didn't go through. ${result.reason}.")
        }
    }
}
