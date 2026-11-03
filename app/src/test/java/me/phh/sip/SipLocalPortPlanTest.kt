// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SipLocalPortPlanTest {
    @Test
    fun `no local port keeps ephemeral ports`() {
        assertEquals(
            SipLocalPortPlan.EPHEMERAL,
            SipLocalPortPlan.resolve(requestedPort = 0, udpControl = true, secAgree = false),
        )
        assertEquals(SipLocalPortMode.EPHEMERAL, SipLocalPortPlan.EPHEMERAL.mode)
        assertEquals(0, SipLocalPortPlan.EPHEMERAL.port)
    }

    @Test
    fun `UDP control without sec-agree shares one socket on the port`() {
        assertEquals(
            SipLocalPortPlan(SipLocalPortMode.SHARED_UDP, 5060),
            SipLocalPortPlan.resolve(requestedPort = 5060, udpControl = true, secAgree = false),
        )
    }

    @Test
    fun `TCP control without sec-agree puts only the servers on the port`() {
        assertEquals(
            SipLocalPortPlan(SipLocalPortMode.FIXED_SERVERS, 5060),
            SipLocalPortPlan.resolve(requestedPort = 5060, udpControl = false, secAgree = false),
        )
    }

    @Test
    fun `sec-agree and invalid ports ignore the local port`() {
        assertEquals(
            SipLocalPortPlan.EPHEMERAL,
            SipLocalPortPlan.resolve(requestedPort = 5060, udpControl = true, secAgree = true),
        )
        assertEquals(
            SipLocalPortPlan.EPHEMERAL,
            SipLocalPortPlan.resolve(requestedPort = 5060, udpControl = false, secAgree = true),
        )
        assertEquals(
            SipLocalPortPlan.EPHEMERAL,
            SipLocalPortPlan.resolve(requestedPort = 65536, udpControl = true, secAgree = false),
        )
        assertEquals(
            SipLocalPortPlan.EPHEMERAL,
            SipLocalPortPlan.resolve(requestedPort = -1, udpControl = true, secAgree = false),
        )
    }

    @Test
    fun `runtime port values parse 0 to 65535`() {
        assertEquals(0, SipLocalPortPlan.parsePort("0"))
        assertEquals(5060, SipLocalPortPlan.parsePort(" 5060 "))
        assertEquals(65535, SipLocalPortPlan.parsePort("65535"))
        assertNull(SipLocalPortPlan.parsePort(""))
        assertNull(SipLocalPortPlan.parsePort("udp"))
        assertNull(SipLocalPortPlan.parsePort("-1"))
        assertNull(SipLocalPortPlan.parsePort("65536"))
    }

    @Test
    fun `overlay sets the local port and ignores invalid values`() {
        val base = SipCarrierPolicy.defaultFor("450", "005")
        assertEquals(0, base.sipLocalPort)

        val fixed = SipCarrierPolicyOverlay(longs = mapOf("sip_local_port" to 5060L)).applyTo(base)
        assertEquals(5060, fixed.sipLocalPort)

        val invalid = SipCarrierPolicyOverlay(longs = mapOf("sip_local_port" to 70_000L)).applyTo(fixed)
        assertEquals(5060, invalid.sipLocalPort)

        val off = SipCarrierPolicyOverlay(longs = mapOf("sip_local_port" to 0L)).applyTo(fixed)
        assertEquals(0, off.sipLocalPort)
    }
}
