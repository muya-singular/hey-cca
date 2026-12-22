package ke.co.converters.heycca.voice

import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.util.Log
import ke.co.converters.heycca.HeyPApplication
import ke.co.converters.heycca.MainActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Active when the user picks Hey P as the default digital assistant. Android keeps the assistant
 * running and starts it after every restart, and lets only it reopen the microphone from the
 * background, so this is what makes "always listening" possible.
 */
class AssistantService : VoiceInteractionService() {
    private val graph get() = (application as HeyPApplication).graph

    override fun onReady() {
        super.onReady()
        graph.scope.launch {
            // The microphone can be unavailable for a moment while the phone is still starting.
            repeat(6) {
                if (!graph.settings.flow.first().wakeWordEnabled) return@launch
                if (graph.wakeWord.status.value.let { it is WakeStatus.Listening || it is WakeStatus.Paused }) return@launch
                val problem = graph.wakeWord.start()
                Log.i("HeyP", "Assistant service asked to listen: ${problem ?: "ok"}")
                delay(5_000)
            }
        }
    }

    override fun onLaunchVoiceAssistFromKeyguard() = graph.engine.onWakeWord()

    companion object {
        fun isDefaultAssistant(context: Context) =
            context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT)
    }
}

/** The assistant gesture or a long press on the power button starts P like the wake phrase does. */
class AssistantSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?) = object : VoiceInteractionSession(this) {
        override fun onPrepareShow(args: Bundle?, showFlags: Int) = setUiEnabled(false)

        override fun onShow(args: Bundle?, showFlags: Int) {
            super.onShow(args, showFlags)
            if (!context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                startAssistantActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            (application as HeyPApplication).graph.engine.onWakeWord()
            hide()
        }
    }
}

/** Android requires every assistant to name a recognizer. P itself uses the phone's own one. */
class PlaceholderRecognitionService : RecognitionService() {
    override fun onStartListening(intent: Intent?, callback: Callback) = callback.error(SpeechRecognizer.ERROR_CLIENT)
    override fun onStopListening(callback: Callback) = Unit
    override fun onCancel(callback: Callback) = Unit
}
