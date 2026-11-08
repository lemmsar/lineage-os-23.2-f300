// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SipNonInviteRetransmitTimerTest {
    // Waits until timer F, as if every wait ended without an answer.
    private fun waitsUntilTimerF(): List<Long> {
        val timer = SipNonInviteRetransmitTimer()
        val waits = mutableListOf<Long>()
        var elapsed = 0L
        while (true) {
            val wait = timer.nextWaitMs(elapsed) ?: return waits
            waits += wait
            elapsed += wait
        }
    }

    @Test
    fun `timer E doubles from T1 up to T2`() {
        assertEquals(listOf(500L, 1_000L, 2_000L, 4_000L, 4_000L), waitsUntilTimerF().take(5))
    }

    @Test
    fun `timer F ends the transaction 64 T1 after the first send`() {
        val waits = waitsUntilTimerF()
        assertEquals(32_000L, SipNonInviteRetransmitTimer.TIMER_F_MS)
        assertEquals(SipNonInviteRetransmitTimer.TIMER_F_MS, waits.sum())
        // Sends at 0, 0.5, 1.5, 3.5, 7.5 ... 31.5 s; the last wait is cut short at timer F.
        assertEquals(11, waits.size)
        assertEquals(500L, waits.last())
    }

    @Test
    fun `a late wake-up past timer F fails at once`() {
        val timer = SipNonInviteRetransmitTimer()
        assertEquals(500L, timer.nextWaitMs(0L))
        assertNull(timer.nextWaitMs(SipNonInviteRetransmitTimer.TIMER_F_MS))
        assertNull(timer.nextWaitMs(SipNonInviteRetransmitTimer.TIMER_F_MS + 1))
    }

    @Test
    fun `a wait never runs past timer F`() {
        val timer = SipNonInviteRetransmitTimer()
        assertEquals(500L, timer.nextWaitMs(0L))
        assertEquals(1_000L, timer.nextWaitMs(500L))
        assertEquals(300L, timer.nextWaitMs(SipNonInviteRetransmitTimer.TIMER_F_MS - 300))
    }
}
