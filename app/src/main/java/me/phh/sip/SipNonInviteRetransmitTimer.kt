// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

// RFC 3261 17.1.2.2: timers E and F of a non-INVITE client transaction over UDP.
internal class SipNonInviteRetransmitTimer {
    companion object {
        const val T1_MS = 500L
        const val T2_MS = 4_000L
        const val TIMER_F_MS = 64 * T1_MS
    }

    private var intervalMs = T1_MS

    // How long to wait for an answer before the next retransmission, elapsedMs after the
    // request was first sent; null once timer F has fired and the transaction failed.
    fun nextWaitMs(elapsedMs: Long): Long? {
        val remainingMs = TIMER_F_MS - elapsedMs
        if (remainingMs <= 0) return null
        return minOf(intervalMs, remainingMs).also { intervalMs = minOf(intervalMs * 2, T2_MS) }
    }
}
