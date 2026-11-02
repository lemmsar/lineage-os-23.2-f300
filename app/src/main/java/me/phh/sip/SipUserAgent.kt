// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.content.Context
import android.os.Build
import android.telephony.CarrierConfigManager
import android.telephony.Rlog
import android.telephony.TelephonyManager

/**
 * User-Agent header of the SIP messages this stack sends.
 *
 * The carrier sets it through CarrierConfig ims.ims_user_agent_string, a
 * template with #TOKEN# placeholders (CarrierConfigManager.Ims). When the
 * carrier does not set it (empty, or left at the platform default template)
 * the stack keeps sending the string it always sent, which the carriers it was
 * tested on accept.
 *
 * Tokens, whitespace stripped from every value:
 *   #MANUFACTURER#  ro.product.manufacturer
 *   #MODEL#         ro.product.model
 *   #AV#            ro.build.version.release
 *   #BUILD#         ro.build.id
 *   #TYPE#          Android_Phone, or Android_Tablet on a device without voice
 *   #OPERATOR#      SIM service provider name, else the SIM MCC/MNC
 * Unknown tokens are left as they are.
 */
object SipUserAgent {
    const val FALLBACK = "SM-A546B-YY Samsung IMS 7.0"

    private val TOKEN = Regex("#([A-Z]+)#")

    @Volatile
    var current: String = FALLBACK
        private set

    fun refresh(
        tag: String,
        context: Context,
        subId: Int,
        telephonyManager: TelephonyManager,
    ) {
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
        if (resolved != current) {
            Rlog.i(tag, "SIP User-Agent for subId=$subId: \"$resolved\" (carrier template=\"$template\")")
        }
        current = resolved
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
