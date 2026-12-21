// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

/**
 * A REGISTER over UDP is sent again when its answer is late (timer E), and the P-CSCF answers a
 * copy that comes after its final answer with that answer again. Such a copy can arrive after the
 * next REGISTER was sent, or after its first copy was handled.
 */
internal object SipRegisterAnswerFilter {
    /** The CSeq number of an answer to a REGISTER, or null for any other message. */
    fun registerCseq(message: SipMessage?): Int? {
        val response = message as? SipResponse ?: return null
        val cseq = response.headers["cseq"]?.firstOrNull()?.trim() ?: return null
        val parts = cseq.split(Regex("\\s+"), limit = 2)
        if (!parts.getOrNull(1).orEmpty().trim().equals("REGISTER", ignoreCase = true)) return null
        return parts[0].toIntOrNull()
    }

    /**
     * Whether [message] is a copy that needs no handling: an answer to a REGISTER sent before the
     * one with [lastCseq], or a final answer for a CSeq up to [answeredCseq], whose final answer
     * was handled already.
     */
    fun answersEarlierRegister(message: SipMessage?, lastCseq: Int, answeredCseq: Int = 0): Boolean {
        val cseq = registerCseq(message) ?: return false
        return cseq < lastCseq || ((message as SipResponse).statusCode >= 200 && cseq <= answeredCseq)
    }
}
