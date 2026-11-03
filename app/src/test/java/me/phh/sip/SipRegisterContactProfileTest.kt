// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SipRegisterContactProfileTest {
    private val sipInstance = "<urn:gsma:imei:12345678-123456-0>"

    private fun contactFor(
        profile: SipRegisterContactProfile,
        localEndpoint: String = "192.0.2.1:5060",
        voiceEnabled: Boolean = true,
    ) = SipContactHeaders.registrationContactFor(
        profile = profile,
        userPart = "user",
        localEndpoint = localEndpoint,
        transport = "udp",
        sipInstance = sipInstance,
        voiceEnabled = voiceEnabled,
        smsIpEnabled = true,
        expiresSeconds = 600,
    )

    private fun register(contact: String, sendExpiresHeader: Boolean): SipRequest =
        SipRegisterRequestBuilder.build(
            realm = "ims.example.test",
            registerHeaders = """
                From: <sip:user@ims.example.test>;tag=abc
                To: <sip:user@ims.example.test>
                Call-ID: call-id-1
                """.toSipHeadersMap(),
            registerCounter = 2,
            contact = contact,
            akaDigest = "",
            ipsecSettings = null,
            clientPort = 5060,
            serverPort = 5060,
            supportGruu = false,
            supportSecurityAgreement = false,
            registrationExpiresSeconds = 600,
            sendExpiresHeader = sendExpiresHeader,
        )

    @Test
    fun `stock SKT Contact has the stock shape`() {
        assertEquals(
            "<sip:user@192.0.2.1:5060>;audio;video;" +
                "+g.3gpp.icsi-ref=\"urn%3Aurn-7%3A3gpp-service.ims.icsi.mmtel\";v_cc;expires=600",
            contactFor(SipRegisterContactProfile.SKT_STOCK),
        )
        assertEquals(
            "<sip:user@[2001:db8::1]:5060>;audio;video;" +
                "+g.3gpp.icsi-ref=\"urn%3Aurn-7%3A3gpp-service.ims.icsi.mmtel\";v_cc;expires=600",
            contactFor(SipRegisterContactProfile.SKT_STOCK, localEndpoint = "[2001:db8::1]:5060"),
        )
    }

    @Test
    fun `stock SKT Contact leaves out instance SMS tag and transport`() {
        val contact = contactFor(SipRegisterContactProfile.SKT_STOCK)

        assertFalse(contact.contains("+sip.instance"))
        assertFalse(contact.contains("smsip"))
        assertFalse(contact.contains("transport="))
        assertFalse(contact.contains("reg-id"))
    }

    @Test
    fun `default profile keeps the current Contact`() {
        assertEquals(
            SipContactHeaders.registrationContact(
                userPart = "user",
                localEndpoint = "192.0.2.1:5060",
                transport = "udp",
                sipInstance = sipInstance,
                voiceEnabled = true,
                smsIpEnabled = true,
                expiresSeconds = 600,
            ),
            contactFor(SipRegisterContactProfile.DEFAULT),
        )
    }

    @Test
    fun `stock SKT profile without voice falls back to the default Contact`() {
        assertEquals(
            contactFor(SipRegisterContactProfile.DEFAULT, voiceEnabled = false),
            contactFor(SipRegisterContactProfile.SKT_STOCK, voiceEnabled = false),
        )
    }

    @Test
    fun `profile values parse case and blank insensitive`() {
        assertEquals(SipRegisterContactProfile.DEFAULT, SipRegisterContactProfile.fromValue(""))
        assertEquals(SipRegisterContactProfile.DEFAULT, SipRegisterContactProfile.fromValue("Default"))
        assertEquals(SipRegisterContactProfile.SKT_STOCK, SipRegisterContactProfile.fromValue(" skt_stock "))
        assertEquals(SipRegisterContactProfile.SKT_STOCK, SipRegisterContactProfile.fromValue("SKT_STOCK"))
        assertNull(SipRegisterContactProfile.fromValue("stock"))
        assertTrue(SipRegisterContactProfile.DEFAULT.sendsExpiresHeader)
        assertFalse(SipRegisterContactProfile.SKT_STOCK.sendsExpiresHeader)
    }

    @Test
    fun `overlay selects the register Contact profile`() {
        val base = SipCarrierPolicy.defaultFor("450", "005")
        assertEquals(SipRegisterContactProfile.DEFAULT, base.registerContactProfile)

        val stock = SipCarrierPolicyOverlay(
            strings = mapOf("register_contact_profile" to "skt_stock"),
        ).applyTo(base)
        assertEquals(SipRegisterContactProfile.SKT_STOCK, stock.registerContactProfile)

        val unknown = SipCarrierPolicyOverlay(
            strings = mapOf("register_contact_profile" to "bogus"),
        ).applyTo(stock)
        assertEquals(SipRegisterContactProfile.SKT_STOCK, unknown.registerContactProfile)

        val empty = SipCarrierPolicyOverlay(
            strings = mapOf("register_contact_profile" to ""),
        ).applyTo(stock)
        assertEquals(SipRegisterContactProfile.DEFAULT, empty.registerContactProfile)
    }

    @Test
    fun `stock SKT REGISTER has no Expires header`() {
        val contact = contactFor(SipRegisterContactProfile.SKT_STOCK)
        val request = register(contact, sendExpiresHeader = false)
        val text = request.toByteArray().toString(Charsets.US_ASCII)

        assertNull(request.headers["expires"])
        assertEquals(listOf(contact), request.headers["contact"])
        assertTrue(text.contains("\r\nContact: $contact\r\n"))
        assertFalse(text.contains("Expires:"))
        assertEquals(listOf("path"), request.headers["supported"])
    }

    @Test
    fun `default REGISTER keeps the Expires header`() {
        val request = register(contactFor(SipRegisterContactProfile.DEFAULT), sendExpiresHeader = true)

        assertEquals(listOf("600"), request.headers["expires"])
    }
}
