// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SipIncomingSessionTimerTest {
    private val contact = "<sip:two@example.invalid>"
    private val body = "v=0\r\n".toByteArray()

    private fun invite(vararg headers: Pair<String, String>): SipRequest =
        SipRequest(
            method = SipMethod.INVITE,
            destination = "sip:two@example.invalid",
            headersParam = mapOf(
                "via" to listOf("SIP/2.0/UDP example.invalid;branch=z9hG4bKa"),
                "from" to listOf("<sip:one@example.invalid>;tag=a"),
                "to" to listOf("<sip:two@example.invalid>"),
                "call-id" to listOf("timer-test"),
                "cseq" to listOf("1 INVITE"),
            ) + headers.associate { (name, value) -> name to listOf(value) },
            autofill = false,
        )

    /** The headers the call keeps for its responses, as SipHandler derives them from the INVITE. */
    private fun callHeaders(invite: SipRequest): SipHeadersMap =
        SipIncomingInviteProvisionalHeaders.build(
            request = invite,
            commonHeaders = emptyMap(),
            dialogContact = contact,
            callerSupportsPrecondition = false,
            reliableSequence = 1,
            toWithTag = listOf("<sip:two@example.invalid>;tag=b"),
        ) - "require" - "content-type" - "p-access-network-info" +
            "Supported: replaces, timer".toSipHeadersMap()

    private fun finalResponses(invite: SipRequest): List<SipResponse> {
        val timer = SipSessionTimerNegotiation.responseHeadersForIncomingRequest(invite.headers, "test")
        return listOf(
            SipIncomingInviteFinalResponses.acceptedFinalResponse(
                callHeaders = callHeaders(invite),
                sessionTimerHeaders = timer,
                contact = contact,
                body = body,
                omitFinalSdp = false,
            ),
            SipIncomingInviteFinalResponses.duplicateFinalResponse(
                callHeaders = callHeaders(invite),
                sessionTimerHeaders = timer,
                contact = contact,
                body = body,
                omitFinalSdp = false,
            ),
        )
    }

    private fun assertTimer(invite: SipRequest, sessionExpires: String, require: List<String>?) {
        for (response in finalResponses(invite)) {
            assertEquals(listOf(sessionExpires), response.headers["session-expires"])
            assertEquals(require, response.headers["require"])
        }
    }

    @Test
    fun `the 200 OK answers the session timer of the INVITE`() {
        for (name in listOf("session-expires", "x")) {
            assertTimer(
                invite(name to "1800;refresher=uac", "supported" to "timer"),
                sessionExpires = "1800;refresher=uac",
                require = listOf("timer"),
            )
            assertTimer(
                invite(name to "1800;refresher=uas", "supported" to "timer"),
                sessionExpires = "1800;refresher=uas",
                require = listOf("timer"),
            )
        }
    }

    @Test
    fun `the 200 OK chooses the refresher that the INVITE left open`() {
        assertTimer(
            invite("session-expires" to "1800", "supported" to "100rel, timer"),
            sessionExpires = "1800;refresher=uac",
            require = listOf("timer"),
        )
        // A caller without timer support cannot refresh, and must not see Require: timer.
        assertTimer(
            invite("session-expires" to "1800"),
            sessionExpires = "1800;refresher=uas",
            require = null,
        )
        // Even when it names itself as the refresher (RFC 4028 section 9).
        assertTimer(
            invite("session-expires" to "1800;refresher=uac"),
            sessionExpires = "1800;refresher=uas",
            require = null,
        )
    }

    @Test
    fun `the 200 OK to an INVITE without session timer does not change`() {
        val expected =
            "SIP/2.0 200 OK\r\n" +
                "Via: SIP/2.0/UDP example.invalid;branch=z9hG4bKa\r\n" +
                "From: <sip:one@example.invalid>;tag=a\r\n" +
                "To: <sip:two@example.invalid>;tag=b\r\n" +
                "Contact: $contact\r\n" +
                "Call-Id: timer-test\r\n" +
                "Cseq: 1 INVITE\r\n" +
                "Content-Length: 5\r\n" +
                "Supported: replaces, timer\r\n" +
                "Allow: INVITE, ACK, CANCEL, BYE, UPDATE, REFER, NOTIFY, INFO, MESSAGE, PRACK, OPTIONS\r\n" +
                "Content-Type: application/sdp\r\n" +
                "\r\n" +
                "v=0\r\n"
        for (response in finalResponses(invite("supported" to "timer"))) {
            assertNull(response.headers["session-expires"])
            assertEquals(expected, response.toByteArray().toString(Charsets.US_ASCII))
        }
    }
}
