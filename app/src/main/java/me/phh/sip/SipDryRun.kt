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
 * Bring-up diagnostics without registering.
 *
 * With persist.sys.phhims.dry_run=1 the stack requests the IMS bearer as usual,
 * then logs what it would register with (bearer, identities, P-CSCF candidates,
 * DNS answers of the IMS network, an AKA probe of the USIM and ISIM) and stops
 * before opening any SIP socket. The bearer stays up for inspection.
 */
internal object SipDryRun {
    const val PROP_DRY_RUN = "persist.sys.phhims.dry_run"

    fun enabled(): Boolean = SystemProperties.getBoolean(PROP_DRY_RUN, false)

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

        listOf(
            identity.homeDomain,
            "ims.mnc$mnc.mcc$mcc.pub.3gppnetwork.org",
            "ims.mnc$mnc.mcc$mcc.3gppnetwork.org",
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
        Rlog.w(tag, "Dry run: stopping before SIP; clear $PROP_DRY_RUN and reboot to register")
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
     * (MAC failure, no counter or sequence number changes), so this only shows whether
     * the RIL passes EAP-AKA authentication to that application at all: a null result
     * is explained by the SIM_AUTHENTICATION error in the radio log.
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
