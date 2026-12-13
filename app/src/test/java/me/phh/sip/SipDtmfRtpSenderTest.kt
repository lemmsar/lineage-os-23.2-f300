// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class SipDtmfRtpSenderTest {
    /** One side of a call on the loopback interface, with the far end that records the packets. */
    private class TestCall(callId: String, dtmfTrack: Int) : AutoCloseable {
        private val farEnd = DatagramSocket(0, InetAddress.getLoopbackAddress()).apply { soTimeout = 200 }
        private val nearEnd = DatagramSocket(0, InetAddress.getLoopbackAddress())
        val call = SipHandler.Call(
            outgoing = true,
            callHeaders = mapOf("call-id" to listOf(callId)),
            sdp = ByteArray(0),
            audioCodec = SipAudioCodecs.AMR_WB,
            amrTrack = 98,
            amrTrackDesc = "rtpmap:98 AMR-WB/16000",
            dtmfTrack = dtmfTrack,
            dtmfTrackDesc = "rtpmap:$dtmfTrack telephone-event/16000",
            rtpRemoteAddr = InetAddress.getLoopbackAddress(),
            rtpRemotePort = farEnd.localPort,
            rtpSocket = nearEnd,
            hasEarlyMedia = false,
            remoteContact = "sip:test",
        )

        fun received(): List<ByteArray> {
            val packets = mutableListOf<ByteArray>()
            while (true) {
                val packet = DatagramPacket(ByteArray(64), 64)
                try {
                    farEnd.receive(packet)
                } catch (_: SocketTimeoutException) {
                    return packets
                }
                packets += packet.data.copyOf(packet.length)
            }
        }

        override fun close() {
            farEnd.close()
            nearEnd.close()
        }
    }

    private val steps = SipDtmfEventMapper.durationSteps(2560)
    private val callStopped = AtomicBoolean(false)
    private val sequenceNumber = AtomicInteger(500)
    private var current: SipHandler.Call? = null

    /** Presses "5" in the call with [callId]; [afterPacket] runs in the gap after the n-th packet. */
    private fun press(callId: String, afterPacket: (Int) -> Unit = {}) {
        var sent = 0
        SipDtmfRtpSender.sendEvent(
            logTag = "test",
            char = '5',
            event = 5,
            timestamp = 16000,
            durationSteps = steps,
            callId = callId,
            currentCall = { current },
            callStopped = callStopped,
            rtpSequenceNumber = sequenceNumber,
            pause = { afterPacket(++sent) },
        )
    }

    private fun payloadTypes(packets: List<ByteArray>): List<Int> = packets.map { it[1].toInt() and 0x7f }

    @Test
    fun `a key press in a steady call sends the six packets of the event`() {
        TestCall("a", dtmfTrack = 100).use { a ->
            current = a.call
            press("a")
            val packets = a.received()
            val expected = steps.mapIndexed { index, duration ->
                SipDtmfRtpPacketBuilder.buildTelephoneEventPacket(
                    payloadType = 100,
                    sequenceNumber = 500 + index,
                    timestamp = 16000,
                    event = 5,
                    duration = duration,
                    repeatIndex = index,
                )
            }
            assertEquals(6, packets.size)
            expected.zip(packets).forEach { (want, got) -> assertArrayEquals(want, got) }
            assertEquals(506, sequenceNumber.get())
        }
    }

    @Test
    fun `the rest of a key press does not go to the call that became active`() {
        TestCall("a", dtmfTrack = 100).use { a ->
            TestCall("b", dtmfTrack = 111).use { b ->
                current = a.call
                press("a") { sent -> if (sent == 1) current = b.call }
                assertEquals(listOf(100), payloadTypes(a.received()))
                assertEquals(0, b.received().size)
                // The refused packets leave no gap in the sequence numbers of the next call.
                assertEquals(501, sequenceNumber.get())
            }
        }
    }

    @Test
    fun `nothing is sent when the call changed before the first packet`() {
        TestCall("a", dtmfTrack = 100).use { a ->
            TestCall("b", dtmfTrack = 111).use { b ->
                current = b.call
                press("a")
                assertEquals(0, a.received().size + b.received().size)
            }
        }
    }

    @Test
    fun `hold and hangup stop the key press`() {
        TestCall("a", dtmfTrack = 100).use { a ->
            current = a.call
            press("a") { sent -> if (sent == 2) callStopped.set(true) }
            assertEquals(2, a.received().size)

            callStopped.set(false)
            press("a") { sent -> if (sent == 3) current = null }
            assertEquals(3, a.received().size)
        }
    }

    @Test
    fun `a renegotiation of the same call continues with its new payload type`() {
        TestCall("a", dtmfTrack = 100).use { a ->
            current = a.call
            press("a") { sent -> if (sent == 2) current = a.call.copy(dtmfTrack = 111) }
            assertEquals(listOf(100, 100, 111, 111, 111, 111), payloadTypes(a.received()))
        }
    }
}
