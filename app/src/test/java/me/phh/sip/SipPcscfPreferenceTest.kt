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
        val choice = SipPcscfPreference.choose(
            override = "10.0.0.1",
            policyAddress = "192.0.2.1",
            networkGavePcscfs = true,
        )!!

        assertEquals(SipPcscfPreference.Source.OVERRIDE, choice.source)
        assertEquals(InetAddress.getByName("10.0.0.1"), choice.address)
    }

    @Test
    fun `carrier policy address applies only without network P-CSCFs`() {
        val choice = SipPcscfPreference.choose(
            override = null,
            policyAddress = "192.0.2.1",
            networkGavePcscfs = false,
        )!!

        assertEquals(SipPcscfPreference.Source.CARRIER_POLICY, choice.source)
        assertEquals(InetAddress.getByName("192.0.2.1"), choice.address)
        assertNull(SipPcscfPreference.choose(override = null, policyAddress = "192.0.2.1", networkGavePcscfs = true))
    }

    @Test
    fun `nothing configured gives no choice`() {
        assertNull(SipPcscfPreference.choose(override = null, policyAddress = "", networkGavePcscfs = false))
        assertNull(SipPcscfPreference.choose(override = "", policyAddress = "", networkGavePcscfs = false))
    }

    @Test
    fun `an IPv6 override gives its address`() {
        val choice = SipPcscfPreference.choose(override = "2001:db8::1", policyAddress = "", networkGavePcscfs = true)!!

        assertEquals(InetAddress.getByName("2001:db8::1"), choice.address)
    }

    @Test
    fun `a name is reported but not resolved`() {
        val choice = SipPcscfPreference.choose(
            override = "pcscf.example.com",
            policyAddress = "",
            networkGavePcscfs = false,
        )!!

        assertEquals("pcscf.example.com", choice.wanted)
        assertNull(choice.address)
    }

    @Test
    fun `only literal IPv4 and IPv6 addresses are numeric`() {
        assertTrue(SipPcscfPreference.isNumericAddress("192.0.2.1"))
        assertTrue(SipPcscfPreference.isNumericAddress("2001:db8::1"))
        assertFalse(SipPcscfPreference.isNumericAddress("256.0.2.1"))
        assertFalse(SipPcscfPreference.isNumericAddress("192.0.2"))
        assertFalse(SipPcscfPreference.isNumericAddress("pcscf.example.com"))
        assertFalse(SipPcscfPreference.isNumericAddress(""))
    }
}
