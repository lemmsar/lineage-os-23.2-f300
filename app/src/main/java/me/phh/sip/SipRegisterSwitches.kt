// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.os.SystemProperties

internal object SipRegisterSwitches {
    const val PROP_IPSEC = "persist.sys.phhims.ipsec"
    const val PROP_PCSCF = "persist.sys.phhims.pcscf"

    fun pcscfOverride(): String? =
        SystemProperties.get(PROP_PCSCF, "").trim().takeIf { it.isNotEmpty() }

    fun ipsecOverride(): Boolean? =
        when (SystemProperties.get(PROP_IPSEC, "").trim()) {
            "0" -> false
            "1" -> true
            else -> null
        }
}
