// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SipPcscfPreferenceTest {
    @Test
    fun `override wins over the carrier policy and the network`() {
        val choice = SipPcscfPreference.choose("10.0.0.1", "192.0.2.1", networkGavePcscfs = true)!!

        assertEquals(SipPcscfPreference.Source.OVERRIDE, choice.source)
        assertEquals(InetAddress.getByName("10.0.0.1"), choice.address)
    }

    @Test
    fun `carrier policy address applies only without network P-CSCFs`() {
        val choice = SipPcscfPreference.choose(null, "192.0.2.1", networkGavePcscfs = false)!!

        assertEquals(SipPcscfPreference.Source.CARRIER_POLICY, choice.source)
        assertEquals(InetAddress.getByName("192.0.2.1"), choice.address)
        assertNull(SipPcscfPreference.choose(null, "192.0.2.1", networkGavePcscfs = true))
    }

    @Test
    fun `nothing configured`() {
        assertNull(SipPcscfPreference.choose(null, "", networkGavePcscfs = false))
        assertNull(SipPcscfPreference.choose("", "", networkGavePcscfs = false))
    }

    @Test
    fun `IPv6 override`() {
        val choice = SipPcscfPreference.choose("2001:db8::1", "", networkGavePcscfs = true)!!

        assertEquals(InetAddress.getByName("2001:db8::1"), choice.address)
    }

    @Test
    fun `a name is reported but not resolved`() {
        val choice = SipPcscfPreference.choose("pcscf.example.com", "", networkGavePcscfs = false)!!

        assertEquals("pcscf.example.com", choice.wanted)
        assertNull(choice.address)
    }

    @Test
    fun `numeric addresses`() {
        assertTrue(SipPcscfPreference.isNumericAddress("192.0.2.1"))
        assertTrue(SipPcscfPreference.isNumericAddress("2001:db8::1"))
        assertFalse(SipPcscfPreference.isNumericAddress("256.0.2.1"))
        assertFalse(SipPcscfPreference.isNumericAddress("192.0.2"))
        assertFalse(SipPcscfPreference.isNumericAddress("pcscf.example.com"))
        assertFalse(SipPcscfPreference.isNumericAddress(""))
    }
}
