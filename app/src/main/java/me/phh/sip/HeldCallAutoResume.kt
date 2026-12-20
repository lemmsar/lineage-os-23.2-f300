// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

/**
 * The resume of a held call that telephony did not ask for. A request that telephony makes
 * meanwhile waits for its result: a second re-INVITE would be refused (RFC 3261 14.1).
 */
internal class HeldCallAutoResume(val callId: String) {
    private val waiting = mutableListOf<(Boolean) -> Unit>()
    private var ended = false

    /** Returns false if the resume has ended and telephony has to send its own. */
    @Synchronized
    fun join(onComplete: (Boolean) -> Unit): Boolean {
        if (ended) return false
        waiting += onComplete
        return true
    }

    @Synchronized
    fun isRunning(heldCallId: String): Boolean = !ended && callId == heldCallId

    /** Returns the requests that waited for the result. */
    @Synchronized
    fun end(): List<(Boolean) -> Unit> {
        ended = true
        return waiting.toList().also { waiting.clear() }
    }
}
