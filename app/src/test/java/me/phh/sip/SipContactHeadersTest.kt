// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Test

class SipContactHeadersTest {
    private fun contact(expiresSeconds: Int) = SipContactHeaders.registrationContact(
        userPart = "450051234567890",
        localEndpoint = "[2001:db8::2]:5063",
        transport = "udp",
        sipInstance = "<urn:gsma:imei:35000000-000000-0>",
        voiceEnabled = true,
        expiresSeconds = expiresSeconds,
    )

    @Test
    fun `the de-REGISTER contact differs from the binding only by expires=0`() {
        assertEquals(contact(0), SipContactHeaders.withExpires(contact(3600), 0))
    }

    @Test
    fun `the registered expiry leaves the contact as it is`() {
        assertEquals(contact(3600), SipContactHeaders.withExpires(contact(3600), 3600))
        assertEquals("", SipContactHeaders.withExpires("", 0))
    }
}
