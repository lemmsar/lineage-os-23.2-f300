// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

// A call start is published at once; the end only once the call slots stayed empty for
// endDelayMs. write returns false when the value could not be published.
internal class VolteCallStateDebounce(
    private val endDelayMs: Long,
    private val postDelayed: (Runnable, Long) -> Unit,
    private val removeCallbacks: (Runnable) -> Unit,
    private val write: (active: Boolean, reason: String) -> Boolean,
) {
    private var published: Boolean? = null
    private var pendingEnd: Runnable? = null

    @Synchronized
    fun reset(reason: String) {
        cancelPendingEnd()
        published = null
        publish(false, reason)
    }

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
                synchronized(this@VolteCallStateDebounce) {
                    if (pendingEnd !== this) return
                    pendingEnd = null
                    if (stillIdle()) publish(false, reason)
                }
            }
        }
        pendingEnd = end
        postDelayed(end, endDelayMs)
    }

    private fun cancelPendingEnd() {
        pendingEnd?.let(removeCallbacks)
        pendingEnd = null
    }

    private fun publish(active: Boolean, reason: String) {
        if (published == active) return
        if (write(active, reason)) published = active
    }
}
