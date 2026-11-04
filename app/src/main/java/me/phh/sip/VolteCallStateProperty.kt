// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.os.Handler
import android.os.Looper
import android.os.SystemProperties
import android.telephony.Rlog

/**
 * Publishes whether a VoLTE call exists in sys.phhims.volte_call ("1" or "0"), for a device
 * helper that passes it to the modem; without one the property has no effect.
 */
internal object VolteCallStateProperty {
    private const val TAG = "PHH VolteCallState"
    const val PROP_VOLTE_CALL = "sys.phhims.volte_call"

    // Hold/resume and call-waiting swaps leave the call slots empty for a moment.
    // The end of the last call is published once the slots stayed empty this long.
    private const val END_DELAY_MS = 1_000L

    private val handler = Handler(Looper.getMainLooper())
    private var published: Boolean? = null
    private var pendingEnd: Runnable? = null

    /** IMS started: no call. Published even when the value does not change. */
    @Synchronized
    fun reset(reason: String) {
        cancelPendingEnd()
        published = null
        publish(false, reason)
    }

    /**
     * [active]: a call was connected and a call is still there. When it turns
     * false, "0" is published after [END_DELAY_MS] if [stillIdle] confirms that no
     * call is left.
     */
    @Synchronized
    fun update(active: Boolean, reason: String, stillIdle: () -> Boolean) {
        if (active) {
            cancelPendingEnd()
            publish(true, reason)
            return
        }
        if (published != true || pendingEnd != null) return
        val end = object : Runnable {
            override fun run() {
                synchronized(this@VolteCallStateProperty) {
                    if (pendingEnd !== this) return
                    pendingEnd = null
                    if (stillIdle()) publish(false, reason)
                }
            }
        }
        pendingEnd = end
        handler.postDelayed(end, END_DELAY_MS)
    }

    private fun cancelPendingEnd() {
        pendingEnd?.let { handler.removeCallbacks(it) }
        pendingEnd = null
    }

    private fun publish(active: Boolean, reason: String) {
        if (published == active) return
        val value = if (active) "1" else "0"
        try {
            SystemProperties.set(PROP_VOLTE_CALL, value)
            published = active
            Rlog.d(TAG, "VoLTE call state $value: $reason")
        } catch (t: Throwable) {
            Rlog.w(TAG, "Could not set $PROP_VOLTE_CALL=$value: $reason", t)
        }
    }
}
