// SPDX-License-Identifier: GPL-2.0
package me.phh.ims

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class OutgoingCallsTest {
    private val calls = OutgoingCalls()

    private fun call(id: String?) = OutgoingCall().also {
        it.sipCallId = id
        calls.add(it)
    }

    @Test
    fun `the held call is still found after the second call ended`() {
        val first = call("a")
        val second = call("b")
        assertSame(second, calls.takeEnded("b", isOutgoingFailure = false))
        assertSame(first, calls.takeEnded("a", isOutgoingFailure = false))
    }

    @Test
    fun `the held call can end first`() {
        val first = call("a")
        val second = call("b")
        assertSame(first, calls.takeEnded("a", isOutgoingFailure = false))
        assertSame(second, calls.find("b"))
    }

    @Test
    fun `an end is reported once`() {
        call("a")
        calls.takeEnded("a", isOutgoingFailure = true)
        assertNull(calls.takeEnded("a", isOutgoingFailure = false))
    }

    @Test
    fun `a failure before the Call-ID is known belongs to the latest call`() {
        call("a")
        val second = call(null)
        assertNull(calls.takeEnded("other", isOutgoingFailure = false))
        assertSame(second, calls.takeEnded("other", isOutgoingFailure = true))
    }

    @Test
    fun `a failure of an unknown call does not end a call with a Call-ID`() {
        call("a")
        assertNull(calls.takeEnded("other", isOutgoingFailure = true))
    }

    @Test
    fun `an end without a Call-ID belongs to the call being set up`() {
        call("a").progressReported = true
        val second = call("b")
        assertSame(second, calls.takeEnded(null, isOutgoingFailure = false))
        assertNull(calls.takeEnded(null, isOutgoingFailure = true))
    }

    @Test
    fun `takeAll empties the list`() {
        val first = call("a")
        val second = call(null)
        assertEquals(listOf(first, second), calls.takeAll())
        assertNull(calls.takeEnded(null, isOutgoingFailure = true))
    }
}
