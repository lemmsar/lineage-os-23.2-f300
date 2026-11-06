// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.os.SystemProperties

internal object SipIpsecDebug {
    const val PROP_DEBUG = "persist.sys.phhims.ipsec_debug"

    fun level(): Int = SystemProperties.getInt(PROP_DEBUG, 0)

    fun enabled(): Boolean = level() >= 1

    // Level 2 logs RES, CK and IK in full: registration secrets, for test SIMs only.
    fun fullKeys(): Boolean = level() >= 2

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun keyHint(key: ByteArray?): String =
        if (key == null) {
            "none"
        } else {
            "${key.size} bytes, starts " +
                key.take(2).joinToString(" ") { "%02x".format(it.toInt() and 0xff) }
        }
}
