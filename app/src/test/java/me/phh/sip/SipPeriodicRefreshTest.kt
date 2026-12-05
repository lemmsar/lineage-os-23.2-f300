// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Test

class SipPeriodicRefreshTest {
    @Test
    fun `without a registration it connects again`() {
        assertEquals(
            SipPeriodicRefresh.RECONNECT,
            SipPeriodicRefresh.of(registered = false, secAgree = false, callInProgress = false),
        )
        assertEquals(
            SipPeriodicRefresh.RECONNECT,
            SipPeriodicRefresh.of(registered = false, secAgree = true, callInProgress = true),
        )
    }

    @Test
    fun `without sec-agree the registration is refreshed in place`() {
        assertEquals(
            SipPeriodicRefresh.REFRESH,
            SipPeriodicRefresh.of(registered = true, secAgree = false, callInProgress = false),
        )
        assertEquals(
            SipPeriodicRefresh.REFRESH,
            SipPeriodicRefresh.of(registered = true, secAgree = false, callInProgress = true),
        )
    }

    @Test
    fun `with sec-agree it registers again on new SAs, after any call`() {
        assertEquals(
            SipPeriodicRefresh.REREGISTER_ON_NEW_SAS,
            SipPeriodicRefresh.of(registered = true, secAgree = true, callInProgress = false),
        )
        assertEquals(
            SipPeriodicRefresh.REREGISTER_AFTER_CALL,
            SipPeriodicRefresh.of(registered = true, secAgree = true, callInProgress = true),
        )
    }
}
