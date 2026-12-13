//SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.media.AudioRecord
import android.media.MediaCodec
import android.telephony.Rlog
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal object SipUplinkAudioLoop {
    /**
     * Sends the audio of [audioRecord] until the call ends or the record fails. Returns whether the
     * record delivered any audio.
     */
    fun run(
        logTag: String,
        audioRecord: AudioRecord,
        bufferSize: Int,
        encoder: MediaCodec,
        audioCodec: NegotiatedAudioCodec,
        echoCancellation: SipEchoCancellationSession,
        callStopped: AtomicBoolean,
        callGeneration: AtomicInteger,
        generation: Int,
        gainQ8: Int,
        nextSequenceNumber: () -> Int,
        nextTimestamp: () -> Int,
        sendFrame: (
            sequenceNumber: Int,
            timestamp: Int,
            storageFrame: ByteArray,
            marker: Boolean,
            frameType: Int,
            frameSize: Int,
            realFrameCount: Int,
        ) -> Boolean,
    ): Boolean {
        Rlog.d(
            logTag,
            "IMS uplink gain q8=$gainQ8 ${SipUplinkGain.propertySummary()}",
        )

        var firstPacket = true
        var realFrameCount = 0
        val buffer = ByteArray(bufferSize)
        val aecOutput = ByteArray(
            bufferSize + (audioCodec.sampleRate / 100 * 2),
        )

        val isActive = { !callStopped.get() && callGeneration.get() == generation }
        val read = { audioRecord.read(buffer, 0, buffer.size) }
        var audioRead = false

        while (isActive()) {
            val nRead = SipUplinkCaptureRetry.readPcm(read = read, isActive = isActive)

            if (!isActive()) break
            if (nRead <= 0) {
                Rlog.w(logTag, "AudioRecord.read failed: nRead=$nRead state=${audioRecord.recordingState}")
                break
            }
            audioRead = true

            val aecSize = echoCancellation.processCapture(
                pcm = buffer,
                sizeBytes = nRead,
                output = aecOutput,
                generation = generation,
            )
            val encodeBuffer: ByteArray
            val encodeSize: Int
            if (aecSize == SipEchoCancellationSession.CAPTURE_BYPASS) {
                encodeBuffer = buffer
                encodeSize = nRead
            } else {
                if (aecSize == 0) continue
                encodeBuffer = aecOutput
                encodeSize = aecSize
            }

            SipUplinkAudioEncoder.queuePcmInput(
                logTag = logTag,
                encoder = encoder,
                buffer = encodeBuffer,
                size = encodeSize,
                gainQ8 = gainQ8,
                logInput = realFrameCount < 5,
            )

            val drainState = SipUplinkAudioEncoder.drainEncodedOutput(
                logTag = logTag,
                encoder = encoder,
                audioCodec = audioCodec,
                firstPacket = firstPacket,
                realFrameCount = realFrameCount,
                nextSequenceNumber = nextSequenceNumber,
                nextTimestamp = nextTimestamp,
                sendFrame = sendFrame,
            )
            firstPacket = drainState.firstPacket
            realFrameCount = drainState.realFrameCount
        }
        return audioRead
    }
}
