// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.net.LinkProperties
import android.net.Network
import android.os.SystemProperties
import android.telephony.Rlog
import android.telephony.TelephonyManager
import android.util.Base64
import java.net.InetAddress

/**
 * Bring-up diagnostics without registering, persist.sys.phhims.dry_run:
 *
 * 1: request the IMS bearer as usual, log what the stack would register with
 *    (bearer, identities, P-CSCF candidates, DNS answers of the IMS network, an
 *    AKA probe of the USIM and ISIM) and stop before opening any SIP socket. The
 *    bearer stays up for inspection.
 * 2: the same, then send the initial (unprotected) REGISTER, run the AKA of the
 *    401 challenge on the USIM and log the outcome, and stop before the
 *    authenticated REGISTER: the network has authenticated nothing, so nothing is
 *    registered.
 */
internal object SipDryRun {
    const val PROP_DRY_RUN = "persist.sys.phhims.dry_run"

    const val LEVEL_BEARER = 1
    const val LEVEL_CHALLENGE = 2

    fun level(): Int = SystemProperties.getInt(PROP_DRY_RUN, 0)

    fun report(
        tag: String,
        telephonyManager: TelephonyManager,
        network: Network,
        lp: LinkProperties,
        identity: SipImsIdentity,
        pcscfCandidates: List<InetAddress>,
        endpoint: ImsNetworkEndpointResolution,
        mcc: String,
        mnc: String,
    ) {
        Rlog.w(
            tag,
            "Dry run: IMS bearer network=$network interface=${lp.interfaceName} " +
                "addresses=${lp.linkAddresses} dns=${lp.dnsServers} mtu=${lp.mtu}",
        )
        Rlog.w(tag, "Dry run: identity ${identity.logSummary()}")
        Rlog.w(tag, "Dry run: P-CSCF candidates=$pcscfCandidates endpoint=${describe(endpoint)}")

        (
            listOf(
                identity.homeDomain,
                "ims.mnc$mnc.mcc$mcc.pub.3gppnetwork.org",
                "ims.mnc$mnc.mcc$mcc.3gppnetwork.org",
            ) + identity.pcscfs
        ).distinct().forEach { name ->
            val answer = try {
                network.getAllByName(name).joinToString { it.hostAddress ?: "?" }
            } catch (t: Throwable) {
                t.javaClass.simpleName
            }
            Rlog.w(tag, "Dry run: DNS on the IMS network $name -> $answer")
        }

        akaProbe(tag, telephonyManager, TelephonyManager.APPTYPE_USIM, "USIM")
        akaProbe(tag, telephonyManager, TelephonyManager.APPTYPE_ISIM, "ISIM")
        if (level() < LEVEL_CHALLENGE) {
            Rlog.w(tag, "Dry run: stopping before SIP; clear $PROP_DRY_RUN and reboot to register")
        }
    }

    fun reportChallenge(
        tag: String,
        telephonyManager: TelephonyManager,
        challengeResponse: SipResponse,
        challenge: SipRegisterChallenge,
    ) {
        Rlog.w(
            tag,
            "Dry run: ${challengeResponse.statusCode} to the initial REGISTER: " +
                "realm=${challenge.realm} qop=${challenge.qop} " +
                "security-server=${challengeResponse.headers["security-server"]}",
        )
        val outcome = try {
            when (val result = sipAkaChallengeForRegistration(telephonyManager, challenge.nonceB64)) {
                is SipAkaChallengeResult.Success ->
                    "success: RES ${result.akaResult.res.size} bytes, CK ${result.akaResult.ck.size}, " +
                        "IK ${result.akaResult.ik.size}"
                is SipAkaChallengeResult.SynchronizationFailure ->
                    "synchronization failure, AUTS ${result.auts.size} bytes: the card verified the " +
                        "challenge, its sequence number is ahead of the network's (resynchronized " +
                        "by the first real registration)"
            }
        } catch (t: Throwable) {
            "failed: ${t.message}"
        }
        Rlog.w(tag, "Dry run: USIM AKA with the network challenge: $outcome")
        Rlog.w(
            tag,
            "Dry run: stopping before the authenticated REGISTER, nothing is registered; " +
                "clear $PROP_DRY_RUN and reboot to register",
        )
    }

    private fun describe(endpoint: ImsNetworkEndpointResolution): String =
        when (endpoint) {
            is ImsNetworkEndpointResolution.Success ->
                "pcscf=${endpoint.pcscfAddr.hostAddress} local=${endpoint.localAddr.hostAddress}"
            ImsNetworkEndpointResolution.WaitingForPcscf -> "no P-CSCF"
            ImsNetworkEndpointResolution.NoLocalAddress -> "no local address"
        }

    /*
     * AUTHENTICATE with an all-zero RAND and AUTN. The application rejects the AUTN
     * (MAC failure, no counter or sequence number changes), so the result is null in
     * any case; what tells whether the RIL passes the request to the card is the radio
     * log. The F300 qcril answers a request it rejects itself without a payload
     * (rild logs "Invalid response: NULL" within a few ms); one the card rejected comes
     * back after the card round trip as GENERIC_FAILURE with SW 00 00, as qcril drops
     * the status words of a failed QMI authentication. LEVEL_CHALLENGE gives the
     * real answer.
     */
    private fun akaProbe(tag: String, telephonyManager: TelephonyManager, appType: Int, label: String) {
        val challenge = byteArrayOf(16) + ByteArray(16) + byteArrayOf(16) + ByteArray(16)
        val result = try {
            telephonyManager.getIccAuthentication(
                appType,
                TelephonyManager.AUTHTYPE_EAP_AKA,
                Base64.encodeToString(challenge, Base64.NO_WRAP),
            )?.let { responseB64 ->
                val response = Base64.decode(responseB64, Base64.DEFAULT)
                "${response.size} bytes, tag=0x" +
                    (response.firstOrNull()?.toInt()?.and(0xff)?.toString(16) ?: "none")
            } ?: "null (see SIM_AUTHENTICATION in the radio log)"
        } catch (t: Throwable) {
            "${t.javaClass.simpleName}: ${t.message}"
        }
        Rlog.w(tag, "Dry run: $label AKA probe with a zero challenge: $result")
    }
}
