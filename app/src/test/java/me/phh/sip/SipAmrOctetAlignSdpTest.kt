// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.net.DatagramSocket
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SipAmrOctetAlignSdpTest {
    private fun sdpLines(body: ByteArray): List<String> =
        body.toString(Charsets.US_ASCII).split("\r\n").filter { it.isNotEmpty() }

    private fun attributes(sdp: List<String>): List<String> =
        sdp.filter { it.startsWith("a=") }.map { it.substring(2) }

    private fun answer(vararg media: String): List<String> =
        listOf(
            "v=0",
            "o=- 1 1 IN IP6 2001:db8::1",
            "s=-",
            "c=IN IP6 2001:db8::1",
            "t=0 0",
        ) + media.toList()

    private fun selectFromAnswer(sdp: List<String>): OutgoingDialogMediaSelection =
        SipOutgoingDialogSdp.selectMediaFromAnswer(
            logTag = "test",
            response = SipResponse(
                statusCode = 200,
                statusString = "OK",
                headersParam = mapOf("call-id" to listOf("answer-test")),
                autofill = false,
            ),
            respSdp = sdp,
            respAttributes = attributes(sdp),
            amrNbTrack = 97,
            dtmfNbTrack = 100,
            amrWbMediaCodecAvailable = true,
        )

    private fun selectFromOffer(sdp: List<String>): IncomingInviteMediaSelection? =
        SipIncomingInviteMediaSelector.select(
            sdp = sdp,
            attributes = attributes(sdp),
            incomingCallId = "offer-test",
            amrWbMediaCodecAvailable = true,
            amrWbBandwidthAsKbps = SipCarrierPolicy.DEFAULT_SDP_BANDWIDTH_AS_AMR_WB_KBPS,
            logTag = "test",
        )

    @Test
    fun `only octet-align=1 marks an fmtp line octet-aligned`() {
        assertTrue(SipAmrFmtp.isOctetAligned("fmtp:107 octet-align=1;mode-change-capability=2;max-red=0"))
        assertTrue(SipAmrFmtp.isOctetAligned("a=fmtp:96 mode-change-capability=2; octet-align=1; max-red=0"))
        assertTrue(SipAmrFmtp.isOctetAligned("fmtp:99 max-red=0;OCTET-ALIGN = 1"))
        assertFalse(SipAmrFmtp.isOctetAligned("fmtp:98 octet-align=0; max-red=0; mode-change-capability=2"))
        assertFalse(SipAmrFmtp.isOctetAligned("fmtp:98 mode-change-capability=2;max-red=0"))
        assertFalse(SipAmrFmtp.isOctetAligned("fmtp:98 octet-align=10"))
        assertFalse(SipAmrFmtp.isOctetAligned(""))
        assertFalse(SipAmrFmtp.isOctetAligned(null))
    }

    @Test
    fun `INVITE offer lists both payload formats per AMR codec, AMR-WB first`() {
        DatagramSocket(0, InetAddress.getLoopbackAddress()).use { socket ->
            val offer = SipOutgoingInviteSdp.build(
                logTag = "test",
                rtpSocket = socket,
                localHost = "2001:db8::2",
                ipType = "IP6",
                amrWbMediaCodecAvailable = true,
                singtelStockOutgoingCarrier = false,
                amrWbBandwidthAsKbps = 49,
                maxptimeMs = 120,
            )
            val sdp = sdpLines(offer.inviteBody)
            assertEquals("m=audio ${socket.localPort} RTP/AVP 98 99 97 96 101 100", sdp.single { it.startsWith("m=") })
            val rtpmaps = sdp.filter { it.startsWith("a=rtpmap:") }
            assertEquals(
                listOf(
                    "a=rtpmap:98 AMR-WB/16000",
                    "a=rtpmap:99 AMR-WB/16000",
                    "a=rtpmap:101 telephone-event/16000",
                    "a=rtpmap:97 AMR/8000/1",
                    "a=rtpmap:96 AMR/8000/1",
                    "a=rtpmap:100 telephone-event/8000",
                ),
                rtpmaps,
            )
            fun fmtp(pt: Int): String = sdp.single { it.startsWith("a=fmtp:$pt ") }
            assertFalse(SipAmrFmtp.isOctetAligned(fmtp(98)))
            assertTrue(SipAmrFmtp.isOctetAligned(fmtp(99)))
            assertFalse(SipAmrFmtp.isOctetAligned(fmtp(97)))
            assertTrue(SipAmrFmtp.isOctetAligned(fmtp(96)))
            assertTrue(sdp.contains("b=AS:49"))
            assertTrue(sdp.contains("a=ptime:20"))
            assertTrue(sdp.contains("a=maxptime:120"))
            assertEquals(97, offer.amrNbTrack)
            assertEquals(100, offer.dtmfNbTrack)

            val nbOnly = sdpLines(
                SipOutgoingInviteSdp.build(
                    logTag = "test",
                    rtpSocket = socket,
                    localHost = "2001:db8::2",
                    ipType = "IP6",
                    amrWbMediaCodecAvailable = false,
                    singtelStockOutgoingCarrier = false,
                    amrWbBandwidthAsKbps = 49,
                ).inviteBody,
            )
            assertTrue(nbOnly.contains("b=AS:38"))
            assertEquals("m=audio ${socket.localPort} RTP/AVP 97 96 100", nbOnly.single { it.startsWith("m=") })

            val singtel = sdpLines(
                SipOutgoingInviteSdp.build(
                    logTag = "test",
                    rtpSocket = socket,
                    localHost = "2001:db8::2",
                    ipType = "IP6",
                    amrWbMediaCodecAvailable = true,
                    singtelStockOutgoingCarrier = true,
                    amrWbBandwidthAsKbps = SipCarrierPolicy.DEFAULT_SDP_BANDWIDTH_AS_AMR_WB_KBPS,
                ).sdp,
            )
            assertTrue(SipAmrFmtp.isOctetAligned(singtel.single { it.startsWith("a=fmtp:99 ") }))
            assertFalse(SipAmrFmtp.isOctetAligned(singtel.single { it.startsWith("a=fmtp:98 ") }))
        }
    }

    @Test
    fun `answer keeping the octet-aligned AMR-WB payload type selects it`() {
        val selection = selectFromAnswer(
            answer(
                "m=audio 40000 RTP/AVP 99 101",
                "a=rtpmap:99 AMR-WB/16000",
                "a=fmtp:99 octet-align=1;mode-change-capability=2;max-red=0",
                "a=rtpmap:101 telephone-event/16000",
                "a=fmtp:101 0-15",
            ),
        )
        assertEquals(SipAudioCodecs.AMR_WB, selection.dialogAudioCodec)
        assertEquals(99, selection.dialogAmrTrack)
        assertTrue(selection.dialogAmrOctetAligned)
        assertEquals(101, selection.dialogDtmfTrack)
    }

    @Test
    fun `answer with octet-align=0 stays bandwidth-efficient`() {
        val selection = selectFromAnswer(
            answer(
                "m=audio 40000 RTP/AVP 98 101",
                "a=rtpmap:98 AMR-WB/16000",
                "a=fmtp:98 octet-align=0; max-red=0; mode-change-capability=2",
                "a=rtpmap:101 telephone-event/16000",
            ),
        )
        assertEquals(SipAudioCodecs.AMR_WB, selection.dialogAudioCodec)
        assertEquals(98, selection.dialogAmrTrack)
        assertFalse(selection.dialogAmrOctetAligned)
    }

    @Test
    fun `answer keeping both formats prefers bandwidth-efficient`() {
        val selection = selectFromAnswer(
            answer(
                "m=audio 40000 RTP/AVP 99 98 101",
                "a=rtpmap:99 AMR-WB/16000",
                "a=fmtp:99 octet-align=1",
                "a=rtpmap:98 AMR-WB/16000",
                "a=fmtp:98 octet-align=0",
                "a=rtpmap:101 telephone-event/16000",
            ),
        )
        assertEquals(98, selection.dialogAmrTrack)
        assertFalse(selection.dialogAmrOctetAligned)
    }

    @Test
    fun `answer with octet-aligned AMR only selects it`() {
        val selection = selectFromAnswer(
            answer(
                "m=audio 40000 RTP/AVP 96 100",
                "a=rtpmap:96 AMR/8000/1",
                "a=fmtp:96 mode-change-capability=2;octet-align=1;max-red=0",
                "a=rtpmap:100 telephone-event/8000",
            ),
        )
        assertEquals(SipAudioCodecs.AMR_NB, selection.dialogAudioCodec)
        assertEquals(96, selection.dialogAmrTrack)
        assertTrue(selection.dialogAmrOctetAligned)
        assertEquals(100, selection.dialogDtmfTrack)
    }

    @Test
    fun `incoming offer with both formats answers bandwidth-efficient AMR-WB`() {
        val selection = selectFromOffer(
            answer(
                "m=audio 30000 RTP/AVP 116 107 118 96 111 110",
                "a=rtpmap:116 AMR-WB/16000/1",
                "a=fmtp:116 mode-change-capability=2;max-red=0",
                "a=rtpmap:107 AMR-WB/16000/1",
                "a=fmtp:107 octet-align=1;mode-change-capability=2;max-red=0",
                "a=rtpmap:118 AMR/8000/1",
                "a=fmtp:118 mode-change-capability=2;max-red=0",
                "a=rtpmap:96 AMR/8000/1",
                "a=fmtp:96 octet-align=1;mode-change-capability=2;max-red=0",
                "a=rtpmap:111 telephone-event/16000",
                "a=fmtp:111 0-15",
                "a=rtpmap:110 telephone-event/8000",
                "a=fmtp:110 0-15",
            ),
        )
        assertNotNull(selection)
        assertEquals(SipAudioCodecs.AMR_WB, selection!!.selectedAudioCodec)
        assertEquals(116, selection.amrTrack)
        assertFalse(selection.amrOctetAligned)
        assertEquals(111, selection.dtmfTrack)
    }

    @Test
    fun `incoming offer with octet-aligned AMR-WB only keeps AMR-WB`() {
        val selection = selectFromOffer(
            answer(
                "m=audio 30000 RTP/AVP 107 96 111 110",
                "a=rtpmap:107 AMR-WB/16000/1",
                "a=fmtp:107 octet-align=1;mode-change-capability=2;max-red=0",
                "a=rtpmap:96 AMR/8000/1",
                "a=fmtp:96 octet-align=1;mode-change-capability=2;max-red=0",
                "a=rtpmap:111 telephone-event/16000",
                "a=rtpmap:110 telephone-event/8000",
            ),
        )
        assertNotNull(selection)
        assertEquals(SipAudioCodecs.AMR_WB, selection!!.selectedAudioCodec)
        assertEquals(107, selection.amrTrack)
        assertTrue(selection.amrOctetAligned)
        assertTrue(SipAmrFmtp.isOctetAligned(selection.amrFmtpAnswer))
    }

    @Test
    fun `UPDATE offer with octet-aligned payload type only carries the format`() {
        val attributes = listOf(
            "rtpmap:107 AMR-WB/16000/1",
            "fmtp:107 octet-align=1;mode-change-capability=2;max-red=0",
            "rtpmap:111 telephone-event/16000",
        )
        val selection = SipUpdateSdpMediaSelector.select(
            logTag = "test",
            attributes = attributes,
            offeredPayloads = setOf(107, 111),
            selectedAudioCodec = SipAudioCodecs.AMR_WB,
            requestCallId = "update-test",
        )
        assertNotNull(selection)
        assertEquals(107, selection!!.amrTrack)
        assertTrue(selection.amrOctetAligned)

        val inDialog = SipInDialogInvite.selectMedia(
            attributes = attributes,
            offeredPayloads = listOf(107, 111),
            selectedAudioCodec = SipAudioCodecs.AMR_WB,
            preferredAmrTrack = 107,
            preferredDtmfTrack = 111,
            logTag = "test",
        )
        assertNotNull(inDialog)
        assertTrue(inDialog!!.amrOctetAligned)
    }

    @Test
    fun `default fmtp answer carries the negotiated format`() {
        assertEquals(
            "fmtp:99 octet-align=1;mode-change-capability=2;max-red=0",
            SipAudioCodecNegotiator.defaultSpeechFmtpAnswer(99, SipAudioCodecs.AMR_WB, octetAligned = true),
        )
        assertEquals(
            "fmtp:97 mode-set=7;octet-align=0;max-red=0",
            SipAudioCodecNegotiator.defaultSpeechFmtpAnswer(97, SipAudioCodecs.AMR_NB),
        )
    }
}
