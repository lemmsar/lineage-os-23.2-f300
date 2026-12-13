// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingOutgoingSmsTableTest {
    private val table = PendingOutgoingSmsTable()

    private fun add(callId: String, ref: Int) =
        table.add(PendingOutgoingSms(callId = callId, ref = ref, successCb = {}, failCb = {}))

    @Test
    fun `every message gets the next RP reference, 0 to 255`() {
        val first = PendingOutgoingSmsTable.allocateRef()
        val following = (1..300).map { PendingOutgoingSmsTable.allocateRef() }
        assertEquals((1..300).map { (first + it) % 256 }, following)
    }

    @Test
    fun `a result finds its message by the request it names`() {
        add("a", ref = 1)
        add("b", ref = 2)
        assertEquals("b", table.takeForResult(inReplyTo = "b", ref = 2)?.callId)
        assertEquals("a", table.takeForResult(inReplyTo = "a", ref = 1)?.callId)
        assertNull(table.takeForResult(inReplyTo = "a", ref = 1))
    }

    @Test
    fun `a result without a known request finds its message by the RP reference`() {
        add("a", ref = 1)
        add("b", ref = 2)
        assertEquals("b", table.takeForResult(inReplyTo = null, ref = 2)?.callId)
        // A gateway between the two sides can have changed the Call-ID.
        assertEquals("a", table.takeForResult(inReplyTo = "changed", ref = 1)?.callId)
    }

    @Test
    fun `a late result for an expired message does not complete the next one`() {
        add("a", ref = 1)
        assertEquals("a", table.take("a")?.callId)
        add("b", ref = 2)
        assertNull(table.takeForResult(inReplyTo = "a", ref = 1))
        assertNull(table.takeForResult(inReplyTo = null, ref = 1))
        assertEquals("b", table.takeForResult(inReplyTo = "b", ref = 2)?.callId)
    }

    @Test
    fun `a reference that two waiting messages share decides nothing`() {
        add("a", ref = 1)
        add("b", ref = 1)
        assertNull(table.takeForResult(inReplyTo = null, ref = 1))
        assertEquals("a", table.takeForResult(inReplyTo = "a", ref = 1)?.callId)
        // Completing the first one leaves the reference of the second one usable.
        assertEquals("b", table.takeForResult(inReplyTo = null, ref = 1)?.callId)
    }

    @Test
    fun `every message is taken once`() {
        add("a", ref = 1)
        add("b", ref = 2)
        assertEquals("a", table.take("a")?.callId)
        assertNull(table.take("a"))
        assertEquals(listOf("b"), table.takeAll().map { it.callId })
        assertNull(table.take("b"))
        assertEquals(emptyList<PendingOutgoingSms>(), table.takeAll())
    }
}
