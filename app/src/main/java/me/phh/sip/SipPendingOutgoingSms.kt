// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.util.concurrent.atomic.AtomicInteger

/** An SMS that was handed to the network and waits for its RP-ACK or RP-ERROR. */
internal data class PendingOutgoingSms(
    val callId: String,
    val ref: Int,
    val successCb: () -> Unit,
    val failCb: () -> Unit,
)

/**
 * The outgoing SMS that still need a result. Taking one out of the table is the right to report
 * its result, so every SMS gets exactly one. Callers run the callbacks outside of the lock.
 */
internal class PendingOutgoingSmsTable {
    companion object {
        private val nextRef = AtomicInteger(0)

        /**
         * The next RP-Message Reference (TS 24.011 section 8.2.3), 0 to 255. Telephony passes its
         * TP reference, which is 0 for every message unless it counts them itself.
         */
        fun allocateRef(): Int = nextRef.getAndIncrement() and 0xff
    }

    private val lock = Any()
    private val byCallId = mutableMapOf<String, PendingOutgoingSms>()

    fun add(pending: PendingOutgoingSms) {
        synchronized(lock) { byCallId[pending.callId] = pending }
    }

    fun take(callId: String): PendingOutgoingSms? = synchronized(lock) { byCallId.remove(callId) }

    /**
     * Takes the SMS that a result from the network belongs to: the request it names in In-Reply-To,
     * else the only one with its RP reference.
     */
    fun takeForResult(inReplyTo: String?, ref: Int): PendingOutgoingSms? = synchronized(lock) {
        inReplyTo?.let { byCallId.remove(it) }
            ?: byCallId.values.singleOrNull { it.ref == ref }?.also { byCallId.remove(it.callId) }
    }

    fun takeAll(): List<PendingOutgoingSms> = synchronized(lock) {
        byCallId.values.toList().also { byCallId.clear() }
    }
}
