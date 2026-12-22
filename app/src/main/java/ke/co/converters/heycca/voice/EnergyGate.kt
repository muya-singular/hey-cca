package ke.co.converters.heycca.voice

import kotlin.math.max
import kotlin.math.sqrt

/**
 * Skips the neural network while the room is quiet, which is most of the day. It tracks the noise
 * floor, and when sound rises above it releases a short pre-roll so the start of "Hey" is kept.
 */
class EnergyGate(
    private val preRollChunks: Int = 5,
    private val hangoverChunks: Int = 12,
    private val minimumRms: Float = 0.0015f,
    private val ratio: Float = 1.6f,
) {
    private val preRoll = ArrayDeque<FloatArray>()
    private var floor = minimumRms
    private var remaining = 0

    val isOpen: Boolean get() = remaining > 0

    /** Returns the chunks that should be decoded now, oldest first. */
    fun offer(chunk: FloatArray): List<FloatArray> {
        val rms = rms(chunk)
        val loud = rms > max(minimumRms, floor * ratio)
        floor += (rms - floor) * if (rms < floor) 0.3f else 0.01f
        val wasOpen = isOpen
        if (loud) remaining = hangoverChunks else if (remaining > 0) remaining--

        if (wasOpen) return listOf(chunk)
        if (loud) {
            val released = preRoll.toList() + listOf(chunk)
            preRoll.clear()
            return released
        }
        preRoll.addLast(chunk)
        if (preRoll.size > preRollChunks) preRoll.removeFirst()
        return emptyList()
    }

    private fun rms(chunk: FloatArray): Float {
        if (chunk.isEmpty()) return 0f
        var sum = 0.0
        for (sample in chunk) sum += sample * sample
        return sqrt(sum / chunk.size).toFloat()
    }
}
