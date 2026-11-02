// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.os.SystemProperties

/**
 * IPsec bring-up switches, persist.sys.phhims.*:
 *
 * sec_client_algs   comma list replacing the integrity algorithms of the Security-Client
 *                   offer, e.g. "hmac-md5-96" or "hmac-sha-1-96,hmac-md5-96"
 * sec_client_ealgs  comma list replacing the encryption algorithms, e.g. "null" to ask the
 *                   P-CSCF for integrity protection only
 * ipsec_debug       1: log the four security associations, the layout of the AKA response
 *                   (tag and length bytes) and, for each key, its length and first two
 *                   bytes; 2 (development only): also RES, CK and IK in full, to check an
 *                   ESP capture offline. The keys only protect the registration they come
 *                   from, but they are secrets of that registration: do not use 2 on a
 *                   line that is not a test line, and do not share such logs.
 *
 * Read at every REGISTER, so a change applies to the next registration attempt.
 */
internal object SipIpsecDebug {
    const val PROP_ALGS = "persist.sys.phhims.sec_client_algs"
    const val PROP_EALGS = "persist.sys.phhims.sec_client_ealgs"
    const val PROP_DEBUG = "persist.sys.phhims.ipsec_debug"

    fun algsOverride(): List<String>? = list(PROP_ALGS)

    fun ealgsOverride(): List<String>? = list(PROP_EALGS)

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

    private fun list(prop: String): List<String>? =
        SystemProperties.get(prop, "")
            .split(',')
            .map(String::trim)
            .filter(String::isNotEmpty)
            .ifEmpty { null }
}
