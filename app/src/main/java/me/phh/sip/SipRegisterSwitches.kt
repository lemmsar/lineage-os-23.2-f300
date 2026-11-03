// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.os.SystemProperties

/**
 * Registration bring-up switches, persist.sys.phhims.*, read at every connect (and the Via
 * ones at every REGISTER), for trying variants of the sec-agree flow without a rebuild:
 *
 * transport           tcp or udp: SIP control transport, for the initial and the protected
 *                     REGISTER (port-c to port-s), instead of the carrier policy
 * initial_from_port_c 1: send the initial unprotected REGISTER from the protected client port
 *                     (port-c of the Security-Client) instead of a separate port (UDP only)
 * via_rport           0: no "rport" parameter in Via
 * via_port            c: put the protected client port (the source port) in the Via sent-by
 *                     instead of the protected server port
 * ip_version          ipv4, ipv6 or any: preferred address family of the P-CSCF and local
 *                     address, instead of the carrier policy
 * ipsec               0: no sec-agree (no Security-Client, no IPsec SAs; the REGISTER with the
 *                     AKA answer goes to port 5060 in clear), 1: sec-agree, instead of the
 *                     carrier policy
 * contact_profile     skt_stock or default: REGISTER Contact shape, instead of the carrier
 *                     policy register_contact_profile
 * local_port          0 (ephemeral ports) or a port such as 5060: local SIP port, instead of
 *                     the carrier policy sip_local_port (see SipLocalPortPlan)
 * pcscf               a numeric P-CSCF address, for example 220.103.220.200: register with
 *                     that P-CSCF instead of the first one of the list (PCO or ISIM); it does
 *                     not have to be on the list
 */
internal object SipRegisterSwitches {
    const val PROP_TRANSPORT = "persist.sys.phhims.transport"
    const val PROP_INITIAL_FROM_PORT_C = "persist.sys.phhims.initial_from_port_c"
    const val PROP_VIA_RPORT = "persist.sys.phhims.via_rport"
    const val PROP_VIA_PORT = "persist.sys.phhims.via_port"
    const val PROP_IP_VERSION = "persist.sys.phhims.ip_version"
    const val PROP_IPSEC = "persist.sys.phhims.ipsec"
    const val PROP_CONTACT_PROFILE = "persist.sys.phhims.contact_profile"
    const val PROP_LOCAL_PORT = "persist.sys.phhims.local_port"
    const val PROP_PCSCF = "persist.sys.phhims.pcscf"

    // null: no override.
    fun pcscfOverride(): String? =
        SystemProperties.get(PROP_PCSCF, "").trim().takeIf { it.isNotEmpty() }

    // IPv4 dotted quad or IPv6 literal: InetAddress.getByName() then does no DNS lookup.
    fun isNumericAddress(value: String): Boolean =
        Regex("^[0-9]{1,3}(\\.[0-9]{1,3}){3}$").matches(value) ||
            (value.contains(':') && Regex("^[0-9a-fA-F:.]+$").matches(value))

    // null: no override.
    fun udpOverride(): Boolean? =
        when (SystemProperties.get(PROP_TRANSPORT, "").trim().lowercase()) {
            "udp" -> true
            "tcp" -> false
            else -> null
        }

    fun initialFromPortC(): Boolean = SystemProperties.getBoolean(PROP_INITIAL_FROM_PORT_C, false)

    fun viaRport(): Boolean = SystemProperties.getBoolean(PROP_VIA_RPORT, true)

    fun viaClientPort(): Boolean =
        SystemProperties.get(PROP_VIA_PORT, "").trim().equals("c", ignoreCase = true)

    fun ipVersionOverride(): SipIpVersionPolicy? =
        when (SystemProperties.get(PROP_IP_VERSION, "").trim().lowercase()) {
            "ipv4" -> SipIpVersionPolicy.IPV4
            "ipv6" -> SipIpVersionPolicy.IPV6
            "any" -> SipIpVersionPolicy.ANY
            else -> null
        }

    fun ipsecOverride(): Boolean? =
        when (SystemProperties.get(PROP_IPSEC, "").trim()) {
            "0" -> false
            "1" -> true
            else -> null
        }

    // Empty or unknown: no override.
    fun contactProfileOverride(): SipRegisterContactProfile? =
        SystemProperties.get(PROP_CONTACT_PROFILE, "").trim()
            .takeIf { it.isNotEmpty() }
            ?.let(SipRegisterContactProfile::fromValue)

    // Empty or invalid: no override.
    fun localPortOverride(): Int? =
        SipLocalPortPlan.parsePort(SystemProperties.get(PROP_LOCAL_PORT, ""))

    fun summary(): String =
        "transport=${SystemProperties.get(PROP_TRANSPORT, "")} " +
            "initial_from_port_c=${initialFromPortC()} via_rport=${viaRport()} " +
            "via_port=${if (viaClientPort()) "c" else "s"} " +
            "ip_version=${SystemProperties.get(PROP_IP_VERSION, "")} " +
            "ipsec=${SystemProperties.get(PROP_IPSEC, "")} " +
            "contact_profile=${SystemProperties.get(PROP_CONTACT_PROFILE, "")} " +
            "local_port=${SystemProperties.get(PROP_LOCAL_PORT, "")}"
}
