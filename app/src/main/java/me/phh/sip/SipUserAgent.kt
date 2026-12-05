// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.content.Context
import android.os.Build
import android.telephony.CarrierConfigManager
import android.telephony.Rlog
import android.telephony.TelephonyManager

object SipUserAgent {
    const val FALLBACK = "SM-A546B-YY Samsung IMS 7.0"

    private val TOKEN = Regex("#([A-Z]+)#")

    /**
     * The User-Agent for [subId]: the CarrierConfig ims_user_agent_string template with its
     * #TOKEN# fields filled in, or [FALLBACK] when the carrier sets no template of its own or
     * the template expands to nothing. [previous] is the value in use so far; the result is
     * logged only when it differs.
     */
    fun resolve(
        tag: String,
        context: Context,
        subId: Int,
        telephonyManager: TelephonyManager,
        previous: String,
    ): String {
        val key = CarrierConfigManager.Ims.KEY_IMS_USER_AGENT_STRING
        val template = try {
            context.getSystemService(CarrierConfigManager::class.java)
                ?.getConfigForSubId(subId, key)
                ?.getString(key)
        } catch (t: Throwable) {
            Rlog.w(tag, "Could not read $key from CarrierConfig", t)
            null
        }?.trim().orEmpty()
        val platformDefault = try {
            CarrierConfigManager.getDefaultConfig().getString(key).orEmpty()
        } catch (_: Throwable) {
            ""
        }

        val resolved = if (template.isEmpty() || template == platformDefault) {
            FALLBACK
        } else {
            expand(template, tokenValues(telephonyManager)).trim().ifEmpty { FALLBACK }
        }
        if (resolved != previous) {
            Rlog.i(tag, "SIP User-Agent for subId=$subId: \"$resolved\" (carrier template=\"$template\")")
        }
        return resolved
    }

    internal fun expand(template: String, values: Map<String, String>): String =
        TOKEN.replace(template) { match -> values[match.groupValues[1]] ?: match.value }

    private fun tokenValues(telephonyManager: TelephonyManager): Map<String, String> {
        val voiceCapable = try {
            telephonyManager.isDeviceVoiceCapable
        } catch (_: Throwable) {
            true
        }
        val operator = try {
            telephonyManager.simOperatorName?.takeIf { it.isNotBlank() }
                ?: telephonyManager.simOperator
        } catch (_: Throwable) {
            null
        }
        return mapOf(
            "MANUFACTURER" to Build.MANUFACTURER,
            "MODEL" to Build.MODEL,
            "AV" to Build.VERSION.RELEASE,
            "BUILD" to Build.ID,
            "TYPE" to if (voiceCapable) "Android_Phone" else "Android_Tablet",
            "OPERATOR" to operator.orEmpty(),
        ).mapValues { (_, value) -> value.orEmpty().filterNot(Char::isWhitespace) }
    }
}
