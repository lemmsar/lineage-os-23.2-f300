// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Test

class SipUdpAnswerFlowTest {
    @Test
    fun `server policy answers to the Via`() {
        assertEquals(
            SipUdpAnswerFlow.VIA,
            SipUdpAnswerFlow.of(SipUdpResponseFlowPolicy.SERVER, hasProtectedClient = true, hasProtectedControl = true),
        )
    }

    @Test
    fun `protected client policy prefers the client socket, then the control flow`() {
        val policy = SipUdpResponseFlowPolicy.PROTECTED_CLIENT

        assertEquals(
            SipUdpAnswerFlow.PROTECTED_CLIENT,
            SipUdpAnswerFlow.of(policy, hasProtectedClient = true, hasProtectedControl = true),
        )
        assertEquals(
            SipUdpAnswerFlow.PROTECTED_CONTROL,
            SipUdpAnswerFlow.of(policy, hasProtectedClient = false, hasProtectedControl = true),
        )
        assertEquals(
            SipUdpAnswerFlow.VIA,
            SipUdpAnswerFlow.of(policy, hasProtectedClient = false, hasProtectedControl = false),
        )
    }
}
