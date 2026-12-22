package ke.co.converters.heycca.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed interface SpeechResult {
    data class Heard(val alternatives: List<String>) : SpeechResult
    data object Nothing : SpeechResult
    data class Failed(val message: String) : SpeechResult
}

/** One-shot command recognition. Every method must be called on the main thread. */
class SpeechRecognitionManager(private val context: Context) {
    private var active: SpeechRecognizer? = null

    fun isAvailable() = recognizer() != null

    /**
     * The phone's speech service. Never this app's placeholder, which Android may select when
     * Hey P is the default assistant.
     */
    private fun recognizer(): ComponentName? {
        val installed = context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
            .filter { it.packageName != context.packageName }
        val chosen = try {
            Settings.Secure.getString(context.contentResolver, "voice_recognition_service")
                ?.let(ComponentName::unflattenFromString)
        } catch (_: SecurityException) {
            null
        }
        return installed.firstOrNull { it == chosen }
            ?: installed.firstOrNull { it.packageName == "com.google.android.googlequicksearchbox" }
            ?: installed.firstOrNull()
    }

    suspend fun listen(
        language: String,
        onReady: () -> Unit,
        onPartial: (String) -> Unit,
        onLevel: (Float) -> Unit,
    ): SpeechResult {
        if (!isAvailable()) return SpeechResult.Failed("No speech recognition service is installed. Install or enable the Google app.")
        repeat(2) { attempt ->
            val outcome = withTimeoutOrNull(SESSION_TIMEOUT_MS) { session(language, onReady, onPartial, onLevel) }
                ?: return SpeechResult.Failed("Speech recognition stopped responding.")
            // The previous client can take a moment to let go of the microphone.
            if (outcome !is Session.Busy || attempt == 1) return outcome.result
            delay(500)
        }
        return SpeechResult.Failed("Speech recognition is busy.")
    }

    /** Ends the recording early and lets the recognizer return what it has. */
    fun finish() {
        active?.stopListening()
    }

    private sealed class Session(val result: SpeechResult) {
        class Done(result: SpeechResult) : Session(result)
        class Busy : Session(SpeechResult.Failed("Speech recognition is busy. Try again."))
    }

    private suspend fun session(
        language: String,
        onReady: () -> Unit,
        onPartial: (String) -> Unit,
        onLevel: (Float) -> Unit,
    ): Session = suspendCancellableCoroutine { continuation ->
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context, recognizer())
        active = recognizer
        fun close() {
            if (active === recognizer) active = null
            recognizer.destroy()
        }

        fun complete(session: Session) {
            if (continuation.isActive) {
                close()
                continuation.resume(session)
            }
        }
        continuation.invokeOnCancellation {
            context.mainExecutor.execute { close() }
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = onReady()
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = onLevel(0f)
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onPartialResults(partialResults: Bundle?) {
                texts(partialResults).firstOrNull()?.let(onPartial)
            }

            override fun onResults(results: Bundle?) {
                val heard = texts(results)
                complete(Session.Done(if (heard.isEmpty()) SpeechResult.Nothing else SpeechResult.Heard(heard)))
            }

            override fun onError(error: Int) = complete(
                when (error) {
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> Session.Busy()
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Session.Done(SpeechResult.Nothing)
                    else -> Session.Done(SpeechResult.Failed(describe(error)))
                }
            )
        })
        recognizer.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        )
    }

    private fun texts(bundle: Bundle?): List<String> =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }

    private fun describe(error: Int) = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "The microphone couldn't be used."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition needs an internet connection."
        SpeechRecognizer.ERROR_SERVER, ERROR_SERVER_DISCONNECTED -> "The speech service had a problem. Try again."
        ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE -> "That voice language isn't available. Choose another in Settings."
        else -> "Speech recognition failed (code $error)."
    }

    private companion object {
        const val SESSION_TIMEOUT_MS = 30_000L

        // Added in API 31; older versions simply never send them.
        const val ERROR_SERVER_DISCONNECTED = 11
        const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERROR_LANGUAGE_UNAVAILABLE = 13
    }
}
