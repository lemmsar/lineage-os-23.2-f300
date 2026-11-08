// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SipOutgoingInviteNonSuccessAcksTest {
    private val invite = SipRequest(
        SipMethod.INVITE,
        "tel:+15550100",
        """
        Via: SIP/2.0/UDP 192.0.2.1:5062;rport;branch=z9hG4bKinvite
        From: <sip:user@example.test>;tag=local
        To: <tel:+15550100>
        Route: <sip:pcscf.example.test;lr>
        Route: <sip:orig@scscf.example.test;lr>
        Call-ID: call1
        CSeq: 2 INVITE
        Contact: <sip:user@192.0.2.1:5062>
        Content-Type: application/sdp
        """.toSipHeadersMap(),
        "v=0\r\n".toByteArray(),
    )

    private fun response(
        status: Int,
        cseq: String = "2 INVITE",
        branch: String = "z9hG4bKinvite",
    ): SipResponse =
        SipResponse(
            statusCode = status,
            statusString = "Request Terminated",
            headersParam = """
                Via: SIP/2.0/UDP 192.0.2.1:5062;branch=$branch
                From: <sip:user@example.test>;tag=local
                To: <tel:+15550100>;tag=remote
                Call-ID: call1
                CSeq: $cseq
                """.toSipHeadersMap(),
            autofill = false,
        )

    @Test
    fun `487 after CANCEL is ACKed like the INVITE`() {
        val acks = SipOutgoingInviteNonSuccessAcks()
        acks.remember(invite)

        val ack = acks.ackFor(response(487), "test UA")

        assertNotNull(ack)
        ack!!
        assertEquals(SipMethod.ACK, ack.method)
        assertEquals("tel:+15550100", ack.destination)
        assertEquals(listOf("SIP/2.0/UDP 192.0.2.1:5062;rport;branch=z9hG4bKinvite"), ack.headers["via"])
        assertEquals(listOf("<tel:+15550100>;tag=remote"), ack.headers["to"])
        assertEquals(invite.headers["from"], ack.headers["from"])
        assertEquals(listOf("call1"), ack.headers["call-id"])
        assertEquals(listOf("2 ACK"), ack.headers["cseq"])
        assertEquals(invite.headers["route"], ack.headers["route"])
        assertNull(ack.headers["content-type"])
        assertNull(ack.headers["contact"])
        assertEquals(0, ack.body.size)
        assertEquals(listOf("test UA"), ack.headers["user-agent"])
    }

    @Test
    fun `every retransmission of the final response gets the ACK again`() {
        val acks = SipOutgoingInviteNonSuccessAcks()
        acks.remember(invite)

        assertNotNull(acks.ackFor(response(487), "test UA"))
        assertNotNull(acks.ackFor(response(487), "test UA"))
    }

    @Test
    fun `only non-2xx final responses of a sent INVITE are ACKed`() {
        val acks = SipOutgoingInviteNonSuccessAcks()
        acks.remember(invite)

        assertNull(acks.ackFor(response(183), "test UA"))
        assertNull(acks.ackFor(response(200), "test UA"))
        assertNull(acks.ackFor(response(481, cseq = "2 CANCEL"), "test UA"))
        assertNull(acks.ackFor(response(487, cseq = "3 INVITE"), "test UA"))
        assertNull(acks.ackFor(response(487, branch = "z9hG4bKother"), "test UA"))
        assertNull(SipOutgoingInviteNonSuccessAcks().ackFor(response(487), "test UA"))
    }
}
