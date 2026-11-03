//SPDX-License-Identifier: GPL-2.0
package me.phh.sip

data class SipCommonHeaderUpdate(
    // Contact of in-dialog requests.
    val contact: String,
    val headers: SipHeadersMap,
    // Contact of REGISTER: [contact] unless the register_contact_profile shapes it.
    val registerContact: String = contact,
)

object SipCommonHeaderBuilder {
    fun build(
        socket: SipConnection,
        serverPort: Int,
        imei: String,
        imsi: String,
        voiceEnabled: Boolean = true,
        smsIpEnabled: Boolean = true,
        expiresSeconds: Int = 7200,
        contactProfile: SipRegisterContactProfile = SipRegisterContactProfile.DEFAULT,
    ): SipCommonHeaderUpdate {
        val local = SipContactHeaders.localEndpoint(socket, serverPort)
        val sipInstance = SipContactHeaders.sipInstanceFromImei(imei)
        val transport = SipContactHeaders.transport(socket)
        val contact = SipContactHeaders.registrationContact(
            userPart = imsi,
            localEndpoint = local,
            transport = transport,
            sipInstance = sipInstance,
            voiceEnabled = voiceEnabled,
            smsIpEnabled = smsIpEnabled,
            expiresSeconds = expiresSeconds,
        )
        val registerContact = SipContactHeaders.registrationContactFor(
            profile = contactProfile,
            userPart = imsi,
            localEndpoint = local,
            transport = transport,
            sipInstance = sipInstance,
            voiceEnabled = voiceEnabled,
            smsIpEnabled = smsIpEnabled,
            expiresSeconds = expiresSeconds,
        )
        // Via sent-by: the protected server port (TS 24.229), or the source port when
        // persist.sys.phhims.via_port=c.
        val viaLocal = if (SipRegisterSwitches.viaClientPort()) {
            SipContactHeaders.localEndpoint(socket, socket.gLocalPort())
        } else {
            local
        }
        return SipCommonHeaderUpdate(
            contact = contact,
            headers = SipContactHeaders.viaHeaders(socket, viaLocal),
            registerContact = registerContact,
        )
    }
}
