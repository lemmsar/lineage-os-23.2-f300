//SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.net.Inet6Address

object SipContactHeaders {
    private const val MMTEL_ICSI_REF =
        "+g.3gpp.icsi-ref=\"urn%3Aurn-7%3A3gpp-service.ims.icsi.mmtel\""
    private const val MMTEL_CONTACT_FEATURES =
        "+g.3gpp.icsi-ref=\"urn%3Aurn-7%3A3gpp-service.ims.icsi.mmtel\";+g.3gpp.smsip;audio"
    private const val SMS_ONLY_CONTACT_FEATURES = "+g.3gpp.smsip"

    fun localEndpoint(socket: SipConnection, serverPort: Int): String {
        val address = socket.gLocalAddr()
        return if (address is Inet6Address) {
            "[${address.hostAddress}]:$serverPort"
        } else {
            "${address.hostAddress}:$serverPort"
        }
    }

    fun transport(socket: SipConnection): String =
        if (socket is SipConnectionTcp) "tcp" else "udp"

    fun sipInstanceFromImei(imei: String): String =
        "<urn:gsma:imei:${imei.substring(0, 8)}-${imei.substring(8, 14)}-0>"

    fun mmtelContact(
        userPart: String,
        localEndpoint: String,
        transport: String,
        sipInstance: String,
        smsIpEnabled: Boolean = true,
    ): String {
        val features = if (smsIpEnabled) {
            MMTEL_CONTACT_FEATURES
        } else {
            "+g.3gpp.icsi-ref=\"urn%3Aurn-7%3A3gpp-service.ims.icsi.mmtel\";audio"
        }
        return """<sip:$userPart@$localEndpoint;transport=$transport>;expires=7200;+sip.instance="$sipInstance";$features"""
    }

    fun registrationContact(
        userPart: String,
        localEndpoint: String,
        transport: String,
        sipInstance: String,
        voiceEnabled: Boolean,
        smsIpEnabled: Boolean = true,
        expiresSeconds: Int = 7200,
    ): String {
        val serviceFeatures = when {
            voiceEnabled && smsIpEnabled -> MMTEL_CONTACT_FEATURES
            voiceEnabled ->
                "+g.3gpp.icsi-ref=\"urn%3Aurn-7%3A3gpp-service.ims.icsi.mmtel\";audio"
            smsIpEnabled -> SMS_ONLY_CONTACT_FEATURES
            else -> ""
        }
        return """<sip:$userPart@$localEndpoint;transport=$transport>;expires=$expiresSeconds;+sip.instance="$sipInstance";$serviceFeatures"""
            .trimEnd(';')
    }

    /**
     * REGISTER Contact of the stock SK Telecom client (LG F300S20m): no transport parameter in
     * the URI, voice and video feature tags with the MMTEL ICSI and v_cc, no +sip.instance, no
     * +g.3gpp.smsip, and the registration time only as the expires parameter.
     */
    fun sktStockRegistrationContact(
        userPart: String,
        localEndpoint: String,
        expiresSeconds: Int,
    ): String =
        """<sip:$userPart@$localEndpoint>;audio;video;$MMTEL_ICSI_REF;v_cc;expires=$expiresSeconds"""

    /**
     * Contact of REGISTER for [profile]. The stock SKT form is a voice registration: without
     * voice it falls back to the default Contact.
     */
    fun registrationContactFor(
        profile: SipRegisterContactProfile,
        userPart: String,
        localEndpoint: String,
        transport: String,
        sipInstance: String,
        voiceEnabled: Boolean,
        smsIpEnabled: Boolean,
        expiresSeconds: Int,
    ): String =
        if (profile == SipRegisterContactProfile.SKT_STOCK && voiceEnabled) {
            sktStockRegistrationContact(userPart, localEndpoint, expiresSeconds)
        } else {
            registrationContact(
                userPart = userPart,
                localEndpoint = localEndpoint,
                transport = transport,
                sipInstance = sipInstance,
                voiceEnabled = voiceEnabled,
                smsIpEnabled = smsIpEnabled,
                expiresSeconds = expiresSeconds,
            )
        }

    fun viaHeaders(socket: SipConnection, localEndpoint: String): SipHeadersMap {
        val transport = if (socket is SipConnectionTcp) "TCP" else "UDP"
        val rport = if (SipRegisterSwitches.viaRport()) ";rport" else ""
        return """
            Via: SIP/2.0/$transport $localEndpoint$rport
            """.toSipHeadersMap()
    }
}
