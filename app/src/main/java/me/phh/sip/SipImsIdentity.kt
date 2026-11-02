// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.os.SystemProperties
import android.telephony.Rlog
import android.telephony.TelephonyManager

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
                .mapNotNull { it?.trim() }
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
