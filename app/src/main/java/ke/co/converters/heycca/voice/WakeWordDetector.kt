package ke.co.converters.heycca.voice

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig

/**
 * Phrases scored with scripts/evaluate_wake_word.py; the README has the numbers.
 * [trailingBlanks] makes the short "Hey P" end after the P, which filters out most "Hey Peter".
 */
enum class WakePhrase(val label: String, val keywordsFile: String, val trailingBlanks: Int, val note: String) {
    HI_PETER("Hi Peter", "wakeword/hi_peter.txt", 1, "Recommended"),
    HEY_PETER("Hey Peter", "wakeword/hey_peter.txt", 1, "Heard well, with more accidental activations"),
    HELLO_PETER("Hello Peter", "wakeword/hello_peter.txt", 1, "Fewest accidental activations"),
    HEY_PETER_MUYA("Hey Peter Muya", "wakeword/hey_peter_muya.txt", 1, "Best if people often call you Peter"),
    HEY_P("Hey P", "wakeword/hey_p.txt", 4, "Short, so it is often missed"),
}

enum class WakeSensitivity(val score: Float, val threshold: Float) {
    STRICT(1.0f, 0.25f),
    BALANCED(2.0f, 0.10f),
    SENSITIVE(3.0f, 0.05f),
}

/** Offline spotter for one [WakePhrase]. Audio never leaves this object. Not thread safe. */
class WakeWordDetector(assets: AssetManager, phrase: WakePhrase, sensitivity: WakeSensitivity) : AutoCloseable {
    private val spotter = KeywordSpotter(
        assetManager = assets,
        config = KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "$MODEL_DIR/encoder.onnx",
                    decoder = "$MODEL_DIR/decoder.onnx",
                    joiner = "$MODEL_DIR/joiner.onnx",
                ),
                tokens = "$MODEL_DIR/tokens.txt",
                numThreads = 1,
                provider = "cpu",
                modelType = "zipformer2",
            ),
            // Twice the default. In testing this cut missed phrases by more than half.
            maxActivePaths = 8,
            keywordsFile = phrase.keywordsFile,
            keywordsScore = sensitivity.score,
            keywordsThreshold = sensitivity.threshold,
            numTrailingBlanks = phrase.trailingBlanks,
        ),
    )
    private var stream = spotter.createStream()
    private var gate = EnergyGate()

    /** Feeds 16 kHz mono samples in the range -1..1. Returns true when the phrase was heard. */
    fun accept(samples: FloatArray): Boolean {
        val wasOpen = gate.isOpen
        val chunks = gate.offer(samples)
        // Earlier audio left in a stream measurably lowers detection, so each sound starts clean.
        if (!wasOpen && chunks.isNotEmpty()) newStream()
        for (chunk in chunks) {
            stream.acceptWaveform(chunk, SAMPLE_RATE)
            while (spotter.isReady(stream)) {
                spotter.decode(stream)
                if (spotter.getResult(stream).keyword.isNotBlank()) {
                    reset()
                    return true
                }
            }
        }
        return false
    }

    fun reset() {
        newStream()
        gate = EnergyGate()
    }

    private fun newStream() {
        stream.release()
        stream = spotter.createStream()
    }

    override fun close() {
        stream.release()
        spotter.release()
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val CHUNK_SAMPLES = 1_600
        private const val MODEL_DIR = "wakeword/model"
    }
}
