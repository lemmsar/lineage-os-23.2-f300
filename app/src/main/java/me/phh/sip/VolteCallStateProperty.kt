// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.os.Handler
import android.os.Looper
import android.os.SystemProperties
import android.telephony.Rlog

/**
 * Publishes whether a VoLTE call exists in sys.phhims.volte_call ("1" or "0").
 *
 * The stock firmware of the LG F300S (SK Telecom) told the modem with
 * RIL_REQUEST_SET_MODEM_INFO, item LGE_MODEM_INFO_SKT_VTCALL_STATE: "1" when the
 * first VoLTE call became active, "0" when the last one ended and "0" when IMS
 * started, and only on changes. The device starts a vendor helper on every change
 * of this property, and the helper sends the value to the modem. Without such a
 * helper the property has no effect.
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
