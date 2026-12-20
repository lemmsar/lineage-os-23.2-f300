// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.net.DatagramSocket
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A connected socket would drop the RTP of a media gateway that sends from another port. */
class SipIncomingRtpSocketTest {
    private val loopback = InetAddress.getLoopbackAddress()
    private val answerSdp = listOf("c=IN IP4 127.0.0.1", "m=audio 40000 RTP/AVP 98")

    private fun call(outgoing: Boolean, rtpSocket: DatagramSocket) = SipHandler.Call(
        outgoing = outgoing,
        callHeaders = mapOf("call-id" to listOf("call1")),
        sdp = ByteArray(0),
        audioCodec = SipAudioCodecs.AMR_WB,
        amrTrack = 98,
        amrTrackDesc = "rtpmap:98 AMR-WB/16000",
        dtmfTrack = 97,
        dtmfTrackDesc = "rtpmap:97 telephone-event/16000",
        rtpRemoteAddr = loopback,
        rtpRemotePort = 40000,
        rtpSocket = rtpSocket,
        hasEarlyMedia = false,
        remoteContact = "sip:test",
    )

    private fun connectedAfterUpdate(outgoing: Boolean): Boolean =
        DatagramSocket(0, loopback).use { rtpSocket ->
            SipUpdateRtpEndpointConnector.connectIfNeeded(
                call = call(outgoing, rtpSocket),
                rtpRemoteAddr = loopback,
                rtpRemotePort = 40000,
                requestCallId = "call1",
                logTag = "test",
            )
            rtpSocket.isConnected
        }

    private fun connectedAfterReinvite(outgoing: Boolean): Boolean =
        DatagramSocket(0, loopback).use { rtpSocket ->
            val endpoint = SipOutgoingDialogSdp.connectRtpEndpointFromAnswer(
                logTag = "test",
                respSdp = answerSdp,
                rtpSocket = rtpSocket,
                outgoingCall = outgoing,
            )
            assertEquals(loopback, endpoint.rtpRemoteAddr)
            assertEquals(40000, endpoint.rtpRemotePortInt)
            rtpSocket.isConnected
        }

    @Test
    fun `an UPDATE leaves the RTP socket of an incoming call unconnected`() {
        assertTrue(connectedAfterUpdate(outgoing = true))
        assertFalse(connectedAfterUpdate(outgoing = false))
    }

    @Test
    fun `a resume leaves the RTP socket of an incoming call unconnected`() {
        assertTrue(connectedAfterReinvite(outgoing = true))
        assertFalse(connectedAfterReinvite(outgoing = false))
    }
}
