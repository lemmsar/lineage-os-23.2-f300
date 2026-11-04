// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.os.SystemProperties

/**
 * Registration overrides for tests, read at every connect:
 * persist.sys.phhims.ipsec 0 or 1 replaces the carrier policy's sec-agree setting;
 * persist.sys.phhims.pcscf (a numeric address) replaces the P-CSCF selection.
 */
internal object SipRegisterSwitches {
    const val PROP_IPSEC = "persist.sys.phhims.ipsec"
    const val PROP_PCSCF = "persist.sys.phhims.pcscf"

    fun pcscfOverride(): String? =
        SystemProperties.get(PROP_PCSCF, "").trim().takeIf { it.isNotEmpty() }

    // A literal address, so that InetAddress.getByName() does no DNS lookup.
    fun isNumericAddress(value: String): Boolean =
        Regex("^[0-9]{1,3}(\\.[0-9]{1,3}){3}$").matches(value) ||
            (value.contains(':') && Regex("^[0-9a-fA-F:.]+$").matches(value))

    fun ipsecOverride(): Boolean? =
        when (SystemProperties.get(PROP_IPSEC, "").trim()) {
            "0" -> false
            "1" -> true
            else -> null
        }
}
