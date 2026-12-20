// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SipOutgoingInviteResponseGuardsTest {
    private fun isFailureOfOther(status: Int, cseq: String, inviteCseq: String? = "1") =
        SipOutgoingInviteResponseGuards.isFailureOfOtherInvite(
            SipResponse(status, "x", mapOf("cseq" to listOf(cseq), "call-id" to listOf("call1"))),
            inviteCseq,
        )

    @Test
    fun `a repeated failure of a re-INVITE is not the failure of the call`() {
        assertTrue(isFailureOfOther(488, "3 INVITE"))
        assertTrue(isFailureOfOther(422, "1 INVITE", inviteCseq = "2"))
    }

    @Test
    fun `the failure of the INVITE itself still ends the call`() {
        assertFalse(isFailureOfOther(603, "1 INVITE"))
        assertFalse(isFailureOfOther(603, "1 INVITE", inviteCseq = null))
    }

    @Test
    fun `other requests and other answers are left alone`() {
        assertFalse(isFailureOfOther(500, "3 PRACK"))
        assertFalse(isFailureOfOther(200, "3 INVITE"))
        assertFalse(isFailureOfOther(180, "3 INVITE"))
    }
}
