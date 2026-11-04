//SPDX-License-Identifier: GPL-2.0
package me.phh.ims

import android.os.SystemProperties

/**
 * persist.sys.phhims.enabled (default true) turns the whole IMS stack on or off; when on, the
 * SIM's VoLTE switch decides whether it registers. Off, the MMTEL feature stays unavailable and
 * telephony keeps everything on CS. Read at service start: a change takes effect after a reboot.
 */
object PhhImsMasterSwitch {
    const val PROP_ENABLED = "persist.sys.phhims.enabled"

    fun isEnabled(): Boolean = SystemProperties.getBoolean(PROP_ENABLED, true)
}
