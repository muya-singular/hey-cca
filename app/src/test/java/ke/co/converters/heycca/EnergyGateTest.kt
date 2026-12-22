package ke.co.converters.heycca

import ke.co.converters.heycca.voice.EnergyGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EnergyGateTest {
    private fun tone(level: Float) = FloatArray(1600) { if (it % 2 == 0) level else -level }

    @Test fun quietAudioIsNotDecoded() {
        val gate = EnergyGate()
        repeat(100) { assertTrue(gate.offer(tone(0.0005f)).isEmpty()) }
    }

    @Test fun speechReleasesPreRollInOrder() {
        val gate = EnergyGate(preRollChunks = 2)
        val quiet = List(4) { tone(0.0005f) }
        quiet.forEach(gate::offer)
        val speech = tone(0.1f)
        val released = gate.offer(speech)
        assertEquals(3, released.size)
        assertSame(quiet[2], released[0])
        assertSame(speech, released[2])
    }

    @Test fun closesAfterHangoverAndAdaptsToSteadyNoise() {
        val gate = EnergyGate(hangoverChunks = 3)
        gate.offer(tone(0.1f))
        repeat(3) { gate.offer(tone(0.0005f)) }
        assertFalse(gate.isOpen)
        repeat(600) { gate.offer(tone(0.02f)) }
        assertFalse(gate.isOpen)
        assertTrue(gate.offer(tone(0.1f)).isNotEmpty())
    }
}
