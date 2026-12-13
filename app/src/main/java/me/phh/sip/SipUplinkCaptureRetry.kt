//SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.telephony.Rlog

/** Decides when the microphone of a running call has failed and how often it is opened again. */
internal object SipUplinkCaptureRetry {
    const val MAX_FAILURES_IN_A_ROW = 10
    const val MAX_EMPTY_READS_IN_A_ROW = 50
    private const val RETRY_STEP_MS = 200L
    private const val EMPTY_READ_PAUSE_MS = 10L

    /**
     * Reads the next block of PCM. An empty read can be temporary, so it is repeated for a while.
     * Zero or a negative result means that this record will not deliver audio any more.
     */
    fun readPcm(
        read: () -> Int,
        isActive: () -> Boolean,
        sleep: (Long) -> Unit = { Thread.sleep(it) },
    ): Int {
        repeat(MAX_EMPTY_READS_IN_A_ROW) {
            val size = read()
            if (size != 0 || !isActive()) return size
            sleep(EMPTY_READ_PAUSE_MS)
        }
        return 0
    }

    /**
     * Runs [capture] until the call ends. [capture] opens the microphone, sends its audio, closes it
     * again and returns whether there was any audio. Returns false when it failed
     * [MAX_FAILURES_IN_A_ROW] times without any audio and the call is still running.
     */
    fun run(
        logTag: String,
        isActive: () -> Boolean,
        sleep: (Long) -> Unit = { Thread.sleep(it) },
        capture: () -> Boolean,
    ): Boolean {
        var failures = 0
        while (isActive()) {
            if (capture()) failures = 0
            if (!isActive()) return true
            failures++
            if (failures >= MAX_FAILURES_IN_A_ROW) {
                Rlog.e(logTag, "Microphone failed $failures times in a row; this call stays without uplink audio")
                return false
            }
            Rlog.w(logTag, "Microphone capture failed; opening it again: failures=$failures")
            sleep(failures * RETRY_STEP_MS)
        }
        return true
    }
}
