// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.nio.channels.ClosedChannelException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SipUdpRegisterWaitTest {
    private var nowMs = 0L
    private val sentAtMs = mutableListOf<Long>()
    private val skipped = mutableListOf<Pair<Int, String>>()
    // Messages that arrive at a time on a socket; read() takes them from the socket it is given.
    private val arrivals = mutableListOf<Triple<Long, Int, SipMessage?>>()
    private val readable = mutableMapOf<Int, SipMessage?>()

    private fun response(status: Int, cseq: String) =
        SipResponse(status, "test", mapOf("cseq" to listOf(cseq)), autofill = false)

    private fun answer(atMs: Long, status: Int, cseq: String, socket: Int = 0) {
        arrivals += Triple(atMs, socket, response(status, cseq))
    }

    private fun await(lastCseq: Int = 1, interrupted: () -> Boolean = { false }) = SipUdpRegisterWait(
        lastCseq = lastCseq,
        selectReady = { waitMs ->
            val arrival = arrivals.filter { it.first <= nowMs + waitMs }.minByOrNull { it.first }
            if (arrival == null) {
                nowMs += waitMs
                -1
            } else {
                arrivals.remove(arrival)
                nowMs = maxOf(nowMs, arrival.first)
                readable[arrival.second] = arrival.third
                arrival.second
            }
        },
        read = { socket ->
            assertTrue("read from socket $socket, which has nothing", readable.containsKey(socket))
            readable.remove(socket)
        },
        resend = { sentAtMs += nowMs },
        onSkipped = { reply, why -> skipped += reply.statusCode to why },
        nowMs = { nowMs },
        interrupted = interrupted,
    ).await()

    private fun status(message: SipMessage?) = (message as SipResponse).statusCode

    @Test
    fun `an answer within T1 needs no retransmission`() {
        answer(300L, 401, "1 REGISTER", socket = 1)
        assertEquals(401, status(await()))
        assertTrue(sentAtMs.isEmpty())
        assertEquals(300L, nowMs)
    }

    @Test
    fun `a lost REGISTER is sent again after half a second`() {
        answer(800L, 401, "1 REGISTER")
        assertEquals(401, status(await()))
        assertEquals(listOf(500L), sentAtMs)
    }

    @Test
    fun `without an answer timer E doubles up to T2 and timer F ends the wait`() {
        assertNull(await())
        assertEquals(listOf(500L, 1_500L, 3_500L, 7_500L, 11_500L, 15_500L, 19_500L, 23_500L, 27_500L, 31_500L), sentAtMs)
        assertEquals(32_000L, nowMs)
    }

    @Test
    fun `a late copy of the answer to an earlier REGISTER is skipped`() {
        answer(100L, 401, "1 REGISTER")
        answer(600L, 200, "2 REGISTER", socket = 1)
        assertEquals(200, status(await(lastCseq = 2)))
        assertEquals(listOf(401 to "late answer to an earlier REGISTER"), skipped)
        assertEquals(listOf(500L), sentAtMs)
    }

    @Test
    fun `skipping does not move the next retransmission`() {
        answer(400L, 401, "1 REGISTER")
        answer(1_200L, 200, "2 REGISTER")
        await(lastCseq = 2)
        assertEquals(listOf(500L), sentAtMs)
    }

    @Test
    fun `a provisional answer is skipped and the REGISTER then goes out every T2`() {
        answer(200L, 100, "1 REGISTER")
        answer(9_000L, 401, "1 REGISTER")
        assertEquals(401, status(await()))
        assertEquals(listOf(100 to "provisional answer"), skipped)
        assertEquals(listOf(500L, 4_500L, 8_500L), sentAtMs)
    }

    @Test
    fun `a request that arrives is handed to the caller`() {
        val request = SipRequest(SipMethod.NOTIFY, "sip:x", mapOf("cseq" to listOf("7 NOTIFY")), userAgent = "test UA")
        arrivals += Triple(100L, 1, request)
        assertSame(request, await())
    }

    @Test
    fun `the end of the stream ends the wait`() {
        arrivals += Triple(200L, 0, null)
        assertNull(await())
        assertTrue(sentAtMs.isEmpty())
    }

    @Test
    fun `a closed socket ends the wait with its exception`() {
        assertThrows(ClosedChannelException::class.java) {
            SipUdpRegisterWait(
                lastCseq = 1,
                selectReady = { throw ClosedChannelException() },
                read = { null },
                resend = { sentAtMs += nowMs },
                nowMs = { nowMs },
            ).await()
        }
        assertTrue(sentAtMs.isEmpty())
    }

    @Test
    fun `an interrupt ends the wait at the next check`() {
        var checks = 0
        assertNull(await(interrupted = { ++checks > 3 }))
        // Checks 1 and 3 wait 500 and 1000 ms, check 2 sends again; check 4 sees the interrupt.
        assertEquals(listOf(500L), sentAtMs)
        assertEquals(1_500L, nowMs)
    }
}
