package ke.co.converters.heycca.voice

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import ke.co.converters.heycca.security.PermissionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

sealed interface WakeStatus {
    data object Off : WakeStatus
    data object Starting : WakeStatus
    data object Listening : WakeStatus
    data object Paused : WakeStatus
    /** Still switched on, for example while another app holds the microphone. */
    data class Retrying(val reason: String) : WakeStatus
    data class Failed(val reason: String) : WakeStatus
}

/**
 * Shares the single microphone between the wake-word service and speech recognition.
 *
 * The service is paused, never stopped, while a command is being heard. Android 14+ refuses to
 * start a microphone service from the background, so a stopped one could not come back.
 */
class WakeWordManager(private val context: Context) {
    private val _status = MutableStateFlow<WakeStatus>(WakeStatus.Off)
    val status: StateFlow<WakeStatus> = _status.asStateFlow()

    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused.asStateFlow()
    private val microphoneInUse = MutableStateFlow(false)

    /** Must be called while the app is on screen, or from [AssistantService]. Returns the problem, or null when starting. */
    fun start(): String? {
        if (!PermissionManager.hasMicrophone(context)) return "Allow microphone access first."
        if (_status.value.let { it is WakeStatus.Listening || it is WakeStatus.Paused || it is WakeStatus.Starting || it is WakeStatus.Retrying }) return null
        return try {
            _status.value = WakeStatus.Starting
            ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
            null
        } catch (e: Exception) {
            _status.value = WakeStatus.Failed(e.message ?: "Android refused to start listening")
            "Android wouldn't start background listening. Open Hey P and try again."
        }
    }

    fun stop() {
        context.stopService(Intent(context, WakeWordService::class.java))
    }

    suspend fun pauseAndReleaseMicrophone() {
        _paused.value = true
        withTimeoutOrNull(2_000) { microphoneInUse.first { !it } }
    }

    fun resume() {
        _paused.value = false
    }

    internal fun pauseFromDetector() {
        _paused.value = true
    }

    internal fun report(status: WakeStatus, usingMicrophone: Boolean) {
        microphoneInUse.value = usingMicrophone
        _status.value = status
    }
}
