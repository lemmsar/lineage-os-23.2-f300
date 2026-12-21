// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

/**
 * Notices an answered call whose downlink RTP has stopped. The network can release a call without
 * a BYE that reaches the phone, which then stays in the call with no audio. In silence the other
 * side still sends comfort noise (an AMR SID frame every 160 ms), so a long gap means the media
 * path is gone. Android's own default for this timer
 * (CarrierConfigManager.ImsVoice.KEY_AUDIO_RTP_INACTIVITY_TIMER_MILLIS_INT) is 20 s as well.
 *
 * One instance belongs to one run of the receive loop, and only that thread uses it. Hold stops the
 * loop, and the resume starts a new one.
 */
internal class SipDownlinkRtpInactivity(private val timeoutMs: Long = DEFAULT_TIMEOUT_MS) {
    private var watchedKey: String? = null
    private var lastActivityMs = 0L
    private var reported = false

    /** A packet arrived. */
    fun onPacket(nowMs: Long) {
        lastActivityMs = nowMs
        reported = false
    }

    /**
     * No packet came in the last receive window. [mediaKey] is null while no downlink is expected:
     * before the answer, on hold, or with a direction other than sendrecv. Otherwise it names the
     * media of the call, and a new key starts the count again.
     *
     * @return true once, when the media named by [mediaKey] has had no packet for the timeout
     */
    fun onIdle(nowMs: Long, mediaKey: String?): Boolean {
        if (mediaKey == null) {
            watchedKey = null
            return false
        }
        if (mediaKey != watchedKey) {
            watchedKey = mediaKey
            lastActivityMs = nowMs
            reported = false
            return false
        }
        if (reported || nowMs - lastActivityMs < timeoutMs) return false
        reported = true
        return true
    }

    /** Seconds since the last packet or since the watch started, for logs. */
    fun silentSeconds(nowMs: Long): Long = (nowMs - lastActivityMs) / 1000

    companion object {
        const val DEFAULT_TIMEOUT_MS = 20_000L

        private val NON_SENDRECV = setOf("a=sendonly", "a=recvonly", "a=inactive")

        /** The direction attribute (sendonly, recvonly, inactive or sendrecv) of an SDP body, or null. */
        fun direction(sdp: ByteArray?): String? {
            if (sdp == null || sdp.isEmpty()) return null
            return String(sdp, Charsets.UTF_8).lineSequence()
                .map { it.trim().lowercase() }
                .firstOrNull { it in NON_SENDRECV || it == "a=sendrecv" }
                ?.removePrefix("a=")
        }

        /** Whether an SDP body lets audio flow both ways: no sendonly, recvonly or inactive in it. */
        fun isSendRecv(sdp: ByteArray?): Boolean {
            if (sdp == null || sdp.isEmpty()) return true
            return String(sdp, Charsets.UTF_8).lineSequence()
                .map { it.trim().lowercase() }
                .none { it in NON_SENDRECV }
        }
    }
}
