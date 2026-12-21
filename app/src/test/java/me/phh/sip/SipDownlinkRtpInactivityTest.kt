// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SipDownlinkRtpInactivityTest {
    private val key = "call-1 192.0.2.1:40000"

    @Test
    fun `no packet for the timeout reports once`() {
        val watch = SipDownlinkRtpInactivity(timeoutMs = 20_000)
        assertFalse(watch.onIdle(1_000, key))
        assertFalse(watch.onIdle(20_999, key))
        assertTrue(watch.onIdle(21_000, key))
        assertFalse(watch.onIdle(21_500, key))
        assertFalse(watch.onIdle(60_000, key))
    }

    @Test
    fun `packets keep the call`() {
        val watch = SipDownlinkRtpInactivity(timeoutMs = 20_000)
        assertFalse(watch.onIdle(0, key))
        for (t in 160L..100_000L step 160L) {
            watch.onPacket(t)
            assertFalse(watch.onIdle(t + 80, key))
        }
    }

    @Test
    fun `the count starts at the last packet`() {
        val watch = SipDownlinkRtpInactivity(timeoutMs = 20_000)
        assertFalse(watch.onIdle(0, key))
        watch.onPacket(15_000)
        assertFalse(watch.onIdle(34_999, key))
        assertTrue(watch.onIdle(35_000, key))
        assertEquals(20, watch.silentSeconds(35_000))
    }

    @Test
    fun `no watch while no downlink is expected`() {
        val watch = SipDownlinkRtpInactivity(timeoutMs = 20_000)
        assertFalse(watch.onIdle(0, null))
        assertFalse(watch.onIdle(100_000, null))
        // The watch starts when the downlink is expected, not at the last packet before.
        assertFalse(watch.onIdle(100_500, key))
        assertFalse(watch.onIdle(120_499, key))
        assertTrue(watch.onIdle(120_500, key))
    }

    @Test
    fun `a hold in between starts the count again`() {
        val watch = SipDownlinkRtpInactivity(timeoutMs = 20_000)
        assertFalse(watch.onIdle(0, key))
        assertFalse(watch.onIdle(15_000, null))
        assertFalse(watch.onIdle(30_000, key))
        assertFalse(watch.onIdle(49_999, key))
        assertTrue(watch.onIdle(50_000, key))
    }

    @Test
    fun `new media of the call starts the count again`() {
        val watch = SipDownlinkRtpInactivity(timeoutMs = 20_000)
        assertFalse(watch.onIdle(0, key))
        assertFalse(watch.onIdle(15_000, "call-1 192.0.2.1:40002"))
        assertFalse(watch.onIdle(34_999, "call-1 192.0.2.1:40002"))
        assertTrue(watch.onIdle(35_000, "call-1 192.0.2.1:40002"))
    }

    @Test
    fun `a packet after the report allows another report`() {
        val watch = SipDownlinkRtpInactivity(timeoutMs = 20_000)
        assertFalse(watch.onIdle(0, key))
        assertTrue(watch.onIdle(20_000, key))
        watch.onPacket(21_000)
        assertFalse(watch.onIdle(40_999, key))
        assertTrue(watch.onIdle(41_000, key))
    }

    private fun sdp(vararg lines: String) =
        (listOf("v=0", "o=- 1 2 IN IP4 192.0.2.1", "s=-", "c=IN IP4 192.0.2.1", "t=0 0",
            "m=audio 40000 RTP/AVP 98", "a=rtpmap:98 AMR-WB/16000/1") + lines)
            .joinToString("\r\n", postfix = "\r\n").toByteArray()

    @Test
    fun `direction of an SDP body`() {
        assertEquals("sendonly", SipDownlinkRtpInactivity.direction(sdp("a=sendonly")))
        assertEquals("inactive", SipDownlinkRtpInactivity.direction(sdp("a=inactive")))
        assertEquals("recvonly", SipDownlinkRtpInactivity.direction(sdp("a=recvonly")))
        assertEquals("sendrecv", SipDownlinkRtpInactivity.direction(sdp("a=sendrecv")))
        assertNull(SipDownlinkRtpInactivity.direction(sdp()))
        assertNull(SipDownlinkRtpInactivity.direction(ByteArray(0)))
        assertNull(SipDownlinkRtpInactivity.direction(null))
    }

    @Test
    fun `precondition lines are not a direction`() {
        val body = sdp("a=curr:qos local sendrecv", "a=des:qos mandatory local sendrecv", "a=sendrecv")
        assertEquals("sendrecv", SipDownlinkRtpInactivity.direction(body))
        assertTrue(SipDownlinkRtpInactivity.isSendRecv(body))
        assertTrue(SipDownlinkRtpInactivity.isSendRecv(sdp("a=curr:qos remote none")))
    }

    @Test
    fun `send and receive needs no other direction`() {
        assertTrue(SipDownlinkRtpInactivity.isSendRecv(sdp("a=sendrecv")))
        assertTrue(SipDownlinkRtpInactivity.isSendRecv(sdp()))
        assertTrue(SipDownlinkRtpInactivity.isSendRecv(null))
        assertFalse(SipDownlinkRtpInactivity.isSendRecv(sdp("a=sendonly")))
        assertFalse(SipDownlinkRtpInactivity.isSendRecv(sdp("a=recvonly")))
        assertFalse(SipDownlinkRtpInactivity.isSendRecv(sdp("A=Inactive")))
    }
}
