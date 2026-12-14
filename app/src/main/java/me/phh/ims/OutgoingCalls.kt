// SPDX-License-Identifier: GPL-2.0
package me.phh.ims

import android.telephony.ims.ImsCallSessionListener
import java.util.concurrent.CopyOnWriteArrayList

/** What telephony has to hear about one outgoing call. */
internal class OutgoingCall {
    @Volatile var listener: ImsCallSessionListener? = null
    @Volatile var sipCallId: String? = null
    @Volatile var progressReported = false
    var reportState: ((Int) -> Unit)? = null
    var reportAutoResumed: ((Map<String, String>) -> Unit)? = null
    var reportRemoteHold: ((Map<String, String>, Boolean) -> Unit)? = null
}

/** The outgoing calls that have not ended: a held call stays here while a second one is dialled. */
internal class OutgoingCalls {
    private val calls = CopyOnWriteArrayList<OutgoingCall>()

    fun add(call: OutgoingCall) {
        calls.add(call)
    }

    fun find(sipCallId: String): OutgoingCall? = calls.lastOrNull { it.sipCallId == sipCallId }

    /**
     * Removes and returns the call that a reported end belongs to. An end without a Call-ID can
     * only belong to a call that is still being set up, and a failure with an unknown Call-ID to
     * one that has not got its own yet.
     */
    fun takeEnded(sipCallId: String?, isOutgoingFailure: Boolean): OutgoingCall? {
        val call = when {
            sipCallId == null -> calls.lastOrNull { !it.progressReported }
            else -> find(sipCallId)
                ?: calls.lastOrNull { it.sipCallId == null }?.takeIf { isOutgoingFailure }
        }
        return call?.takeIf { calls.remove(it) }
    }

    fun takeAll(): List<OutgoingCall> = calls.toList().also { calls.removeAll(it) }
}
