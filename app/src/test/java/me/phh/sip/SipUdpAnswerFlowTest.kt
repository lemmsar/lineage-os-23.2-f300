// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Test

class SipUdpAnswerFlowTest {
    @Test
    fun `server policy answers to the Via`() {
        assertEquals(
            SipUdpAnswerFlow.VIA,
            SipUdpAnswerFlow.of(SipUdpResponseFlowPolicy.SERVER, true, true),
        )
    }

    @Test
    fun `protected client policy prefers the client socket, then the control flow`() {
        val policy = SipUdpResponseFlowPolicy.PROTECTED_CLIENT

        assertEquals(SipUdpAnswerFlow.PROTECTED_CLIENT, SipUdpAnswerFlow.of(policy, true, true))
        assertEquals(SipUdpAnswerFlow.PROTECTED_CONTROL, SipUdpAnswerFlow.of(policy, false, true))
        assertEquals(SipUdpAnswerFlow.VIA, SipUdpAnswerFlow.of(policy, false, false))
    }
}
