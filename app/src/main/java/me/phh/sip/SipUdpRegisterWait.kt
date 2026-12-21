// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

/**
 * The wait for the answer to a REGISTER sent over UDP (RFC 3261 17.1.2.2): the REGISTER is sent
 * again as timer E says, and the wait ends with null at timer F. A late copy of the answer to an
 * earlier REGISTER (see [SipRegisterAnswerFilter]) is skipped. So is a provisional answer: after
 * one, the REGISTER is sent again every T2 (the Proceeding state).
 */
internal class SipUdpRegisterWait(
    private val lastCseq: Int,
    /** Waits up to the given time for one of the sockets; its index, or -1 when none is ready. */
    private val selectReady: (Long) -> Int,
    private val read: (Int) -> SipMessage?,
    private val resend: () -> Unit,
    private val onSkipped: (SipResponse, String) -> Unit = { _, _ -> },
    private val nowMs: () -> Long,
    private val interrupted: () -> Boolean = { Thread.currentThread().isInterrupted },
) {
    fun await(): SipMessage? {
        val timer = SipNonInviteRetransmitTimer()
        val sentMs = nowMs()
        var proceeding = false
        var resendAtMs = sentMs + (timer.nextWaitMs(0L) ?: return null)
        while (!interrupted()) {
            val leftMs = resendAtMs - nowMs()
            if (leftMs > 0L) {
                val ready = selectReady(leftMs)
                if (ready != -1) {
                    val reply = read(ready)
                    when {
                        SipRegisterAnswerFilter.answersEarlierRegister(reply, lastCseq) ->
                            onSkipped(reply as SipResponse, "late answer to an earlier REGISTER")
                        reply is SipResponse && reply.statusCode in 100..199 -> {
                            proceeding = true
                            onSkipped(reply, "provisional answer")
                        }
                        else -> return reply
                    }
                }
                continue
            }
            val elapsedMs = nowMs() - sentMs
            val waitMs = timer.nextWaitMs(elapsedMs) ?: return null
            resend()
            resendAtMs = nowMs() +
                if (proceeding) minOf(SipNonInviteRetransmitTimer.T2_MS, SipNonInviteRetransmitTimer.TIMER_F_MS - elapsedMs) else waitMs
        }
        return null
    }
}
