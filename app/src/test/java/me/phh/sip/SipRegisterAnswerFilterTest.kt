// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SipRegisterAnswerFilterTest {
    private fun response(status: Int, cseq: String?) = SipResponse(
        status,
        "test",
        cseq?.let { mapOf("cseq" to listOf(it)) }.orEmpty(),
        autofill = false,
    )

    @Test
    fun `a late copy of the 401 to the first REGISTER is skipped`() {
        assertTrue(SipRegisterAnswerFilter.answersEarlierRegister(response(401, "1 REGISTER"), lastCseq = 2))
    }

    @Test
    fun `the answer to the last REGISTER is kept`() {
        assertFalse(SipRegisterAnswerFilter.answersEarlierRegister(response(401, "1 REGISTER"), lastCseq = 1))
        assertFalse(SipRegisterAnswerFilter.answersEarlierRegister(response(200, "2  register"), lastCseq = 2))
    }

    @Test
    fun `a final answer for a CSeq that was answered already is skipped`() {
        assertTrue(SipRegisterAnswerFilter.answersEarlierRegister(response(200, "2 REGISTER"), lastCseq = 2, answeredCseq = 2))
        assertFalse(SipRegisterAnswerFilter.answersEarlierRegister(response(200, "3 REGISTER"), lastCseq = 3, answeredCseq = 2))
        assertFalse(SipRegisterAnswerFilter.answersEarlierRegister(response(100, "2 REGISTER"), lastCseq = 2, answeredCseq = 2))
    }

    @Test
    fun `other answers and messages are kept`() {
        assertFalse(SipRegisterAnswerFilter.answersEarlierRegister(response(200, "1 SUBSCRIBE"), lastCseq = 5))
        assertFalse(SipRegisterAnswerFilter.answersEarlierRegister(response(200, null), lastCseq = 5))
        assertFalse(SipRegisterAnswerFilter.answersEarlierRegister(response(200, "x REGISTER"), lastCseq = 5))
        assertFalse(SipRegisterAnswerFilter.answersEarlierRegister(null, lastCseq = 5))
    }
}
