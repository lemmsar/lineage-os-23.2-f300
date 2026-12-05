// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.net.InetAddress
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SipIsimRecordsTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun text(vararg values: Int) = String(CharArray(values.size) { values[it].toChar() })

    @Test
    fun `EF_PCSCF FQDN, with and without padding`() {
        assertEquals("pcscf.ims.example", SipImsIdentity.decodeIsimPcscf("\u0000pcscf.ims.example"))
        assertEquals("pcscf.ims.example", SipImsIdentity.decodeIsimPcscf("\u0000pcscf.ims.example\u0000\u0000"))
        assertNull(SipImsIdentity.decodeIsimPcscf("\u0000\u0000\u0000"))
        assertNull(SipImsIdentity.decodeIsimPcscf(""))
    }

    @Test
    fun `EF_PCSCF addresses as text or as binary octets`() {
        assertEquals("192.0.2.1", SipImsIdentity.decodeIsimPcscf("\u0001192.0.2.1"))
        assertEquals("192.0.2.1", SipImsIdentity.decodeIsimPcscf("\u0001" + text(192, 0, 2, 1)))
        val v6 = SipImsIdentity.decodeIsimPcscf("\u0002" + text(0x20, 0x01, 0x0d, 0xb8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1))
        assertEquals(InetAddress.getByName("2001:db8::1"), InetAddress.getByName(v6))
        assertEquals("2001:db8::1", SipImsIdentity.decodeIsimPcscf("\u00022001:db8::1"))
    }

    @Test
    fun `EF_PCSCF without a type octet is taken as it is`() {
        assertEquals("pcscf.ims.example", SipImsIdentity.decodeIsimPcscf("pcscf.ims.example\u0000"))
    }

    @Test
    fun `EF_PCSCF address of the wrong length is dropped`() {
        assertNull(SipImsIdentity.decodeIsimPcscf("\u0001" + text(192, 0, 2)))
        assertNull(SipImsIdentity.decodeIsimPcscf("\u0002" + text(192, 0, 2, 1)))
    }

    @Test
    fun `card record TLV value, short and 0x81 long form`() {
        assertArrayEquals("ab".toByteArray(), SipIsimCardReader.tlvValue(bytes(0x80, 2, 'a'.code, 'b'.code, 0xff, 0xff)))
        val long = ByteArray(130) { 'x'.code.toByte() }
        assertArrayEquals(long, SipIsimCardReader.tlvValue(bytes(0x80, 0x81, 130) + long))
    }

    @Test
    fun `card record without a usable TLV is skipped`() {
        assertNull(SipIsimCardReader.tlvValue(bytes(0xff, 0xff, 0xff)))
        assertNull(SipIsimCardReader.tlvValue(bytes(0x80, 0)))
        assertNull(SipIsimCardReader.tlvValue(bytes(0x80, 5, 1, 2)))
        assertNull(SipIsimCardReader.tlvValue(bytes(0x80)))
    }

    @Test
    fun `EF_PCSCF card record decodes like the telephony record`() {
        val record = bytes(0x80, 5, 0x01, 192, 0, 2, 7, 0xff, 0xff)
        val value = SipIsimCardReader.tlvValue(record)!!
        assertEquals("192.0.2.7", SipImsIdentity.decodeIsimPcscf(SipIsimCardReader.pcscfRecordText(value)))
    }

    @Test
    fun `FCP of a transparent EF gives its size`() {
        // 62 len | 82 descriptor (transparent) | 83 file id | 80 size 0x0041
        val info = SipIsimCardReader.parseFcp(bytes(0x62, 0x0c, 0x82, 0x02, 0x41, 0x21, 0x83, 0x02, 0x6f, 0x02, 0x80, 0x02, 0x00, 0x41))!!
        assertEquals(0x41, info.size)
        assertEquals(0, info.recordLength)
        assertEquals(0, info.recordCount)
    }

    @Test
    fun `FCP of a linear fixed EF gives its record length and count`() {
        // 82 descriptor (linear fixed) with record length 0x0040 and 3 records
        val info = SipIsimCardReader.parseFcp(bytes(0x62, 0x0b, 0x82, 0x05, 0x42, 0x21, 0x00, 0x40, 0x03, 0x80, 0x02, 0x00, 0xc0))!!
        assertEquals(0xc0, info.size)
        assertEquals(0x40, info.recordLength)
        assertEquals(3, info.recordCount)
    }

    @Test
    fun `FCP parsing stops at a truncated TLV and rejects other templates`() {
        val info = SipIsimCardReader.parseFcp(bytes(0x62, 0x06, 0x80, 0x02, 0x00, 0x20, 0x82, 0x05, 0x42))!!
        assertEquals(0x20, info.size)
        assertEquals(0, info.recordCount)
        assertNull(SipIsimCardReader.parseFcp(bytes(0x6f, 0x02, 0x80, 0x00)))
        assertNull(SipIsimCardReader.parseFcp(bytes(0x62)))
    }
}
