//SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.telephony.Rlog
import java.util.concurrent.atomic.AtomicBoolean

internal data class SipAmrStorageFrame(
    val ft: Int,
    val q: Int,
    val codecFrame: ByteArray,
)

// One RFC 4867 AMR/AMR-WB RTP payload taken apart for the decoder.
internal data class SipAmrRtpFrames(
    // Payload format the packet parsed as (exact length, valid FT values).
    val octetAligned: Boolean,
    val cmr: Int,
    // FT of every ToC entry, NO_DATA and SPEECH_LOST included.
    val frameTypes: List<Int>,
    // Speech and SID frames as AMR storage frames, in ToC order.
    val storageFrames: List<SipAmrStorageFrame>,
)

internal object SipAmrRtpPayload {
    private val amrNbSpeechBitsByFt = intArrayOf(
        95,  // 4.75
        103, // 5.15
        118, // 5.90
        134, // 6.70
        148, // 7.40
        159, // 7.95
        204, // 10.2
        244, // 12.2
        39,  // SID
    )

    private val amrWbSpeechBitsByFt = intArrayOf(
        132, // 6.60
        177, // 8.85
        253, // 12.65
        285, // 14.25
        317, // 15.85
        365, // 18.25
        397, // 19.85
        461, // 23.05
        477, // 23.85
        40,  // SID
    )

    private fun speechBitsForFt(audioCodec: NegotiatedAudioCodec, ft: Int): Int? =
        when (audioCodec.sdpCodecName) {
            "AMR" -> amrNbSpeechBitsByFt.getOrNull(ft)
            "AMR-WB" -> amrWbSpeechBitsByFt.getOrNull(ft)
            else -> null
        }

    private const val FT_SPEECH_LOST = 14
    private const val FT_NO_DATA = 15

    // Speech bits carried for a ToC entry: 0 for NO_DATA and AMR-WB
    // SPEECH_LOST, null for FT values the receiver must discard the packet
    // for (RFC 4867 4.3.2: 9..14 for AMR, 10..13 for AMR-WB).
    private fun tocSpeechBitsForFt(audioCodec: NegotiatedAudioCodec, ft: Int): Int? =
        when {
            ft == FT_NO_DATA -> 0
            ft == FT_SPEECH_LOST && audioCodec.sdpCodecName == "AMR-WB" -> 0
            else -> speechBitsForFt(audioCodec, ft)
        }

    private fun rtpPayloadOffset(packet: ByteArray, packetLength: Int): Int? {
        if (packetLength < 12) return null

        val csrcCount = packet[0].toInt() and 0x0f
        var offset = 12 + csrcCount * 4
        if (packetLength < offset) return null

        val hasExtension = (packet[0].toInt() and 0x10) != 0
        if (hasExtension) {
            if (packetLength < offset + 4) return null
            val extensionLengthWords =
                ((packet[offset + 2].toInt() and 0xff) shl 8) or
                    (packet[offset + 3].toInt() and 0xff)
            offset += 4 + extensionLengthWords * 4
            if (packetLength < offset) return null
        }

        return offset
    }

    // End of the RTP payload: drops RTP padding (P bit, count in the last octet).
    private fun rtpPayloadEnd(packet: ByteArray, packetLength: Int, payloadOffset: Int): Int? {
        val hasPadding = (packet[0].toInt() and 0x20) != 0
        if (!hasPadding) return packetLength
        val paddingLength = packet[packetLength - 1].toInt() and 0xff
        if (paddingLength == 0 || packetLength - paddingLength < payloadOffset) return null
        return packetLength - paddingLength
    }

    private class BitReader(
        private val data: ByteArray,
        private val startBit: Int,
        private val endBit: Int,
    ) {
        private var bit = startBit

        fun readBit(): Int? {
            if (bit >= endBit) return null
            val byteValue = data[bit / 8].toInt() and 0xff
            val value = (byteValue shr (7 - (bit % 8))) and 1
            bit++
            return value
        }

        fun readBits(count: Int): Int? {
            var value = 0
            repeat(count) {
                value = (value shl 1) or (readBit() ?: return null)
            }
            return value
        }

        fun skipToOctet(): Boolean {
            val padding = (8 - ((bit - startBit) % 8)) % 8
            return readBits(padding) != null
        }

        fun remainingBits(): Int = endBit - bit
    }

    fun storageFrameSizeBytes(audioCodec: NegotiatedAudioCodec, ft: Int): Int? {
        val speechBits = speechBitsForFt(audioCodec, ft) ?: return null
        return 1 + ((speechBits + 7) / 8)
    }

    private fun buildRtpHeader(
        payloadType: Int,
        sequenceNumber: Int,
        timestamp: Int,
        marker: Boolean = false,
    ): ByteArray =
        byteArrayOf(
            0x80.toByte(),
            ((if (marker) 0x80 else 0) or (payloadType and 0x7f)).toByte(),
            (sequenceNumber shr 8).toByte(),
            (sequenceNumber and 0xff).toByte(),
            (timestamp shr 24).toByte(),
            ((timestamp shr 16) and 0xff).toByte(),
            ((timestamp shr 8) and 0xff).toByte(),
            (timestamp and 0xff).toByte(),
            0x03,
            0x00,
            0xd2.toByte(),
            0x00,
        )

    fun buildNoDataRtpPacket(
        audioCodec: NegotiatedAudioCodec,
        payloadType: Int,
        sequenceNumber: Int,
        timestamp: Int,
        marker: Boolean = false,
        octetAligned: Boolean = false,
    ): ByteArray {
        // Preserve the current AMR-NB behavior exactly:
        //   CMR=7 (12.2 kbps), F=0, FT=15 (No Data), Q=1.
        //
        // AMR-WB is not selected yet. When it is enabled, this helper is the
        // single place to adjust codec-mode request/no-data framing if needed.
        val noDataPayload = when (audioCodec.sdpCodecName) {
            // Preserve current AMR-NB behavior: CMR=7 requests 12.2 kbit/s.
            "AMR" -> if (octetAligned) {
                byteArrayOf(0x70, 0x7c)
            } else {
                byteArrayOf(0x77.toByte(), 0xc0.toByte())
            }
            // For AMR-WB, do not request a specific codec mode during no-data.
            // CMR=15, F=0, FT=15, Q=1.
            "AMR-WB" -> if (octetAligned) {
                byteArrayOf(0xf0.toByte(), 0x7c)
            } else {
                byteArrayOf(0xf7.toByte(), 0xc0.toByte())
            }
            else -> byteArrayOf(0x77.toByte(), 0xc0.toByte())
        }

        return buildRtpHeader(
            payloadType = payloadType,
            sequenceNumber = sequenceNumber,
            timestamp = timestamp,
            marker = marker,
        ) + noDataPayload
    }

    fun buildRtpPacketFromStorageFrame(
        audioCodec: NegotiatedAudioCodec,
        payloadType: Int,
        sequenceNumber: Int,
        timestamp: Int,
        storageFrame: ByteArray,
        octetAligned: Boolean,
        marker: Boolean = false,
    ): ByteArray? =
        if (octetAligned) {
            buildOctetAlignedRtpPacketFromStorageFrame(
                audioCodec = audioCodec,
                payloadType = payloadType,
                sequenceNumber = sequenceNumber,
                timestamp = timestamp,
                storageFrame = storageFrame,
                marker = marker,
            )
        } else {
            buildBandwidthEfficientRtpPacketFromStorageFrame(
                audioCodec = audioCodec,
                payloadType = payloadType,
                sequenceNumber = sequenceNumber,
                timestamp = timestamp,
                storageFrame = storageFrame,
                marker = marker,
            )
        }

    fun buildBandwidthEfficientRtpPacketFromStorageFrame(
        audioCodec: NegotiatedAudioCodec,
        payloadType: Int,
        sequenceNumber: Int,
        timestamp: Int,
        storageFrame: ByteArray,
        marker: Boolean = false,
    ): ByteArray? {
        if (storageFrame.isEmpty()) return null

        // Android MediaCodec emits AMR storage-format frames:
        //   byte 0 = frame header: [0][FT(4)][Q][P][P]
        //   bytes 1..N = speech bits, MSB-first, octet padded.
        //
        // Build RFC 4867 bandwidth-efficient single-frame payload:
        //   CMR(4), F(1), FT(4), Q(1), speech bits, zero padded to the next
        //   octet. 10 header bits plus e.g. 40 SID bits need 7 octets, one
        //   more than the storage frame.
        val ft = (storageFrame[0].toUByte().toInt() shr 3) and 0x0f
        val q = (storageFrame[0].toUByte().toInt() shr 2) and 0x01
        val speechBits = speechBitsForFt(audioCodec, ft) ?: return null
        val frameSize = 1 + ((speechBits + 7) / 8)
        if (storageFrame.size < frameSize) return null

        val cmr = 0x0f // no codec-mode request
        val f = 0      // one frame only

        val payload = ByteArray((10 + speechBits + 7) / 8)
        var bit = 0
        fun putBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                if ((value shr i) and 1 != 0) {
                    payload[bit / 8] = (payload[bit / 8].toInt() or (0x80 ushr (bit % 8))).toByte()
                }
                bit++
            }
        }
        putBits(cmr, 4)
        putBits(f, 1)
        putBits(ft, 4)
        putBits(q, 1)
        for (i in 0 until speechBits) {
            putBits(storageFrame[1 + i / 8].toInt() shr (7 - (i % 8)), 1)
        }

        return buildRtpHeader(
            payloadType = payloadType,
            sequenceNumber = sequenceNumber,
            timestamp = timestamp,
            marker = marker,
        ) + payload
    }

    fun buildOctetAlignedRtpPacketFromStorageFrame(
        audioCodec: NegotiatedAudioCodec,
        payloadType: Int,
        sequenceNumber: Int,
        timestamp: Int,
        storageFrame: ByteArray,
        marker: Boolean = false,
    ): ByteArray? {
        if (storageFrame.isEmpty()) return null

        // RFC 4867 octet-aligned single-frame payload:
        //   CMR(4) R(4), ToC F(1) FT(4) Q(1) P(2), speech bits zero padded
        //   to the next octet. The ToC octet is the storage frame header
        //   with F=0, the speech octets are the storage frame's.
        val ft = (storageFrame[0].toUByte().toInt() shr 3) and 0x0f
        val q = (storageFrame[0].toUByte().toInt() shr 2) and 0x01
        val speechBits = speechBitsForFt(audioCodec, ft) ?: return null
        val frameSize = 1 + ((speechBits + 7) / 8)
        if (storageFrame.size < frameSize) return null

        val cmr = 0x0f // no codec-mode request
        val f = 0      // one frame only

        val payload = ByteArray(1 + frameSize)
        payload[0] = (cmr shl 4).toByte()
        payload[1] = ((f shl 7) or (ft shl 3) or (q shl 2)).toByte()
        storageFrame.copyInto(payload, destinationOffset = 2, startIndex = 1, endIndex = frameSize)
        val paddingBits = (8 - (speechBits % 8)) % 8
        payload[payload.size - 1] =
            (payload[payload.size - 1].toInt() and (0xff shl paddingBits)).toByte()

        return buildRtpHeader(
            payloadType = payloadType,
            sequenceNumber = sequenceNumber,
            timestamp = timestamp,
            marker = marker,
        ) + payload
    }

    // RFC 4867 single-channel payload, no interleaving, CRC or robust sorting:
    //   bandwidth-efficient: CMR(4), ToC entries F(1) FT(4) Q(1), speech bits
    //     of all frames back to back, zero padded to the next octet;
    //   octet-aligned: CMR(4) R(4), one octet per ToC entry F(1) FT(4) Q(1)
    //     P(2), each frame's speech bits zero padded to the next octet.
    // The payload must have exactly the length its ToC calls for.
    private fun framesFromPayload(
        audioCodec: NegotiatedAudioCodec,
        packet: ByteArray,
        payloadStart: Int,
        payloadEnd: Int,
        octetAligned: Boolean,
    ): SipAmrRtpFrames? {
        val reader = BitReader(packet, payloadStart * 8, payloadEnd * 8)
        val cmr = reader.readBits(4) ?: return null
        if (octetAligned) reader.readBits(4) ?: return null

        val toc = mutableListOf<Pair<Int, Int>>()
        do {
            val follow = reader.readBit() ?: return null
            val ft = reader.readBits(4) ?: return null
            val q = reader.readBit() ?: return null
            if (octetAligned) reader.readBits(2) ?: return null
            tocSpeechBitsForFt(audioCodec, ft) ?: return null
            toc += ft to q
        } while (follow != 0)

        val storageFrames = mutableListOf<SipAmrStorageFrame>()
        for ((ft, q) in toc) {
            val speechBits = tocSpeechBitsForFt(audioCodec, ft) ?: return null
            if (speechBits == 0) continue

            val storage = ByteArray(1 + ((speechBits + 7) / 8))
            storage[0] = (((ft and 0x0f) shl 3) or ((q and 0x01) shl 2)).toByte()
            for (i in 0 until speechBits) {
                val speechBit = reader.readBit() ?: return null
                if (speechBit == 0) continue
                val byteIndex = 1 + i / 8
                val bitIndex = 7 - (i % 8)
                storage[byteIndex] = (storage[byteIndex].toInt() or (1 shl bitIndex)).toByte()
            }
            if (octetAligned && !reader.skipToOctet()) return null

            storageFrames += SipAmrStorageFrame(
                ft = ft,
                q = q,
                codecFrame = storage,
            )
        }
        // Bandwidth-efficient pads to the next octet only; octet-aligned
        // is already on an octet boundary here.
        if (reader.remainingBits() >= 8) return null

        return SipAmrRtpFrames(
            octetAligned = octetAligned,
            cmr = cmr,
            frameTypes = toc.map { it.first },
            storageFrames = storageFrames,
        )
    }

    // Parses with the expected payload format and, when the packet does not
    // fit it, with the other one: some networks answer octet-align=0 and
    // then send octet-aligned packets. SipAmrRtpFrames.octetAligned tells
    // which one matched.
    fun storageFramesFromRtp(
        audioCodec: NegotiatedAudioCodec,
        packet: ByteArray,
        packetLength: Int,
        octetAligned: Boolean,
    ): SipAmrRtpFrames? {
        val payloadStart = rtpPayloadOffset(packet, packetLength) ?: return null
        val payloadEnd = rtpPayloadEnd(packet, packetLength, payloadStart) ?: return null
        if (payloadEnd <= payloadStart) return null

        return framesFromPayload(audioCodec, packet, payloadStart, payloadEnd, octetAligned)
            ?: framesFromPayload(audioCodec, packet, payloadStart, payloadEnd, !octetAligned)
    }
}

// AMR RTP payload format of one call, shared by the downlink receive loop
// and the uplink sender. Starts from the negotiated octet-align value and
// follows the format the remote really sends.
class SipAmrRtpFraming(
    val negotiatedOctetAligned: Boolean = false,
) {
    @Volatile
    var octetAligned: Boolean = negotiatedOctetAligned
        private set
    private val mismatchLogged = AtomicBoolean(false)

    internal fun storageFramesFromRtp(
        logTag: String,
        audioCodec: NegotiatedAudioCodec,
        packet: ByteArray,
        packetLength: Int,
    ): SipAmrRtpFrames? {
        val expectedOctetAligned = octetAligned
        val frames = SipAmrRtpPayload.storageFramesFromRtp(
            audioCodec = audioCodec,
            packet = packet,
            packetLength = packetLength,
            octetAligned = expectedOctetAligned,
        ) ?: return null
        if (frames.octetAligned != expectedOctetAligned) {
            octetAligned = frames.octetAligned
            if (mismatchLogged.compareAndSet(false, true)) {
                Rlog.w(
                    logTag,
                    "Remote AMR RTP is ${formatName(frames.octetAligned)}, " +
                        "negotiated ${formatName(negotiatedOctetAligned)}: " +
                        "codec=${audioCodec.name} length=$packetLength ft=${frames.frameTypes}; " +
                        "decoding and sending ${formatName(frames.octetAligned)} from now on",
                )
            }
        }
        return frames
    }

    // Same object while the negotiated format is unchanged, so a format
    // seen from the remote survives SDP updates of the dialog.
    fun renegotiated(octetAligned: Boolean): SipAmrRtpFraming =
        if (octetAligned == negotiatedOctetAligned) this else SipAmrRtpFraming(octetAligned)

    override fun toString(): String =
        "SipAmrRtpFraming(negotiated=${formatName(negotiatedOctetAligned)} current=${formatName(octetAligned)})"

    companion object {
        fun formatName(octetAligned: Boolean): String =
            if (octetAligned) "octet-aligned" else "bandwidth-efficient"
    }
}
