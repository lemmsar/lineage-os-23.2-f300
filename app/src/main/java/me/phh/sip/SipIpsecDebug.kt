// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.os.SystemProperties

/**
 * persist.sys.phhims.ipsec_debug: 1 logs the security associations, the AKA response layout,
 * key lengths and REGISTER headers; 2 also logs RES, CK and IK in full. The keys are secrets of
 * the registration: use 2 on test SIMs only.
 */
internal object SipIpsecDebug {
    const val PROP_DEBUG = "persist.sys.phhims.ipsec_debug"

    fun level(): Int = SystemProperties.getInt(PROP_DEBUG, 0)

    fun enabled(): Boolean = level() >= 1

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
