// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.os.Handler
import android.os.Looper
import android.os.SystemProperties
import android.telephony.Rlog

// sys.phhims.volte_call is read by a device helper that passes it to the modem.
internal object VolteCallStateProperty {
    private const val TAG = "PHH VolteCallState"
    const val PROP_VOLTE_CALL = "sys.phhims.volte_call"

    // Hold/resume and call-waiting swaps leave the call slots empty for a moment.
    private const val END_DELAY_MS = 1_000L

    private val handler = Handler(Looper.getMainLooper())
    private val debounce = VolteCallStateDebounce(
        endDelayMs = END_DELAY_MS,
        postDelayed = { runnable, delayMs -> handler.postDelayed(runnable, delayMs) },
        removeCallbacks = { runnable -> handler.removeCallbacks(runnable) },
        write = ::write,
    )

    fun reset(reason: String): Unit = debounce.reset(reason)

    fun update(active: Boolean, reason: String, stillIdle: () -> Boolean): Unit =
        debounce.update(active, reason, stillIdle)

    private fun write(active: Boolean, reason: String): Boolean {
        val value = if (active) "1" else "0"
        return try {
            SystemProperties.set(PROP_VOLTE_CALL, value)
            Rlog.d(TAG, "VoLTE call state $value: $reason")
            true
        } catch (t: Throwable) {
            Rlog.w(TAG, "Could not set $PROP_VOLTE_CALL=$value: $reason", t)
            false
        }
    }
}
