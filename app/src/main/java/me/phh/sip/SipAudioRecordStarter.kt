//SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.media.AudioManager
import android.media.AudioRecord
import android.telephony.Rlog

object SipAudioRecordStarter {
    /** Starts [audioRecord], or releases it and returns false. */
    fun startForImsUplink(
        logTag: String,
        audioManager: AudioManager,
        audioRecord: AudioRecord,
        isActive: () -> Boolean,
    ): Boolean {
        val previousAudioMode = audioManager.mode
        // Creating the record can take seconds while the audio server restarts. The mode belongs to
        // the next user once the call has ended.
        if (isActive()) audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        val recording = try {
            audioRecord.startRecording()
            // A start that the audio server refuses does not throw.
            audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING
        } catch (t: Throwable) {
            Rlog.e(logTag, "AudioRecord.startRecording failed", t)
            false
        }
        if (!recording) {
            Rlog.e(logTag, "AudioRecord is not recording after startRecording")
            try {
                audioRecord.release()
            } catch (_: Throwable) {
            }
            return false
        }
        Rlog.d(
            logTag,
            "AudioRecord started, state=${audioRecord.recordingState} " +
                "audioMode=${audioManager.mode} (was $previousAudioMode) " +
                "preferredDevice=${audioRecord.preferredDevice?.type} " +
                "routedDevice=${audioRecord.routedDevice?.type}"
        )
        return true
    }
}
