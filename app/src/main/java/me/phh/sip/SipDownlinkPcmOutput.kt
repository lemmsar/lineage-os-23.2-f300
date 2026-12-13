//SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.media.AudioTrack
import android.telephony.Rlog

/** Where the playout thread of one media generation writes its PCM. */
internal interface SipDownlinkPcmOutput {
    /** Writes and waits until there was room. Returns the bytes taken, or a negative error. */
    fun write(pcm: ByteArray, offset: Int, size: Int): Int

    /** Gives up the failed output and starts a new one. Throws when there is none. */
    fun replace()

    fun stop()

    fun release()
}

/**
 * Only the playout thread writes and replaces. The thread that ends the call may stop the track to
 * end a blocked write, and releases it after the playout thread has ended. AudioTrack allows both
 * on a track that is already released.
 */
internal class SipDownlinkAudioTrackOutput(
    private val logTag: String,
    private val createStartedTrack: () -> AudioTrack,
) : SipDownlinkPcmOutput {
    @Volatile
    private var audioTrack = createStartedTrack()

    override fun write(pcm: ByteArray, offset: Int, size: Int): Int =
        audioTrack.write(pcm, offset, size, AudioTrack.WRITE_BLOCKING)

    override fun replace() {
        release()
        audioTrack = createStartedTrack()
    }

    override fun stop() {
        try {
            audioTrack.stop()
        } catch (t: Throwable) {
            Rlog.d(logTag, "AudioTrack stop failed", t)
        }
    }

    override fun release() {
        try {
            audioTrack.release()
        } catch (t: Throwable) {
            Rlog.d(logTag, "AudioTrack release failed", t)
        }
    }
}

/** Replaces a failed output while the call runs, with growing pauses and a limit. */
internal class SipDownlinkOutputRecovery(
    private val logTag: String,
    private val output: SipDownlinkPcmOutput,
    private val isActive: () -> Boolean,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
) {
    companion object {
        const val MAX_FAILURES_IN_A_ROW = 10
        private const val RETRY_STEP_MS = 200L
    }

    private var failures = 0

    /** The output has taken audio: the next failure is a new one. */
    fun outputWorks() {
        failures = 0
    }

    /** Returns false when the call has ended or the output failed too often. */
    fun replaceFailedOutput(): Boolean {
        while (isActive()) {
            failures++
            if (failures > MAX_FAILURES_IN_A_ROW) {
                Rlog.e(logTag, "Downlink audio output failed ${failures - 1} times in a row; this call stays without sound")
                return false
            }
            // The first replacement is immediate, later ones give the audio server time to restart.
            if (failures > 1) sleep((failures - 1) * RETRY_STEP_MS)
            if (!isActive()) return false
            Rlog.w(logTag, "Replacing the failed downlink audio output: failures=$failures")
            try {
                output.replace()
            } catch (t: Throwable) {
                Rlog.w(logTag, "Replacing the downlink audio output failed", t)
                continue
            }
            if (isActive()) return true
            // Creating it can outlast the cleanup of the call, which then has released the old one.
            output.release()
        }
        return false
    }
}
