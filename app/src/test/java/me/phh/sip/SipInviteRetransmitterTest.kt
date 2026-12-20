// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SipInviteRetransmitterTest {
    private var nowMs = 0L
    private val tasks = mutableListOf<Pair<Long, () -> Unit>>()
    private val retransmitter = SipInviteRetransmitter { delayMs, task ->
        tasks += (nowMs + delayMs) to task
    }
    private val sentAtMs = mutableListOf<Long>()
    private var timedOutAtMs: Long? = null

    private fun runUntil(endMs: Long) {
        while (true) {
            val next = tasks.filter { it.first <= endMs }.minByOrNull { it.first } ?: break
            tasks.remove(next)
            nowMs = next.first
            next.second()
        }
        nowMs = endMs
    }

    private fun headers(callId: String, cseq: String) = """
        Call-ID: $callId
        CSeq: $cseq
        """.toSipHeadersMap()

    private fun start(callId: String = "call1", cseq: String = "2 INVITE") {
        retransmitter.start(
            invite = SipRequest(
                SipMethod.INVITE,
                "tel:+15550100",
                headers(callId, cseq),
                userAgent = "test UA",
            ),
            resend = { sentAtMs += nowMs },
            onTimeout = { timedOutAtMs = nowMs },
        )
    }

    private fun answer(status: Int, callId: String = "call1", cseq: String = "2 INVITE") {
        retransmitter.onResponse(
            SipResponse(
                statusCode = status,
                statusString = "test",
                headersParam = headers(callId, cseq),
                autofill = false,
            ),
        )
    }

    @Test
    fun `timer A doubles without the cap of timer E and timer B ends the transaction`() {
        start()
        runUntil(120_000L)

        assertEquals(listOf(500L, 1_500L, 3_500L, 7_500L, 15_500L, 31_500L), sentAtMs)
        assertEquals(32_000L, timedOutAtMs)
        assertTrue(tasks.isEmpty())
    }

    @Test
    fun `an answer within T1 means no retransmission`() {
        start()
        runUntil(300L)
        answer(100)
        runUntil(120_000L)

        assertTrue(sentAtMs.isEmpty())
        assertNull(timedOutAtMs)
    }

    @Test
    fun `any response to the INVITE ends the retransmissions`() {
        for (status in listOf(100, 183, 200, 603)) {
            sentAtMs.clear()
            nowMs = 0L
            start()
            runUntil(1_000L)
            answer(status)
            runUntil(120_000L)

            assertEquals(listOf(500L), sentAtMs)
            assertNull(timedOutAtMs)
        }
    }

    @Test
    fun `an answer to something else does not count`() {
        start()
        answer(200, cseq = "2 CANCEL")
        answer(200, cseq = "1 INVITE")
        answer(200, callId = "call2")
        runUntil(2_000L)

        assertEquals(listOf(500L, 1_500L), sentAtMs)
    }

    @Test
    fun `a cancelled INVITE is not sent again`() {
        start()
        start(callId = "call2")
        runUntil(600L)
        retransmitter.stop("call1")
        runUntil(2_000L)

        assertEquals(listOf(500L, 500L, 1_500L), sentAtMs)
        retransmitter.stopAll()
        runUntil(120_000L)
        assertEquals(3, sentAtMs.size)
        assertNull(timedOutAtMs)
    }

    @Test
    fun `a retry with the next CSeq has its own timers`() {
        start(cseq = "2 INVITE")
        answer(422)
        runUntil(100L)
        start(cseq = "3 INVITE")
        runUntil(1_000L)

        assertEquals(listOf(600L), sentAtMs)
    }
}
