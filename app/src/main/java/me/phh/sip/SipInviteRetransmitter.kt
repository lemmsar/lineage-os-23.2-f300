// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

/**
 * RFC 3261 17.1.1.2: timers A and B of the INVITE client transactions over UDP. Until the first
 * response an INVITE is sent again after T1, then after twice the previous wait; 64 * T1 after the
 * first send the transaction has failed.
 */
internal class SipInviteRetransmitter(
    private val postDelayed: (delayMs: Long, task: () -> Unit) -> Unit,
) {
    companion object {
        const val T1_MS = 500L
        const val TIMER_B_MS = 64 * T1_MS
    }

    private class Transaction(
        val callId: String,
        val cseqNumber: Int,
        val resend: (elapsedMs: Long) -> Unit,
        val onTimeout: () -> Unit,
    ) {
        var waitMs = T1_MS
        var elapsedMs = 0L
    }

    private val unanswered = mutableListOf<Transaction>()

    /** Call it before the INVITE is written: its answer can come before the write returns. */
    fun start(invite: SipRequest, resend: (elapsedMs: Long) -> Unit, onTimeout: () -> Unit) {
        val callId = invite.headers["call-id"]?.firstOrNull() ?: return
        val cseqNumber = inviteCseqNumber(invite.headers) ?: return
        val transaction = Transaction(callId, cseqNumber, resend, onTimeout)
        synchronized(unanswered) {
            unanswered.removeAll { it.callId == callId && it.cseqNumber == cseqNumber }
            unanswered += transaction
        }
        scheduleNext(transaction)
    }

    /** Any response ends the retransmissions, also a provisional one. */
    fun onResponse(response: SipResponse) {
        val callId = response.headers["call-id"]?.firstOrNull() ?: return
        val cseqNumber = inviteCseqNumber(response.headers) ?: return
        synchronized(unanswered) {
            unanswered.removeAll { it.callId == callId && it.cseqNumber == cseqNumber }
        }
    }

    /** The call was cancelled or has ended: sending its INVITE again could set it up anew. */
    fun stop(callId: String) {
        synchronized(unanswered) { unanswered.removeAll { it.callId == callId } }
    }

    fun stopAll() {
        synchronized(unanswered) { unanswered.clear() }
    }

    private fun scheduleNext(transaction: Transaction) {
        val waitMs = minOf(transaction.waitMs, TIMER_B_MS - transaction.elapsedMs)
        postDelayed(waitMs) {
            transaction.elapsedMs += waitMs
            transaction.waitMs *= 2
            val timedOut = transaction.elapsedMs >= TIMER_B_MS
            val waiting = synchronized(unanswered) {
                if (timedOut) unanswered.remove(transaction) else transaction in unanswered
            }
            when {
                !waiting -> Unit
                timedOut -> transaction.onTimeout()
                else -> {
                    transaction.resend(transaction.elapsedMs)
                    scheduleNext(transaction)
                }
            }
        }
    }

    private fun inviteCseqNumber(headers: SipHeadersMap): Int? {
        val cseq = headers["cseq"]?.firstOrNull()?.trim()?.split(Regex("\\s+")) ?: return null
        if (!cseq.getOrNull(1).equals("INVITE", ignoreCase = true)) return null
        return cseq[0].toIntOrNull()
    }
}
