package ke.co.converters.heycca

import ke.co.converters.heycca.shizuku.PrivilegedResult
import ke.co.converters.heycca.shizuku.RebootController
import ke.co.converters.heycca.shizuku.RebootOutcome
import ke.co.converters.heycca.shizuku.ShizukuState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RebootControllerTest {
    @Test fun rebootsOnlyWhenReady() = runBlocking {
        for (state in ShizukuState.entries) {
            var calls = 0
            val outcome = RebootController({ state }) { calls++; PrivilegedResult.Dispatched }.reboot()
            if (state == ShizukuState.READY) {
                assertEquals(RebootOutcome.Dispatched, outcome)
                assertEquals(1, calls)
            } else {
                assertTrue(outcome is RebootOutcome.Unavailable)
                assertEquals("must not touch Shizuku when $state", 0, calls)
            }
        }
    }

    @Test fun failureIsReportedWithItsReason() = runBlocking {
        val outcome = RebootController({ ShizukuState.READY }) { PrivilegedResult.Failed("exit code 1") }.reboot()
        assertTrue((outcome as RebootOutcome.Unavailable).message.contains("exit code 1"))
    }
}
