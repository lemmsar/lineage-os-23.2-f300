// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

/**
 * Binding of the SIP sockets for the carrier policy sip_local_port (persist.sys.phhims.local_port).
 *
 * EPHEMERAL      as without the value: plain and main client sockets on ephemeral ports, UDP and
 *                TCP servers on the main client port + 1.
 * SHARED_UDP     UDP control without sec-agree, as the stock SKT client: one UDP socket on the
 *                port is the plain, the main client and the UDP server socket. Every request and
 *                response leaves from it and everything sent to the port arrives on it; the TCP
 *                server listens on the same port.
 * FIXED_SERVERS  TCP control without sec-agree: the UDP and TCP servers (Via and Contact port) on
 *                the port; the TCP client keeps an ephemeral port, as it cannot bind the port of
 *                the TCP listener.
 *
 * With sec-agree the value is ignored: the protected ports are negotiated per registration.
 */
internal enum class SipLocalPortMode {
    EPHEMERAL,
    SHARED_UDP,
    FIXED_SERVERS,
}

internal data class SipLocalPortPlan(
    val mode: SipLocalPortMode,
    val port: Int,
) {
    companion object {
        val EPHEMERAL = SipLocalPortPlan(SipLocalPortMode.EPHEMERAL, 0)

        fun resolve(requestedPort: Int, udpControl: Boolean, secAgree: Boolean): SipLocalPortPlan =
            when {
                requestedPort !in 1..65535 || secAgree -> EPHEMERAL
                udpControl -> SipLocalPortPlan(SipLocalPortMode.SHARED_UDP, requestedPort)
                else -> SipLocalPortPlan(SipLocalPortMode.FIXED_SERVERS, requestedPort)
            }

        // 0 (ephemeral ports) to 65535; null for an empty or invalid value.
        fun parsePort(raw: String): Int? = raw.trim().toIntOrNull()?.takeIf { it in 0..65535 }
    }
}
