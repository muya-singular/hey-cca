package ke.co.converters.heycca

import ke.co.converters.heycca.device.OwnerReboot
import ke.co.converters.heycca.shizuku.PrivilegedResult
import ke.co.converters.heycca.shizuku.RebootController
import ke.co.converters.heycca.shizuku.RebootOutcome
import ke.co.converters.heycca.shizuku.ShizukuState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RebootControllerTest {
    private val used = mutableListOf<String>()

    private fun run(
        owner: OwnerReboot = OwnerReboot.NotOwner,
        state: ShizukuState = ShizukuState.NOT_RUNNING,
        shizuku: PrivilegedResult = PrivilegedResult.Dispatched,
        wireless: PrivilegedResult? = null,
    ) = runBlocking {
        RebootController(
            { owner }, { state }, { used += "shizuku"; shizuku }, { if (wireless != null) used += "wireless"; wireless }
        ).reboot()
    }

    private fun reason(outcome: RebootOutcome) = (outcome as RebootOutcome.Unavailable).message

    @Test fun shizukuIsUsedOnlyWhenReady() {
        for (state in ShizukuState.entries) {
            used.clear()
            val outcome = run(state = state)
            if (state == ShizukuState.READY) assertEquals(RebootOutcome.Dispatched, outcome) else {
                assertTrue(outcome is RebootOutcome.Unavailable)
                assertTrue("must not touch Shizuku when $state", used.isEmpty())
            }
        }
    }

    @Test fun wirelessDebuggingWorksWithoutShizuku() {
        assertEquals(RebootOutcome.Dispatched, run(wireless = PrivilegedResult.Dispatched))
        assertEquals(listOf("wireless"), used)
    }

    @Test fun wirelessDebuggingBacksUpAFailingShizuku() {
        val failed = PrivilegedResult.Failed("exit code 1")
        assertEquals(RebootOutcome.Dispatched, run(state = ShizukuState.READY, shizuku = failed, wireless = PrivilegedResult.Dispatched))
        assertEquals(listOf("shizuku", "wireless"), used)
    }

    @Test fun failuresAreReportedWithTheirReason() {
        assertTrue("exit code 1" in reason(run(state = ShizukuState.READY, shizuku = PrivilegedResult.Failed("exit code 1"))))
        assertTrue("Wi-Fi" in reason(run(wireless = PrivilegedResult.Failed("Connect to Wi-Fi"))))
        assertTrue("Shizuku isn't running" in reason(run()))
    }

    @Test fun deviceOwnerComesFirst() {
        assertEquals(RebootOutcome.Dispatched, run(owner = OwnerReboot.Dispatched, state = ShizukuState.READY))
        assertEquals("call", reason(run(owner = OwnerReboot.Refused("call"), state = ShizukuState.READY)))
        assertTrue(used.isEmpty())
    }
}
