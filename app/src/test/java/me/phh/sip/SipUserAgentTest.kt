// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Test

class SipUserAgentTest {
    private val values = mapOf(
        "MANUFACTURER" to "LGE",
        "MODEL" to "LG-F300L",
        "AV" to "16",
        "BUILD" to "BP4A.251205.006",
        "TYPE" to "Android_Phone",
        "OPERATOR" to "SKTelecom",
    )

    @Test
    fun `every known token is filled in`() {
        assertEquals(
            "TTA-VoLTE/3.0 LG-F300L/BP4A.251205.006 Device_Type/Android_Phone LGE Android/16 SKTelecom",
            SipUserAgent.expand(
                "TTA-VoLTE/3.0 #MODEL#/#BUILD# Device_Type/#TYPE# #MANUFACTURER# Android/#AV# #OPERATOR#",
                values,
            ),
        )
    }

    @Test
    fun `unknown tokens and stray hashes stay as they are`() {
        assertEquals("#VERSION# LG-F300L #model# a#b", SipUserAgent.expand("#VERSION# #MODEL# #model# a#b", values))
    }

    @Test
    fun `a token may repeat or expand to nothing`() {
        assertEquals("LG-F300L-LG-F300L", SipUserAgent.expand("#MODEL#-#MODEL#", values))
        assertEquals("X  Y", SipUserAgent.expand("X #OPERATOR# Y", values + ("OPERATOR" to "")))
    }

    @Test
    fun `a template without tokens is unchanged`() {
        assertEquals(SipUserAgent.FALLBACK, SipUserAgent.expand(SipUserAgent.FALLBACK, values))
    }
}
