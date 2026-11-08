//SPDX-License-Identifier: GPL-2.0
package me.phh.ims

import android.os.SystemProperties

object PhhImsMasterSwitch {
    const val PROP_ENABLED = "persist.sys.phhims.enabled"

    fun isEnabled(
        getBoolean: (String, Boolean) -> Boolean = SystemProperties::getBoolean,
    ): Boolean = getBoolean(PROP_ENABLED, true)
}
