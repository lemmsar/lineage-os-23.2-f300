// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemProperties
import android.telephony.Rlog
import android.telephony.TelephonyManager
import android.telephony.ims.stub.ImsRegistrationImplBase.REGISTRATION_TECH_IWLAN
import android.telephony.ims.stub.ImsRegistrationImplBase.REGISTRATION_TECH_LTE
import java.io.File
import java.net.Inet6Address
import java.net.InetAddress

internal sealed class ImsNetworkEndpointResolution {
    data class Success(
        val pcscfAddr: InetAddress,
        val localAddr: InetAddress,
    ) : ImsNetworkEndpointResolution()

    object WaitingForPcscf : ImsNetworkEndpointResolution()
    object NoLocalAddress : ImsNetworkEndpointResolution()
}

internal object ImsNetworkState {
    const val PROP_PCSCF_FALLBACK = "persist.ims.pcscf_fallback"
    private const val CACHE_FILE_PATH = "/data/system/ims_cached_pcscf.txt"

    fun registrationTechName(tech: Int): String =
        when (tech) {
            REGISTRATION_TECH_IWLAN -> "IWLAN"
            REGISTRATION_TECH_LTE -> "LTE"
            else -> "unknown($tech)"
        }

    fun detectRegistrationTech(
        connectivityManager: ConnectivityManager,
        network: Network?,
        lp: LinkProperties,
    ): Int {
        val iface = lp.interfaceName ?: ""
        if (iface.startsWith("ipsec", ignoreCase = true)) {
            return REGISTRATION_TECH_IWLAN
        }

        val caps = if (network != null) {
            try {
                connectivityManager.getNetworkCapabilities(network)
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }

        return if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
            REGISTRATION_TECH_IWLAN
        } else {
            REGISTRATION_TECH_LTE
        }
    }

    fun cachePcscf(addresses: List<InetAddress>) {
        val ips = addresses
            .mapNotNull { it.hostAddress?.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        if (ips.isEmpty()) return

        val content = ips.joinToString(" ")
        try {
            val file = File(CACHE_FILE_PATH)
            val current = if (file.exists()) file.readText().trim() else ""
            if (current != content) {
                file.parentFile?.mkdirs()
                file.writeText(content)
            }
        } catch (t: Throwable) {
        }
    }

    /*
     * Resolve on the IMS network when it is known: P-CSCF and IMS core names
     * are often only in the DNS of the IMS APN, not of the default network.
     */
    private fun lookup(network: Network?, host: String): Array<InetAddress> =
        network?.getAllByName(host) ?: InetAddress.getAllByName(host)

    private fun readFallbackPcscf(
        ipVersionPolicy: SipIpVersionPolicy,
        network: Network?,
    ): InetAddress? {
        return SystemProperties.get(PROP_PCSCF_FALLBACK, "")
            .trim()
            .takeIf { it.isNotEmpty() }
            ?.let { hostOrIp ->
                try {
                    lookup(network, hostOrIp).firstOrNull(ipVersionPolicy::accepts)
                } catch (_: Throwable) {
                    null
                }
            }
    }

    // P-CSCF addresses the network gave in PCO (the LinkProperties of the IMS bearer).
    fun hasNetworkPcscfs(lp: LinkProperties): Boolean =
        (lp.javaClass.getMethod("getPcscfServers").invoke(lp) as List<*>)
            .filterIsInstance<InetAddress>()
            .isNotEmpty()

    /*
     * P-CSCF candidates, in order: the network (PCO, link properties), the
     * ISIM EF_PCSCF entries already resolved by the caller, the manual
     * persist.ims.pcscf_fallback.
     */
    fun getPcscfServers(
        lp: LinkProperties,
        ipVersionPolicy: SipIpVersionPolicy = SipIpVersionPolicy.ANY,
        simPcscfs: List<InetAddress> = emptyList(),
        network: Network? = null,
    ): List<InetAddress> {
        val addresses = (lp.javaClass.getMethod("getPcscfServers").invoke(lp) as List<*>)
            .filterIsInstance<InetAddress>()
            .sortedBy { if (it is Inet6Address) 0 else 1 }
        val matching = addresses.filter(ipVersionPolicy::accepts)
        val netPcscfs = matching.ifEmpty { addresses }

        if (netPcscfs.isNotEmpty()) {
            cachePcscf(netPcscfs)
            return netPcscfs
        }

        val simMatching = simPcscfs.filter(ipVersionPolicy::accepts).ifEmpty { simPcscfs }
        if (simMatching.isNotEmpty()) {
            return simMatching
        }

        val manualFallback = readFallbackPcscf(ipVersionPolicy, network)
        return if (manualFallback != null) {
            listOf(manualFallback)
        } else {
            emptyList()
        }
    }

    fun getImsLocalAddress(
        lp: LinkProperties,
        ipVersionPolicy: SipIpVersionPolicy = SipIpVersionPolicy.ANY,
        peerAddress: InetAddress? = null,
    ): InetAddress? {
        val addresses = lp.linkAddresses
            .map { it.address }
            .filter { !it.isAnyLocalAddress && !it.isLoopbackAddress }
            .sortedBy { if (it is Inet6Address) 0 else 1 }
        val sameFamily = peerAddress?.let { peer ->
            addresses.filter { candidate ->
                (candidate is Inet6Address) == (peer is Inet6Address)
            }
        }.orEmpty()
        return sameFamily.firstOrNull(ipVersionPolicy::accepts)
            ?: addresses.firstOrNull(ipVersionPolicy::accepts)
            ?: sameFamily.firstOrNull()
            ?: addresses.firstOrNull()
    }

    fun resolveEndpoint(
        tag: String,
        lp: LinkProperties,
        mnc: String,
        mcc: String,
        preferredPcscf: InetAddress? = null,
        ipVersionPolicy: SipIpVersionPolicy = SipIpVersionPolicy.ANY,
        network: Network? = null,
        simPcscfs: List<InetAddress> = emptyList(),
    ): ImsNetworkEndpointResolution {
        val pcscfs = getPcscfServers(lp, ipVersionPolicy, simPcscfs, network)
        val pcscf = preferredPcscf ?: if (pcscfs.isNotEmpty()) {
            pcscfs[0]
        } else {
            val dnsFallback = try {
                lookup(network, "ims.mnc${mnc}.mcc${mcc}.pub.3gppnetwork.org")
                    .firstOrNull(ipVersionPolicy::accepts)
            } catch (t: Throwable) {
                null
            } ?: try {
                lookup(network, "ims.mnc${mnc}.mcc${mcc}.3gppnetwork.org")
                    .firstOrNull(ipVersionPolicy::accepts)
            } catch (t: Throwable) {
                null
            }

            if (dnsFallback != null) {
                Rlog.w(tag, "No P-CSCF from network, using 3GPP DNS: $dnsFallback")
                dnsFallback
            } else {
                Rlog.w(tag, "No P-CSCF from network or DNS, waiting for onLinkPropertiesChanged")
                return ImsNetworkEndpointResolution.WaitingForPcscf
            }
        }

        val localAddr = getImsLocalAddress(lp, ipVersionPolicy, pcscf)
        if (localAddr == null) {
            Rlog.w(tag, "No usable local address on IMS link properties")
            return ImsNetworkEndpointResolution.NoLocalAddress
        }

        return ImsNetworkEndpointResolution.Success(pcscf, localAddr)
    }

    fun ratName(rat: Int): String =
        when (rat) {
            TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
            TelephonyManager.NETWORK_TYPE_NR -> "NR"
            TelephonyManager.NETWORK_TYPE_IWLAN -> "IWLAN"
            TelephonyManager.NETWORK_TYPE_EDGE -> "EDGE"
            TelephonyManager.NETWORK_TYPE_GPRS -> "GPRS"
            TelephonyManager.NETWORK_TYPE_GSM -> "GSM"
            TelephonyManager.NETWORK_TYPE_UMTS -> "UMTS"
            TelephonyManager.NETWORK_TYPE_HSPA -> "HSPA"
            TelephonyManager.NETWORK_TYPE_HSDPA -> "HSDPA"
            TelephonyManager.NETWORK_TYPE_HSUPA -> "HSUPA"
            TelephonyManager.NETWORK_TYPE_UNKNOWN -> "UNKNOWN"
            else -> "rat($rat)"
        }

    fun isRatReadyForImsNetworkRequest(
        tag: String,
        telephonyManager: TelephonyManager,
    ): Boolean {
        val dataRat = try {
            telephonyManager.dataNetworkType
        } catch (t: Throwable) {
            TelephonyManager.NETWORK_TYPE_UNKNOWN
        }

        val voiceRat = try {
            telephonyManager.voiceNetworkType
        } catch (t: Throwable) {
            TelephonyManager.NETWORK_TYPE_UNKNOWN
        }

        val ready =
            dataRat == TelephonyManager.NETWORK_TYPE_LTE ||
                dataRat == TelephonyManager.NETWORK_TYPE_NR ||
                dataRat == TelephonyManager.NETWORK_TYPE_IWLAN ||
                voiceRat == TelephonyManager.NETWORK_TYPE_LTE ||
                voiceRat == TelephonyManager.NETWORK_TYPE_NR

        Rlog.d(
            tag,
            "IMS network request RAT gate: data=${ratName(dataRat)} voice=${ratName(voiceRat)} ready=$ready",
        )

        return ready
    }
}
