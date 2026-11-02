// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.content.Context
import android.net.InetAddresses
import android.os.SystemClock
import android.os.SystemProperties
import android.telephony.Rlog
import android.telephony.TelephonyManager
import android.util.Base64
import java.net.InetAddress
import java.security.MessageDigest

internal enum class SipImsIdentitySource {
    // ISIM records loaded by telephony.
    ISIM,
    // ISIM files read by this app through a logical channel.
    ISIM_CARD,
    // Last ISIM identity read for this subscriber.
    ISIM_CACHE,
    // Derived from the IMSI.
    IMSI,
}

/**
 * IMS identities used to register.
 *
 * With a readable ISIM (TS 31.103), the private identity, the home network
 * domain and the public identities come from EF_IMPI, EF_DOMAIN and EF_IMPU,
 * and EF_PCSCF may list P-CSCF names or addresses. Without one they are
 * derived from the IMSI as in TS 23.003 13.3/13.4B: IMSI@ims.mncMNC.mccMCC.
 * 3gppnetwork.org, and the temporary public identity sip:<private identity>.
 *
 * Sources, in order: the ISIM records of telephony (after waking the ISIM
 * application if telephony left it DETECTED, see wakeIsim); the ISIM files read
 * directly (SipIsimCardReader), when telephony has not loaded them; the last
 * ISIM identity seen for this subscriber (device-protected app storage, keyed
 * by a hash of the IMSI); the IMSI. persist.sys.phhims.use_isim=false skips the
 * three ISIM sources.
 */
internal data class SipImsIdentity(
    val privateIdentity: String,
    val publicIdentity: String,
    val homeDomain: String,
    val pcscfs: List<String>,
    val source: SipImsIdentitySource,
) {
    val fromIsim: Boolean get() = source != SipImsIdentitySource.IMSI

    fun logSummary(): String =
        "source=$source domain=$homeDomain " +
            "publicScheme=${publicIdentity.substringBefore(':')} isimPcscfs=$pcscfs"

    companion object {
        const val PROP_USE_ISIM = "persist.sys.phhims.use_isim"
        private const val CACHE_NAME = "isim_identity"
        private const val ISIM_WAKE_INTERVAL_MS = 5 * 60_000L
        private const val ISIM_RECORDS_WAIT_MS = 15_000L
        private const val ISIM_RECORDS_POLL_MS = 500L

        @Volatile private var lastIsimWakeElapsedMs = 0L

        fun derivedFromImsi(imsi: String?, mcc: String, mnc: String): SipImsIdentity {
            val domain = "ims.mnc$mnc.mcc$mcc.3gppnetwork.org"
            val privateIdentity = "$imsi@$domain"
            return SipImsIdentity(
                privateIdentity = privateIdentity,
                publicIdentity = "sip:$privateIdentity",
                homeDomain = domain,
                pcscfs = emptyList(),
                source = SipImsIdentitySource.IMSI,
            )
        }

        /*
         * readCard: allow the blocking steps (waking the ISIM and waiting up to 15 s for
         * its records, the logical channel read); only from a worker thread (connect), not
         * from the main thread.
         */
        fun resolve(
            tag: String,
            context: Context,
            telephonyManager: TelephonyManager,
            imsi: String?,
            mcc: String,
            mnc: String,
            readCard: Boolean,
        ): SipImsIdentity {
            val derived = derivedFromImsi(imsi, mcc, mnc)
            if (!SystemProperties.getBoolean(PROP_USE_ISIM, true)) {
                return derived
            }

            val impi = readIsim(tag, "IMPI") { telephonyManager.isimImpi }
            val domain = readIsim(tag, "DOMAIN") { telephonyManager.isimDomain }
            val impus = readIsim(tag, "IMPU") { telephonyManager.isimImpu?.toList() }.orEmpty()
            val rawPcscfs = readIsim(tag, "PCSCF") { telephonyManager.isimPcscf?.toList() }.orEmpty()
            fromRecords(tag, impi, domain, impus, rawPcscfs, SipImsIdentitySource.ISIM)?.let {
                return withCachedPcscfs(tag, context, imsi, it).also { saveToCache(tag, context, imsi, it) }
            }
            Rlog.i(
                tag,
                "ISIM records not loaded by telephony (impi=${impi != null} " +
                    "domain=${domain != null} impus=${impus.size})",
            )

            if (readCard && wakeIsim(tag, telephonyManager)) {
                waitForIsimRecords(tag, telephonyManager)?.let {
                    return withCachedPcscfs(tag, context, imsi, it).also { saveToCache(tag, context, imsi, it) }
                }
            }

            if (readCard) {
                SipIsimCardReader.read(tag, telephonyManager)?.let { records ->
                    fromRecords(
                        tag,
                        records.impi,
                        records.domain,
                        records.impus,
                        records.pcscfs,
                        SipImsIdentitySource.ISIM_CARD,
                    )
                }?.let {
                    return withCachedPcscfs(tag, context, imsi, it).also { saveToCache(tag, context, imsi, it) }
                }
            }

            loadFromCache(tag, context, imsi)?.let { return it }

            val telephonyPcscfs = decodePcscfs(tag, rawPcscfs)
            Rlog.i(tag, "No ISIM identity available; using IMSI-derived identities")
            return derived.copy(pcscfs = telephonyPcscfs)
        }

        /*
         * Telephony loads the ISIM records only once the ISIM application is READY in the card
         * status. The F300 qcril leaves the ISIM in DETECTED until something opens a session on
         * it; an ISIM AUTHENTICATE does (the qcril opens a non-provisioning session for it), the
         * application turns READY and telephony loads IsimUiccRecords. Send one, with an all-zero
         * RAND/AUTN that the card rejects (MAC failure, its sequence number does not change), at
         * most every five minutes. Returns whether one was sent now (then wait for the records).
         */
        private fun wakeIsim(tag: String, telephonyManager: TelephonyManager): Boolean {
            val hasIsim = try {
                telephonyManager.isApplicationOnUicc(TelephonyManager.APPTYPE_ISIM)
            } catch (t: Throwable) {
                Rlog.w(tag, "Could not check for an ISIM application", t)
                false
            }
            if (!hasIsim) {
                Rlog.i(tag, "No ISIM application on the UICC")
                return false
            }

            val now = SystemClock.elapsedRealtime()
            val last = lastIsimWakeElapsedMs
            if (last != 0L && now - last < ISIM_WAKE_INTERVAL_MS) {
                Rlog.i(tag, "ISIM wake-up sent ${(now - last) / 1000} s ago; not sending another")
                return false
            }
            lastIsimWakeElapsedMs = now

            val challenge = byteArrayOf(16) + ByteArray(16) + byteArrayOf(16) + ByteArray(16)
            val result = try {
                telephonyManager.getIccAuthentication(
                    TelephonyManager.APPTYPE_ISIM,
                    TelephonyManager.AUTHTYPE_EAP_AKA,
                    Base64.encodeToString(challenge, Base64.NO_WRAP),
                )
            } catch (t: Throwable) {
                Rlog.w(tag, "ISIM wake-up AUTHENTICATE failed", t)
                null
            }
            Rlog.i(
                tag,
                "Sent an ISIM AUTHENTICATE to wake the ISIM application " +
                    "(result=${if (result == null) "error, as expected" else "data"})",
            )
            return true
        }

        /*
         * Telephony reads EF_PCSCF after IMPI/DOMAIN/IMPU, so right after the wake-up the
         * identity can be there without the P-CSCFs: keep polling for them until the deadline,
         * then go on with the identity alone (the caller fills the P-CSCFs from the cache).
         */
        private fun waitForIsimRecords(tag: String, telephonyManager: TelephonyManager): SipImsIdentity? {
            val deadline = SystemClock.elapsedRealtime() + ISIM_RECORDS_WAIT_MS
            var withoutPcscfs: SipImsIdentity? = null
            while (true) {
                val impi = readIsim(tag, "IMPI") { telephonyManager.isimImpi }
                val domain = readIsim(tag, "DOMAIN") { telephonyManager.isimDomain }
                if (impi != null && domain != null) {
                    val impus = readIsim(tag, "IMPU") { telephonyManager.isimImpu?.toList() }.orEmpty()
                    val rawPcscfs = readIsim(tag, "PCSCF") { telephonyManager.isimPcscf?.toList() }
                        .orEmpty()
                    fromRecords(tag, impi, domain, impus, rawPcscfs, SipImsIdentitySource.ISIM)?.let {
                        if (it.pcscfs.isNotEmpty()) {
                            Rlog.i(tag, "ISIM records loaded by telephony after the wake-up")
                            return it
                        }
                        withoutPcscfs = it
                    }
                }
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining <= 0) {
                    withoutPcscfs?.let {
                        Rlog.w(tag, "ISIM identity loaded after the wake-up, but no P-CSCF record yet")
                        return it
                    }
                    Rlog.w(tag, "ISIM records still not loaded ${ISIM_RECORDS_WAIT_MS / 1000} s after the wake-up")
                    return null
                }
                SystemClock.sleep(minOf(ISIM_RECORDS_POLL_MS, remaining))
            }
        }

        private fun fromRecords(
            tag: String,
            rawImpi: String?,
            rawDomain: String?,
            rawImpus: List<String?>,
            rawPcscfs: List<String?>,
            source: SipImsIdentitySource,
        ): SipImsIdentity? {
            val impi = rawImpi?.trim()?.takeIf { it.isValidIdentity() && it.contains('@') }
            val domain = rawDomain?.trim()?.takeIf { it.isValidIdentity() && !it.contains('@') }
            if (impi == null || domain == null) return null

            val impus = rawImpus.mapNotNull { it?.trim() }.filter { it.isValidIdentity() }
            val impu = impus.firstOrNull { it.startsWith("sip:", ignoreCase = true) }
                ?: impus.firstOrNull { it.startsWith("tel:", ignoreCase = true) }
                ?: "sip:$impi"
            return SipImsIdentity(
                privateIdentity = impi,
                publicIdentity = impu,
                homeDomain = domain,
                pcscfs = decodePcscfs(tag, rawPcscfs),
                source = source,
            )
        }

        private fun decodePcscfs(tag: String, rawPcscfs: List<String?>): List<String> =
            rawPcscfs.mapNotNull { raw ->
                raw?.let { decodeIsimPcscf(it) }.also { decoded ->
                    if (raw != null && decoded == null) {
                        Rlog.w(tag, "Ignoring undecodable ISIM P-CSCF record ${raw.dumpCodes()}")
                    }
                }
            }.filter { it.isValidIdentity() }

        private fun cacheKey(imsi: String?): String? {
            val subscriber = imsi?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return MessageDigest.getInstance("SHA-256")
                .digest(subscriber.toByteArray())
                .take(8)
                .joinToString("") { "%02x".format(it) }
        }

        /*
         * An identity read before telephony loaded EF_PCSCF has no P-CSCFs: take the ones cached
         * for the same IMPI, so that neither this connect nor the cache loses them.
         */
        private fun withCachedPcscfs(
            tag: String,
            context: Context,
            imsi: String?,
            identity: SipImsIdentity,
        ): SipImsIdentity {
            if (identity.pcscfs.isNotEmpty()) return identity
            val cached = loadFromCache(tag, context, imsi) ?: return identity
            if (cached.privateIdentity != identity.privateIdentity || cached.pcscfs.isEmpty()) {
                return identity
            }
            Rlog.i(tag, "No ISIM P-CSCF record loaded yet; using the ${cached.pcscfs.size} cached")
            return identity.copy(pcscfs = cached.pcscfs)
        }

        private fun saveToCache(tag: String, context: Context, imsi: String?, identity: SipImsIdentity) {
            val key = cacheKey(imsi) ?: return
            try {
                context.createDeviceProtectedStorageContext()
                    .getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString("$key.impi", identity.privateIdentity)
                    .putString("$key.impu", identity.publicIdentity)
                    .putString("$key.domain", identity.homeDomain)
                    .putString("$key.pcscfs", identity.pcscfs.joinToString("\n"))
                    .putLong("$key.saved", System.currentTimeMillis())
                    .apply()
            } catch (t: Throwable) {
                Rlog.w(tag, "Could not cache the ISIM identity", t)
            }
        }

        private fun loadFromCache(tag: String, context: Context, imsi: String?): SipImsIdentity? {
            val key = cacheKey(imsi) ?: return null
            return try {
                val prefs = context.createDeviceProtectedStorageContext()
                    .getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
                val impi = prefs.getString("$key.impi", null) ?: return null
                val impu = prefs.getString("$key.impu", null) ?: return null
                val domain = prefs.getString("$key.domain", null) ?: return null
                val pcscfs = prefs.getString("$key.pcscfs", null).orEmpty()
                    .split('\n')
                    .filter { it.isNotBlank() }
                Rlog.i(
                    tag,
                    "Using the ISIM identity cached for this subscriber at " +
                        "${prefs.getLong("$key.saved", 0L)} (epoch ms)",
                )
                SipImsIdentity(
                    privateIdentity = impi,
                    publicIdentity = impu,
                    homeDomain = domain,
                    pcscfs = pcscfs,
                    source = SipImsIdentitySource.ISIM_CACHE,
                )
            } catch (t: Throwable) {
                Rlog.w(tag, "Could not read the cached ISIM identity", t)
                null
            }
        }

        /*
         * An EF_PCSCF record value (TS 31.103 4.2.8) starts with the address type: 0x00 FQDN,
         * 0x01 IPv4, 0x02 IPv6. Telephony hands the value over as a UTF-8 string with that
         * octet still in front, e.g. "\u0000pcscf.example.com"; SipIsimCardReader keeps one
         * character per octet. IP addresses may be stored as text or in binary; binary
         * octets that the UTF-8 decoding of telephony replaced are lost, and such a record is
         * dropped.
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
            if (value.length == binaryLength && value.all { it.code <= 0xff }) {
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
