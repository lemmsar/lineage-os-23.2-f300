//SPDX-License-Identifier: GPL-2.0
package me.phh.ims

import android.os.SystemProperties

object PhhImsMasterSwitch {
    const val PROP_ENABLED = "persist.sys.phhims.enabled"

    /** False only when [PROP_ENABLED] is set to false; read again on every call. */
    fun isEnabled(
        getBoolean: (String, Boolean) -> Boolean = SystemProperties::getBoolean,
    ): Boolean = getBoolean(PROP_ENABLED, true)
}
