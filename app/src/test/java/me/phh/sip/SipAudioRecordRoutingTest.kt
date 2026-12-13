// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.media.AudioDeviceInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SipAudioRecordRoutingTest {
    private val ownInputs = listOf(
        AudioDeviceInfo.TYPE_BUILTIN_MIC,
        AudioDeviceInfo.TYPE_TELEPHONY,
        AudioDeviceInfo.TYPE_FM_TUNER,
        AudioDeviceInfo.TYPE_REMOTE_SUBMIX,
    )

    @Test
    fun `the inputs of the phone itself are no external microphone`() {
        assertFalse(SipAudioRecordRouting.hasExternalMic(ownInputs))
        assertFalse(SipAudioRecordRouting.hasExternalMic(emptyList()))
    }

    @Test
    fun `a connected headset is an external microphone`() {
        for (type in listOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
        )) {
            assertTrue("type=$type", SipAudioRecordRouting.hasExternalMic(ownInputs + type))
        }
    }
}
