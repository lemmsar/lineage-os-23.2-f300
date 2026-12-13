//SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.telephony.Rlog
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal object SipDtmfRtpSender {
    /**
     * Sends one telephone-event to the call with [callId] and stops as soon as that call is no
     * longer the one in the foreground: the rest of a key press must not reach the next call.
     *
     * [currentCall] is read again for every packet, because an SDP renegotiation of the same call
     * can change the payload type or the address while the key is sent.
     */
    fun sendEvent(
        logTag: String,
        char: Char,
        event: Int,
        timestamp: Int,
        durationSteps: List<Int>,
        callId: String,
        currentCall: () -> SipHandler.Call?,
        callStopped: AtomicBoolean,
        rtpSequenceNumber: AtomicInteger,
        pause: () -> Unit = { Thread.sleep(20) },
    ) {
        for ((index, duration) in durationSteps.withIndex()) {
            val call = currentCall()
            if (call == null || callStopped.get() || call.callIdOrEmpty() != callId) {
                Rlog.w(logTag, "Stopping RTP DTMF event=$event: callId=$callId is not active packetsSent=$index")
                return
            }
            val sequenceNumber = rtpSequenceNumber.getAndIncrement()
            val buf = SipDtmfRtpPacketBuilder.buildTelephoneEventPacket(
                payloadType = call.dtmfTrack,
                sequenceNumber = sequenceNumber,
                timestamp = timestamp,
                event = event,
                duration = duration,
                repeatIndex = index,
            )
            if (!RtpPacketSender.send(
                tag = logTag,
                rtpSocket = call.rtpSocket,
                bytes = buf,
                remoteAddr = call.rtpRemoteAddr,
                remotePort = call.rtpRemotePort,
                label = "RTP DTMF event=$event char=$char seq=$sequenceNumber ts=$timestamp duration=$duration end=${index >= 3}",
            )) return
            pause()
        }
    }
}
