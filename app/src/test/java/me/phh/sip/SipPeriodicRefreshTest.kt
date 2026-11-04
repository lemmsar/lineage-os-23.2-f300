// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Test

class SipPeriodicRefreshTest {
    @Test
    fun `without sec-agree the registration is refreshed in place`() {
        assertEquals(SipPeriodicRefresh.REFRESH, SipPeriodicRefresh.of(false, false))
        assertEquals(SipPeriodicRefresh.REFRESH, SipPeriodicRefresh.of(false, true))
    }

    @Test
    fun `with sec-agree it registers again on new SAs, after any call`() {
        assertEquals(SipPeriodicRefresh.REREGISTER_ON_NEW_SAS, SipPeriodicRefresh.of(true, false))
        assertEquals(SipPeriodicRefresh.REREGISTER_AFTER_CALL, SipPeriodicRefresh.of(true, true))
    }
}
