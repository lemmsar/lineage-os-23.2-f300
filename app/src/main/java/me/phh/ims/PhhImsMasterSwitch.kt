//SPDX-License-Identifier: GPL-2.0
package me.phh.ims

import android.os.SystemProperties

/**
 * Device-level opt-in for the whole IMS stack.
 *
 * persist.sys.phhims.enabled defaults to true; the VoLTE switch of the SIM
 * (telephony enableIms/disableIms) then decides whether the stack registers.
 * Set to false, the MMTEL feature stays STATE_UNAVAILABLE, so telephony never
 * binds IMS calls, SMS or registration to it and everything stays on CS: no IMS
 * bearer request, no SIP REGISTER, no periodic REGISTER alarm.
 *
 * The value is read when the service and its features start, so a change takes
 * effect after a reboot (or a restart of the me.phh.ims process).
 */
object PhhImsMasterSwitch {
    const val PROP_ENABLED = "persist.sys.phhims.enabled"

    fun isEnabled(): Boolean = SystemProperties.getBoolean(PROP_ENABLED, true)
}
