// SPDX-License-Identifier: GPL-2.0
package me.phh.ims

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhhImsMasterSwitchTest {
    @Test
    fun `IMS is on unless the switch property turns it off`() {
        assertTrue(PhhImsMasterSwitch.isEnabled { _, default -> default })
    }

    @Test
    fun `the switch property turns IMS off`() {
        assertFalse(PhhImsMasterSwitch.isEnabled { _, _ -> false })
    }

    @Test
    fun `the switch reads its persistent property`() {
        var key = ""
        PhhImsMasterSwitch.isEnabled { k, default -> key = k; default }
        assertEquals("persist.sys.phhims.enabled", key)
    }
}
