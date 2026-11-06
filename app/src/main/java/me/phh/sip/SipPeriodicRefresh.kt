// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

// With sec-agree a refresh reusing the SPIs is rejected (TS 33.203): register again on new SAs.
internal enum class SipPeriodicRefresh {
    RECONNECT,
    REFRESH,
    REREGISTER_ON_NEW_SAS,
    REREGISTER_AFTER_CALL,
    ;

    companion object {
        fun of(registered: Boolean, secAgree: Boolean, callInProgress: Boolean): SipPeriodicRefresh =
            when {
                !registered -> RECONNECT
                !secAgree -> REFRESH
                callInProgress -> REREGISTER_AFTER_CALL
                else -> REREGISTER_ON_NEW_SAS
            }
    }
}
