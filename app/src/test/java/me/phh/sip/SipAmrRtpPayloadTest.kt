// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// RFC 4867 payloads built bit by bit, independent of SipAmrRtpPayload.
internal class AmrTestBits {
    private val bits = mutableListOf<Int>()

    fun put(value: Int, count: Int): AmrTestBits {
        for (i in count - 1 downTo 0) bits += (value shr i) and 1
        return this
    }

    fun put(values: List<Int>): AmrTestBits {
        bits += values
        return this
    }

    fun padToOctet(): AmrTestBits {
        while (bits.size % 8 != 0) bits += 0
        return this
    }

    fun toBytes(): ByteArray {
        padToOctet()
        return ByteArray(bits.size / 8) { i ->
            var v = 0
            for (b in 0 until 8) v = (v shl 1) or bits[i * 8 + b]
            v.toByte()
        }
    }
}

internal object AmrTestFrames {
    val wbBits = intArrayOf(132, 177, 253, 285, 317, 365, 397, 461, 477, 40)
    val nbBits = intArrayOf(95, 103, 118, 134, 148, 159, 204, 244, 39)

    fun speech(count: Int, seed: Long): List<Int> {
        val random = Random(seed)
        return List(count) { random.nextInt(2) }
    }

    // AMR storage frame: [0][FT(4)][Q][00] + speech bits MSB first, zero padded.
    fun storageFrame(ft: Int, q: Int, speech: List<Int>): ByteArray =
        AmrTestBits().put(0, 1).put(ft, 4).put(q, 1).put(0, 2).put(speech).toBytes()

    fun rtp(payload: ByteArray, payloadType: Int = 98, padding: Int = 0): ByteArray {
        val header = byteArrayOf(
            (if (padding > 0) 0xa0 else 0x80).toByte(), payloadType.toByte(),
            0x00, 0x01, 0x00, 0x00, 0x01, 0x40,
            0x12, 0x34, 0x56, 0x78,
        )
        val pad = if (padding > 0) ByteArray(padding).also { it[padding - 1] = padding.toByte() } else ByteArray(0)
        return header + payload + pad
    }

    data class Frame(val ft: Int, val q: Int, val speech: List<Int>)

    fun bandwidthEfficient(cmr: Int, frames: List<Frame>): ByteArray {
        val bits = AmrTestBits().put(cmr, 4)
        frames.forEachIndexed { i, f ->
            bits.put(if (i < frames.size - 1) 1 else 0, 1).put(f.ft, 4).put(f.q, 1)
        }
        frames.forEach { bits.put(it.speech) }
        return bits.toBytes()
    }

    fun octetAligned(cmr: Int, frames: List<Frame>): ByteArray {
        val bits = AmrTestBits().put(cmr, 4).put(0, 4)
        frames.forEachIndexed { i, f ->
            bits.put(if (i < frames.size - 1) 1 else 0, 1).put(f.ft, 4).put(f.q, 1).put(0, 2)
        }
        frames.forEach { bits.put(it.speech).padToOctet() }
        return bits.toBytes()
    }
}

class SipAmrRtpPayloadTest {
    private val wb = SipAudioCodecs.AMR_WB
    private val nb = SipAudioCodecs.AMR_NB

    private fun wbFrame(ft: Int, seed: Long, q: Int = 1): AmrTestFrames.Frame =
        AmrTestFrames.Frame(ft, q, AmrTestFrames.speech(AmrTestFrames.wbBits[ft], seed))

    private fun parse(
        packet: ByteArray,
        octetAligned: Boolean,
        codec: NegotiatedAudioCodec = wb,
    ): SipAmrRtpFrames? =
        SipAmrRtpPayload.storageFramesFromRtp(codec, packet, packet.size, octetAligned)

    private fun assertFrames(expected: List<AmrTestFrames.Frame>, actual: SipAmrRtpFrames) {
        assertEquals(expected.size, actual.storageFrames.size)
        expected.zip(actual.storageFrames).forEach { (e, a) ->
            assertEquals(e.ft, a.ft)
            assertEquals(e.q, a.q)
            assertArrayEquals(AmrTestFrames.storageFrame(e.ft, e.q, e.speech), a.codecFrame)
        }
    }

    @Test
    fun `octet-aligned AMR-WB single frames have the sizes seen from KT`() {
        for ((ft, payloadBytes) in listOf(2 to 34, 8 to 62, 9 to 7)) {
            val frame = wbFrame(ft, seed = ft.toLong())
            val payload = AmrTestFrames.octetAligned(15, listOf(frame))
            assertEquals(payloadBytes, payload.size)

            val parsed = parse(AmrTestFrames.rtp(payload), octetAligned = true)!!
            assertTrue(parsed.octetAligned)
            assertEquals(15, parsed.cmr)
            assertEquals(listOf(ft), parsed.frameTypes)
            assertFrames(listOf(frame), parsed)
        }
    }

    @Test
    fun `octet-aligned packets are recognised when bandwidth-efficient was negotiated`() {
        for (ft in listOf(2, 8, 9)) {
            val frame = wbFrame(ft, seed = 100L + ft)
            val packet = AmrTestFrames.rtp(AmrTestFrames.octetAligned(15, listOf(frame)))

            val parsed = parse(packet, octetAligned = false)!!
            assertTrue(parsed.octetAligned)
            assertFrames(listOf(frame), parsed)
        }
    }

    @Test
    fun `bandwidth-efficient AMR-WB 23_85 single frame from the announcement gateway`() {
        val frame = wbFrame(8, seed = 7)
        val payload = AmrTestFrames.bandwidthEfficient(15, listOf(frame))
        assertEquals(61, payload.size)

        for (negotiatedOctetAligned in listOf(false, true)) {
            val parsed = parse(AmrTestFrames.rtp(payload), negotiatedOctetAligned)!!
            assertFalse(parsed.octetAligned)
            assertEquals(15, parsed.cmr)
            assertFrames(listOf(frame), parsed)
        }
    }

    @Test
    fun `bandwidth-efficient AMR-WB sizes for every speech mode and SID`() {
        for (ft in 0..9) {
            val frame = wbFrame(ft, seed = 200L + ft)
            val payload = AmrTestFrames.bandwidthEfficient(15, listOf(frame))
            assertEquals((10 + AmrTestFrames.wbBits[ft] + 7) / 8, payload.size)
            val parsed = parse(AmrTestFrames.rtp(payload), octetAligned = false)!!
            assertFalse(parsed.octetAligned)
            assertFrames(listOf(frame), parsed)
        }
    }

    @Test
    fun `bandwidth-efficient multi-frame packet gives every frame in order`() {
        val frames = listOf(wbFrame(2, seed = 1), wbFrame(2, seed = 2, q = 0), wbFrame(8, seed = 3))
        val payload = AmrTestFrames.bandwidthEfficient(2, frames)

        val parsed = parse(AmrTestFrames.rtp(payload), octetAligned = false)!!
        assertFalse(parsed.octetAligned)
        assertEquals(2, parsed.cmr)
        assertEquals(listOf(2, 2, 8), parsed.frameTypes)
        assertFrames(frames, parsed)
    }

    @Test
    fun `octet-aligned multi-frame packet skips NO_DATA and keeps SID`() {
        val noData = AmrTestFrames.Frame(15, 1, emptyList())
        val frames = listOf(wbFrame(8, seed = 4), noData, wbFrame(9, seed = 5))
        val payload = AmrTestFrames.octetAligned(15, frames)
        assertEquals(1 + 3 + 60 + 5, payload.size)

        val parsed = parse(AmrTestFrames.rtp(payload), octetAligned = true)!!
        assertTrue(parsed.octetAligned)
        assertEquals(listOf(8, 15, 9), parsed.frameTypes)
        assertFrames(listOf(frames[0], frames[2]), parsed)
    }

    @Test
    fun `NO_DATA only packets parse to no frame in both formats`() {
        val noData = listOf(AmrTestFrames.Frame(15, 1, emptyList()))
        val be = AmrTestFrames.bandwidthEfficient(15, noData)
        assertArrayEquals(byteArrayOf(0xf7.toByte(), 0xc0.toByte()), be)
        val oa = AmrTestFrames.octetAligned(15, noData)
        assertArrayEquals(byteArrayOf(0xf0.toByte(), 0x7c), oa)

        val parsedBe = parse(AmrTestFrames.rtp(be), octetAligned = false)!!
        assertFalse(parsedBe.octetAligned)
        assertEquals(listOf(15), parsedBe.frameTypes)
        assertTrue(parsedBe.storageFrames.isEmpty())

        val parsedOa = parse(AmrTestFrames.rtp(oa), octetAligned = false)!!
        assertTrue(parsedOa.octetAligned)
        assertTrue(parsedOa.storageFrames.isEmpty())
    }

    @Test
    fun `AMR-WB SPEECH_LOST carries no frame, AMR-NB FT 14 is rejected`() {
        val lost = listOf(AmrTestFrames.Frame(14, 0, emptyList()))
        val parsed = parse(AmrTestFrames.rtp(AmrTestFrames.octetAligned(15, lost)), octetAligned = true)!!
        assertEquals(listOf(14), parsed.frameTypes)
        assertTrue(parsed.storageFrames.isEmpty())

        assertNull(parse(AmrTestFrames.rtp(AmrTestFrames.octetAligned(15, lost)), octetAligned = true, codec = nb))
    }

    @Test
    fun `reserved frame types discard the packet`() {
        // AMR-WB FT 10..13 and AMR FT 9..14 (RFC 4867 4.3.2).
        val wbReserved = AmrTestFrames.Frame(11, 1, emptyList())
        assertNull(parse(AmrTestFrames.rtp(AmrTestFrames.octetAligned(15, listOf(wbReserved))), true))
        assertNull(parse(AmrTestFrames.rtp(AmrTestFrames.bandwidthEfficient(15, listOf(wbReserved))), false))

        val nbReserved = AmrTestFrames.Frame(9, 1, emptyList())
        assertNull(parse(AmrTestFrames.rtp(AmrTestFrames.octetAligned(7, listOf(nbReserved))), true, nb))
    }

    @Test
    fun `payloads matching neither format exactly are dropped`() {
        val frame = wbFrame(2, seed = 9)
        val be = AmrTestFrames.bandwidthEfficient(15, listOf(frame))
        assertNull(parse(AmrTestFrames.rtp(be + 0), octetAligned = false))
        assertNull(parse(AmrTestFrames.rtp(be.copyOf(be.size - 1)), octetAligned = false))
        val oa = AmrTestFrames.octetAligned(15, listOf(frame))
        assertNull(parse(AmrTestFrames.rtp(oa.copyOf(oa.size - 1)), octetAligned = true))
        assertNull(parse(AmrTestFrames.rtp(byteArrayOf()), octetAligned = false))
    }

    @Test
    fun `AMR-NB 12_2 in both formats`() {
        val frame = AmrTestFrames.Frame(7, 1, AmrTestFrames.speech(244, 11))
        val be = AmrTestFrames.bandwidthEfficient(7, listOf(frame))
        assertEquals(32, be.size)
        val oa = AmrTestFrames.octetAligned(7, listOf(frame))
        assertEquals(33, oa.size)

        val parsedBe = parse(AmrTestFrames.rtp(be, 97), octetAligned = false, codec = nb)!!
        assertFalse(parsedBe.octetAligned)
        assertEquals(7, parsedBe.cmr)
        assertFrames(listOf(frame), parsedBe)

        val parsedOa = parse(AmrTestFrames.rtp(oa, 97), octetAligned = false, codec = nb)!!
        assertTrue(parsedOa.octetAligned)
        assertFrames(listOf(frame), parsedOa)
    }

    @Test
    fun `RTP padding is not part of the AMR payload`() {
        val frame = wbFrame(2, seed = 12)
        val packet = AmrTestFrames.rtp(AmrTestFrames.bandwidthEfficient(15, listOf(frame)), padding = 3)
        val parsed = parse(packet, octetAligned = false)!!
        assertFalse(parsed.octetAligned)
        assertFrames(listOf(frame), parsed)
    }

    @Test
    fun `framing follows an octet-aligned remote once and keeps it`() {
        val framing = SipAmrRtpFraming(negotiatedOctetAligned = false)
        assertFalse(framing.octetAligned)

        val be = AmrTestFrames.rtp(AmrTestFrames.bandwidthEfficient(15, listOf(wbFrame(2, seed = 13))))
        assertFalse(framing.storageFramesFromRtp("test", wb, be, be.size)!!.octetAligned)
        assertFalse(framing.octetAligned)

        val oa = AmrTestFrames.rtp(AmrTestFrames.octetAligned(15, listOf(wbFrame(2, seed = 14))))
        val parsed = framing.storageFramesFromRtp("test", wb, oa, oa.size)
        assertNotNull(parsed)
        assertTrue(parsed!!.octetAligned)
        assertTrue(framing.octetAligned)
        assertFalse(framing.negotiatedOctetAligned)

        // Same negotiated value keeps what was seen from the remote.
        assertTrue(framing.renegotiated(false) === framing)
        val renegotiated = framing.renegotiated(true)
        assertTrue(renegotiated.negotiatedOctetAligned)
        assertTrue(renegotiated.octetAligned)
    }

    private fun payloadOf(packet: ByteArray): ByteArray = packet.copyOfRange(12, packet.size)

    private fun build(
        codec: NegotiatedAudioCodec,
        storageFrame: ByteArray,
        octetAligned: Boolean,
    ): ByteArray =
        SipAmrRtpPayload.buildRtpPacketFromStorageFrame(
            audioCodec = codec,
            payloadType = 99,
            sequenceNumber = 0x1234,
            timestamp = 0x00010140,
            storageFrame = storageFrame,
            octetAligned = octetAligned,
            marker = true,
        )!!

    @Test
    fun `packetizer writes RFC 4867 single frames in both formats for every mode`() {
        for ((codec, bits) in listOf(wb to AmrTestFrames.wbBits, nb to AmrTestFrames.nbBits)) {
            for (ft in bits.indices) {
                val frame = AmrTestFrames.Frame(ft, 1, AmrTestFrames.speech(bits[ft], 300L + ft))
                val storage = AmrTestFrames.storageFrame(ft, 1, frame.speech)

                val be = build(codec, storage, octetAligned = false)
                assertArrayEquals(AmrTestFrames.bandwidthEfficient(15, listOf(frame)), payloadOf(be))
                assertEquals((10 + bits[ft] + 7) / 8, be.size - 12)
                val parsedBe = SipAmrRtpPayload.storageFramesFromRtp(codec, be, be.size, false)!!
                assertFalse(parsedBe.octetAligned)
                assertArrayEquals(storage, parsedBe.storageFrames.single().codecFrame)

                val oa = build(codec, storage, octetAligned = true)
                assertArrayEquals(AmrTestFrames.octetAligned(15, listOf(frame)), payloadOf(oa))
                assertEquals(2 + (bits[ft] + 7) / 8, oa.size - 12)
                val parsedOa = SipAmrRtpPayload.storageFramesFromRtp(codec, oa, oa.size, true)!!
                assertTrue(parsedOa.octetAligned)
                assertArrayEquals(storage, parsedOa.storageFrames.single().codecFrame)
            }
        }
    }

    @Test
    fun `octet-aligned AMR-WB packets have the sizes the network sends`() {
        for ((ft, payloadBytes) in listOf(2 to 34, 8 to 62, 9 to 7)) {
            val storage = AmrTestFrames.storageFrame(ft, 1, AmrTestFrames.speech(AmrTestFrames.wbBits[ft], 400L + ft))
            val packet = build(wb, storage, octetAligned = true)
            assertEquals(payloadBytes, packet.size - 12)
            assertEquals(0xf0.toByte(), packet[12])
            assertEquals(((ft shl 3) or 0x04).toByte(), packet[13])
        }
    }

    @Test
    fun `packetizer keeps the RTP header and zeroes octet-aligned padding bits`() {
        // AMR-WB 12.65: 253 speech bits, 3 padding bits in the last octet.
        val storage = AmrTestFrames.storageFrame(2, 1, AmrTestFrames.speech(253, 500))
        storage[storage.size - 1] = (storage[storage.size - 1].toInt() or 0x07).toByte()

        val packet = build(wb, storage, octetAligned = true)
        assertArrayEquals(
            byteArrayOf(0x80.toByte(), (0x80 or 99).toByte(), 0x12, 0x34, 0x00, 0x01, 0x01, 0x40),
            packet.copyOfRange(0, 8),
        )
        assertEquals(0, packet[packet.size - 1].toInt() and 0x07)
    }

    @Test
    fun `NO_DATA packets in both formats`() {
        fun noData(codec: NegotiatedAudioCodec, octetAligned: Boolean): ByteArray =
            payloadOf(
                SipAmrRtpPayload.buildNoDataRtpPacket(
                    audioCodec = codec,
                    payloadType = 98,
                    sequenceNumber = 1,
                    timestamp = 320,
                    octetAligned = octetAligned,
                ),
            )

        assertArrayEquals(byteArrayOf(0xf7.toByte(), 0xc0.toByte()), noData(wb, false))
        assertArrayEquals(byteArrayOf(0x77, 0xc0.toByte()), noData(nb, false))
        assertArrayEquals(byteArrayOf(0xf0.toByte(), 0x7c), noData(wb, true))
        assertArrayEquals(byteArrayOf(0x70, 0x7c), noData(nb, true))

        for (codec in listOf(wb, nb)) {
            for (octetAligned in listOf(false, true)) {
                val packet = AmrTestFrames.rtp(noData(codec, octetAligned))
                val parsed = SipAmrRtpPayload.storageFramesFromRtp(codec, packet, packet.size, octetAligned)!!
                assertEquals(octetAligned, parsed.octetAligned)
                assertEquals(listOf(15), parsed.frameTypes)
            }
        }
    }

    @Test
    fun `uplink follows the format detected on the downlink`() {
        val framing = SipAmrRtpFraming(negotiatedOctetAligned = false)
        val oa = AmrTestFrames.rtp(AmrTestFrames.octetAligned(15, listOf(wbFrame(8, seed = 600))))
        framing.storageFramesFromRtp("test", wb, oa, oa.size)

        val storage = AmrTestFrames.storageFrame(2, 1, AmrTestFrames.speech(253, 601))
        val packet = build(wb, storage, framing.octetAligned)
        assertEquals(34, packet.size - 12)
    }
}
