package ke.co.converters.heycca.voice

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class TextToSpeechManager(private val context: Context) {
    private var engine: TextToSpeech? = null
    private var ready = CompletableDeferred<Boolean>()
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private var counter = 0

    private val _voices = MutableStateFlow<List<String>>(emptyList())
    val voices: StateFlow<List<String>> = _voices.asStateFlow()

    fun start() {
        if (engine != null) return
        engine = TextToSpeech(context) { status ->
            val ok = status == TextToSpeech.SUCCESS
            if (ok) {
                engine?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                )
                _voices.value = try {
                    engine?.voices.orEmpty()
                        .filter { it.locale.language == "en" && !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty() }
                        .map { it.name }.sorted()
                } catch (_: Exception) {
                    emptyList()
                }
            }
            ready.complete(ok)
        }.apply {
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onDone(id: String?) = finished(id)
                override fun onStop(id: String?, interrupted: Boolean) = finished(id)

                @Deprecated("Required by the base class")
                override fun onError(id: String?) = finished(id)
                override fun onError(id: String?, errorCode: Int) = finished(id)
            })
        }
    }

    private fun finished(id: String?) {
        id?.let { waiting.remove(it)?.complete(Unit) }
    }

    /** Speaks and returns when finished. Returns false if no usable voice is installed. */
    suspend fun speak(text: String, language: String, rate: Float, voice: String?, pitch: Float = 1f): Boolean {
        if (text.isBlank()) return true
        if (withTimeoutOrNull(5_000) { ready.await() } != true) return false
        val tts = engine ?: return false
        if (tts.setLanguage(Locale.forLanguageTag(language)) < TextToSpeech.LANG_AVAILABLE &&
            tts.setLanguage(Locale.US) < TextToSpeech.LANG_AVAILABLE
        ) return false
        if (voice != null) tts.voices?.firstOrNull { it.name == voice }?.let { tts.voice = it }
        tts.setSpeechRate(rate)
        tts.setPitch(pitch)

        val id = "p-${counter++}"
        val done = CompletableDeferred<Unit>()
        waiting[id] = done
        val spoken = text.take(TextToSpeech.getMaxSpeechInputLength() - 1)
        if (tts.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) {
            waiting.remove(id)
            return false
        }
        withTimeoutOrNull(4_000L + spoken.length * 150L) { done.await() }
        waiting.remove(id)
        return true
    }

    /** A phone voice can't hold a tune, so each line gets its own pitch for a playful, sing-song delivery. */
    suspend fun perform(lines: List<String>, language: String, rate: Float, voice: String?) {
        val melody = floatArrayOf(1.0f, 1.25f, 1.1f, 0.85f)
        lines.forEachIndexed { i, line -> if (!speak(line, language, rate * 0.9f, voice, melody[i % melody.size])) return }
    }

    fun stop() {
        engine?.stop()
    }
}
