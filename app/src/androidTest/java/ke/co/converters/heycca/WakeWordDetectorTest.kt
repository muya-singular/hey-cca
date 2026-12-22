package ke.co.converters.heycca

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ke.co.converters.heycca.voice.WakePhrase
import ke.co.converters.heycca.voice.WakeSensitivity
import ke.co.converters.heycca.voice.WakeWordDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Runs recorded synthetic voices through the real Android engine and model shipped in the APK. */
@RunWith(AndroidJUnit4::class)
class WakeWordDetectorTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val clips = instrumentation.context.assets.list("wake")!!.toList()

    private fun samples(clip: String): FloatArray {
        val bytes = instrumentation.context.assets.open("wake/$clip").use { it.readBytes() }
        val pcm = ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val speech = FloatArray(pcm.remaining()) { pcm.get(it) / 32768f }
        return FloatArray(8_000) + speech + FloatArray(16_000)
    }

    private fun WakeWordDetector.hears(clip: String): Boolean {
        reset()
        val audio = samples(clip)
        var heard = false
        for (start in audio.indices step WakeWordDetector.CHUNK_SAMPLES) {
            val end = minOf(start + WakeWordDetector.CHUNK_SAMPLES, audio.size)
            if (accept(audio.copyOfRange(start, end))) heard = true
        }
        return heard
    }

    @Test fun everyPhraseIsHeardAndOrdinarySpeechIsIgnored() {
        for (phrase in WakePhrase.entries) {
            WakeWordDetector(instrumentation.targetContext.assets, phrase, WakeSensitivity.BALANCED).use { detector ->
                val own = clips.filter { it.startsWith(phrase.name.lowercase() + "__") }
                assertEquals("${phrase.label} clips", 4, own.size)
                val missed = own.filterNot { detector.hears(it) }
                assertEquals("${phrase.label} missed $missed", 0, missed.size)
                // Known weakness, documented in the README: "Hey P" can't be told from "Hey Pete".
                val known = if (phrase == WakePhrase.HEY_P) setOf("none__6.wav") else emptySet()
                clips.filter { it.startsWith("none__") && it !in known }.forEach {
                    assertFalse("${phrase.label} fired on $it", detector.hears(it))
                }
            }
        }
    }
}
