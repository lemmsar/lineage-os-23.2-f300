// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SipSdpPayloadSelectionTest {
    private fun attributes(sdp: List<String>): List<String> =
        sdp.filter { it.startsWith("a=") }.map { it.substring(2) }

    private fun sdp(vararg media: String): List<String> =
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

    private fun selectFromReInvite(
        sdp: List<String>,
        codec: NegotiatedAudioCodec,
        amrTrack: Int,
        dtmfTrack: Int,
    ): InDialogInviteMediaSelection? =
        SipInDialogInvite.selectMedia(
            attributes = attributes(sdp),
            offeredPayloads = SipAudioCodecSdpLogger.listedAudioPayloads(sdp).orEmpty(),
            selectedAudioCodec = codec,
            preferredAmrTrack = amrTrack,
            preferredDtmfTrack = dtmfTrack,
            logTag = "test",
        )

    private fun assertOutgoing(
        selection: OutgoingDialogMediaSelection,
        codec: NegotiatedAudioCodec,
        amrTrack: Int,
        dtmfTrack: Int,
    ) {
        assertEquals(
            listOf(codec.name, amrTrack, dtmfTrack),
            listOf(selection.dialogAudioCodec.name, selection.dialogAmrTrack, selection.dialogDtmfTrack),
        )
    }

    @Test
    fun `codec names match in any case, in offers and answers`() {
        for ((speech, tones) in listOf(
            "AMR-WB/16000" to "telephone-event/16000",
            "amr-wb/16000" to "telephone-event/16000",
            "AMR-WB/16000" to "TELEPHONE-EVENT/16000",
            "Amr-Wb/16000/1" to "Telephone-Event/16000",
        )) {
            val lines = sdp(
                "m=audio 40000 RTP/AVP 98 101",
                "a=rtpmap:98 $speech",
                "a=fmtp:98 octet-align=0",
                "a=rtpmap:101 $tones",
            )
            assertOutgoing(selectFromAnswer(lines), SipAudioCodecs.AMR_WB, amrTrack = 98, dtmfTrack = 101)

            val incoming = selectFromOffer(lines)
            assertNotNull("$speech $tones", incoming)
            assertEquals(SipAudioCodecs.AMR_WB, incoming!!.selectedAudioCodec)
            assertEquals(98, incoming.amrTrack)
            assertEquals(101, incoming.dtmfTrack)
            // The answer repeats the rtpmap as the other side wrote it.
            assertEquals("rtpmap:98 $speech", incoming.amrTrackDesc)

            assertEquals(98, selectFromReInvite(lines, SipAudioCodecs.AMR_WB, 98, 101)?.amrTrack)
            assertEquals(
                98,
                SipUpdateSdpMediaSelector.select(
                    logTag = "test",
                    attributes = attributes(lines),
                    offeredPayloads = setOf(98, 101),
                    selectedAudioCodec = SipAudioCodecs.AMR_WB,
                    requestCallId = "update-test",
                )?.amrTrack,
            )
        }
    }

    @Test
    fun `an rtpmap that is not on the m= line is never chosen`() {
        val lines = sdp(
            "m=audio 40000 RTP/AVP 97 100",
            "a=rtpmap:98 AMR-WB/16000",
            "a=rtpmap:101 telephone-event/16000",
            "a=rtpmap:97 AMR/8000/1",
            "a=rtpmap:100 telephone-event/8000",
        )
        val incoming = selectFromOffer(lines)
        assertNotNull(incoming)
        assertEquals(SipAudioCodecs.AMR_NB, incoming!!.selectedAudioCodec)
        assertEquals(listOf(97, 100), incoming.allTracks)
        assertOutgoing(selectFromAnswer(lines), SipAudioCodecs.AMR_NB, amrTrack = 97, dtmfTrack = 100)

        // A running AMR-WB call cannot keep payload types the new offer does not list.
        assertNull(selectFromReInvite(lines, SipAudioCodecs.AMR_WB, 98, 101))
        assertEquals(97, selectFromReInvite(lines, SipAudioCodecs.AMR_NB, 97, 100)?.amrTrack)
    }

    @Test
    fun `an offer without any listed speech codec is refused`() {
        assertNull(
            selectFromOffer(
                sdp(
                    "m=audio 40000 RTP/AVP 8 101",
                    "a=rtpmap:8 PCMA/8000",
                    "a=rtpmap:98 AMR-WB/16000",
                    "a=rtpmap:101 telephone-event/16000",
                ),
            ),
        )
    }

    @Test
    fun `an AMR-WB answer without telephone-event keeps AMR-WB`() {
        assertOutgoing(
            selectFromAnswer(
                sdp(
                    "m=audio 40000 RTP/AVP 98",
                    "a=rtpmap:98 AMR-WB/16000",
                ),
            ),
            SipAudioCodecs.AMR_WB,
            amrTrack = 98,
            dtmfTrack = 101,
        )
    }

    @Test
    fun `an AMR-WB answer with the 8 kHz telephone-event keeps AMR-WB and that payload type`() {
        val selection = selectFromAnswer(
            sdp(
                "m=audio 40000 RTP/AVP 99 100",
                "a=rtpmap:99 AMR-WB/16000",
                "a=fmtp:99 octet-align=1",
                "a=rtpmap:100 telephone-event/8000",
            ),
        )
        assertOutgoing(selection, SipAudioCodecs.AMR_WB, amrTrack = 99, dtmfTrack = 100)
        assertTrue(selection.dialogAmrOctetAligned)
    }

    @Test
    fun `an AMR answer without telephone-event keeps the answered payload type and format`() {
        val selection = selectFromAnswer(
            sdp(
                "m=audio 40000 RTP/AVP 96",
                "a=rtpmap:96 AMR/8000/1",
                "a=fmtp:96 octet-align=1",
            ),
        )
        assertOutgoing(selection, SipAudioCodecs.AMR_NB, amrTrack = 96, dtmfTrack = 100)
        assertTrue(selection.dialogAmrOctetAligned)
    }

    @Test
    fun `an answer with both codecs and only the 8 kHz telephone-event stays on AMR`() {
        assertOutgoing(
            selectFromAnswer(
                sdp(
                    "m=audio 40000 RTP/AVP 98 97 100",
                    "a=rtpmap:98 AMR-WB/16000",
                    "a=rtpmap:97 AMR/8000/1",
                    "a=rtpmap:100 telephone-event/8000",
                ),
            ),
            SipAudioCodecs.AMR_NB,
            amrTrack = 97,
            dtmfTrack = 100,
        )
    }

    @Test
    fun `an answer without a known speech codec still falls back to the offered AMR`() {
        val selection = selectFromAnswer(sdp("m=audio 40000 RTP/AVP 97 100"))
        assertOutgoing(selection, SipAudioCodecs.AMR_NB, amrTrack = 97, dtmfTrack = 100)
        assertFalse(selection.dialogAmrOctetAligned)
    }
}
