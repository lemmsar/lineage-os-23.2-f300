// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

/**
 * What the periodic REGISTER alarm does. Without a registration it connects again. With
 * sec-agree a refresh on the current security associations would need new SPIs and a new
 * protected client port (TS 33.203), and repeated SPIs are rejected: register again on new SAs
 * instead, and not during a call.
 */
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
