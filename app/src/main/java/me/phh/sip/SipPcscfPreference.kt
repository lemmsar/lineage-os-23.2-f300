// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.net.InetAddress

/**
 * A configured P-CSCF that takes precedence over the advertised ones: the test override always,
 * the carrier policy address only when the network gave no P-CSCF in PCO.
 */
internal object SipPcscfPreference {
    enum class Source { OVERRIDE, CARRIER_POLICY }

    /** [address] is null when [wanted] is not a numeric address. */
    data class Choice(val wanted: String, val source: Source, val address: InetAddress?)

    fun choose(override: String?, policyAddress: String, networkGavePcscfs: Boolean): Choice? {
        val (wanted, source) = when {
            !override.isNullOrEmpty() -> override to Source.OVERRIDE
            policyAddress.isNotEmpty() && !networkGavePcscfs -> policyAddress to Source.CARRIER_POLICY
            else -> return null
        }
        return Choice(wanted, source, numericAddress(wanted))
    }

    // Literal addresses only, so that InetAddress.getByName() does no DNS lookup.
    fun isNumericAddress(value: String): Boolean =
        IPV4.matchEntire(value)?.groupValues?.drop(1)?.all { it.toInt() <= 255 } == true ||
            (':' in value && IPV6.matches(value))

    private fun numericAddress(value: String): InetAddress? =
        value.takeIf(::isNumericAddress)?.let { runCatching { InetAddress.getByName(it) }.getOrNull() }

    private val IPV4 = Regex("([0-9]{1,3})\\.([0-9]{1,3})\\.([0-9]{1,3})\\.([0-9]{1,3})")
    private val IPV6 = Regex("[0-9a-fA-F:.]+")
}
