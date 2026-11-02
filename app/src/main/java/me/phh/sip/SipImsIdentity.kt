// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.net.InetAddresses
import android.os.SystemProperties
import android.telephony.Rlog
import android.telephony.TelephonyManager
import java.net.InetAddress

/**
 * IMS identities used to register.
 *
 * With a readable ISIM (TS 31.103), the private identity, the home network
 * domain and the public identities come from EF_IMPI, EF_DOMAIN and EF_IMPU,
 * and EF_PCSCF may list P-CSCF names or addresses. Without one they are
 * derived from the IMSI as in TS 23.003 13.3/13.4B: IMSI@ims.mncMNC.mccMCC.
 * 3gppnetwork.org, and the temporary public identity sip:<private identity>.
 *
 * persist.sys.phhims.use_isim=false ignores the ISIM records.
 */
internal data class SipImsIdentity(
    val privateIdentity: String,
    val publicIdentity: String,
    val homeDomain: String,
    val pcscfs: List<String>,
    val fromIsim: Boolean,
) {
    fun logSummary(): String =
        "source=${if (fromIsim) "ISIM" else "IMSI"} domain=$homeDomain " +
            "publicScheme=${publicIdentity.substringBefore(':')} isimPcscfs=$pcscfs"

    companion object {
        const val PROP_USE_ISIM = "persist.sys.phhims.use_isim"

        fun derivedFromImsi(imsi: String?, mcc: String, mnc: String): SipImsIdentity {
            val domain = "ims.mnc$mnc.mcc$mcc.3gppnetwork.org"
            val privateIdentity = "$imsi@$domain"
            return SipImsIdentity(
                privateIdentity = privateIdentity,
                publicIdentity = "sip:$privateIdentity",
                homeDomain = domain,
                pcscfs = emptyList(),
                fromIsim = false,
            )
        }

        fun resolve(
            tag: String,
            telephonyManager: TelephonyManager,
            imsi: String?,
            mcc: String,
            mnc: String,
        ): SipImsIdentity {
            val derived = derivedFromImsi(imsi, mcc, mnc)
            if (!SystemProperties.getBoolean(PROP_USE_ISIM, true)) {
                return derived
            }

            val impi = readIsim(tag, "IMPI") { telephonyManager.isimImpi }
                ?.trim()
                ?.takeIf { it.isValidIdentity() && it.contains('@') }
            val domain = readIsim(tag, "DOMAIN") { telephonyManager.isimDomain }
                ?.trim()
                ?.takeIf { it.isValidIdentity() && !it.contains('@') }
            val impus = readIsim(tag, "IMPU") { telephonyManager.isimImpu?.toList() }
                .orEmpty()
                .mapNotNull { it?.trim() }
                .filter { it.isValidIdentity() }
            val pcscfs = readIsim(tag, "PCSCF") { telephonyManager.isimPcscf?.toList() }
                .orEmpty()
                .mapNotNull { raw ->
                    raw?.let { decodeIsimPcscf(it) }.also { decoded ->
                        if (raw != null && decoded == null) {
                            Rlog.w(tag, "Ignoring undecodable ISIM P-CSCF record ${raw.dumpCodes()}")
                        }
                    }
                }
                .filter { it.isValidIdentity() }

            if (impi == null || domain == null) {
                Rlog.i(
                    tag,
                    "ISIM identity not available (impi=${impi != null} domain=${domain != null} " +
                        "impus=${impus.size}); using IMSI-derived identities",
                )
                return derived.copy(pcscfs = pcscfs)
            }

            val impu = impus.firstOrNull { it.startsWith("sip:", ignoreCase = true) }
                ?: impus.firstOrNull { it.startsWith("tel:", ignoreCase = true) }
                ?: "sip:$impi"
            return SipImsIdentity(
                privateIdentity = impi,
                publicIdentity = impu,
                homeDomain = domain,
                pcscfs = pcscfs,
                fromIsim = true,
            )
        }

        /*
         * An EF_PCSCF record value (TS 31.103 4.2.8) starts with the address type: 0x00 FQDN,
         * 0x01 IPv4, 0x02 IPv6. Telephony hands the value over as a UTF-8 string with that
         * octet still in front, e.g. "\u0000pcscf.example.com". IP addresses may be stored as
         * text or in binary; binary octets of 0x80 and above do not survive the UTF-8
         * decoding, and such a record is dropped.
         */
        internal fun decodeIsimPcscf(raw: String): String? {
            if (raw.isEmpty()) return null
            val type = raw[0].code
            if (type > 0x02) {
                // No address type octet: take the value as it is.
                return raw.trim().trimEnd('\u0000').ifEmpty { null }
            }

            val value = raw.substring(1).trimEnd('\u0000')
            if (type == 0x00) {
                return value.trim().ifEmpty { null }
            }

            val text = value.trim()
            if (text.isNotEmpty() && InetAddresses.isNumericAddress(text)) {
                return text
            }
            val binaryLength = if (type == 0x01) 4 else 16
            if (value.length == binaryLength && value.all { it.code < 0x80 }) {
                return InetAddress.getByAddress(
                    ByteArray(binaryLength) { value[it].code.toByte() },
                ).hostAddress
            }
            return null
        }

        private fun String.dumpCodes(): String =
            map { "%02x".format(it.code) }.joinToString(" ")

        private fun <T> readIsim(tag: String, label: String, read: () -> T?): T? =
            try {
                read()
            } catch (t: Throwable) {
                Rlog.w(tag, "Could not read ISIM $label", t)
                null
            }

        private fun String.isValidIdentity(): Boolean =
            isNotEmpty() && none { it.isWhitespace() || it == '<' || it == '>' || it == '"' }
    }
}
