//SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecord
import android.telephony.Rlog

object SipAudioRecordRouting {
    private val externalMicTypes = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
    )

    /** Whether one of these input devices is a microphone the user can have connected. */
    fun hasExternalMic(inputTypes: List<Int>): Boolean = inputTypes.any { it in externalMicTypes }

    fun pinBuiltinMic(
        logTag: String,
        context: Context,
        audioRecord: AudioRecord,
    ): AudioManager {
        // Pin capture to the built-in mic so the Samsung HAL cannot reroute it to
        // the baseband PCM path (pcmC0D110c) that produces silence for software IMS.
        // setPreferredDevice overrides HAL source-based routing while keeping
        // VOICE_COMMUNICATION semantics (call-mode output path stays correct).
        val audioManager = context.getSystemService(AudioManager::class.java)
        // With a headset connected the audio policy has to choose: it knows whether the call uses
        // the headset, the earpiece or the speaker.
        val inputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val inputTypes = inputs.map { it.type }
        val builtinMic = inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        if (hasExternalMic(inputTypes)) {
            Rlog.d(logTag, "AudioRecord preferredDevice not set: external mic connected inputTypes=$inputTypes")
        } else if (builtinMic != null) {
            val accepted = audioRecord.setPreferredDevice(builtinMic)
            if (accepted) {
                Rlog.d(logTag, "AudioRecord preferredDevice set to builtin mic: id=${builtinMic.id} name=${builtinMic.productName}")
            } else {
                Rlog.w(logTag, "AudioRecord refused builtin mic as preferredDevice: id=${builtinMic.id}")
            }
        } else {
            Rlog.w(logTag, "AudioRecord: no TYPE_BUILTIN_MIC found, proceeding without preferredDevice")
        }
        return audioManager
    }
}
