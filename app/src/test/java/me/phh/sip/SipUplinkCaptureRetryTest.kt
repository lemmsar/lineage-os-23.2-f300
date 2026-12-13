// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SipUplinkCaptureRetryTest {
    private var active = true
    private val sleeps = mutableListOf<Long>()

    private fun readPcm(read: () -> Int): Int =
        SipUplinkCaptureRetry.readPcm(read = read, isActive = { active }, sleep = { sleeps += it })

    private fun run(capture: () -> Boolean): Boolean =
        SipUplinkCaptureRetry.run(
            logTag = "test",
            isActive = { active },
            sleep = { sleeps += it },
            capture = capture,
        )

    @Test
    fun `audio and errors are returned at once`() {
        assertEquals(640, readPcm { 640 })
        assertEquals(-6, readPcm { -6 })
        assertEquals(emptyList<Long>(), sleeps)
    }

    @Test
    fun `an empty read is repeated with a pause`() {
        val results = ArrayDeque(listOf(0, 0, 320))
        assertEquals(320, readPcm { results.removeFirst() })
        assertEquals(2, sleeps.size)
        assertTrue(sleeps.all { it > 0 })
    }

    @Test
    fun `empty reads without end are a failure`() {
        var reads = 0
        assertEquals(0, readPcm { reads++; 0 })
        assertEquals(SipUplinkCaptureRetry.MAX_EMPTY_READS_IN_A_ROW, reads)
    }

    @Test
    fun `empty reads stop with the call`() {
        var reads = 0
        assertEquals(0, readPcm { if (++reads == 3) active = false; 0 })
        assertEquals(3, reads)
    }

    @Test
    fun `a call that ends normally opens the microphone once`() {
        var opened = 0
        assertTrue(run { opened++; active = false; true })
        assertEquals(1, opened)
        assertEquals(emptyList<Long>(), sleeps)
    }

    @Test
    fun `a failed microphone is opened again in the same call`() {
        var opened = 0
        assertTrue(
            run {
                opened++
                if (opened == 4) active = false
                opened == 1 || opened == 4
            },
        )
        assertEquals(4, opened)
        assertEquals(listOf(200L, 400L, 600L), sleeps)
    }

    @Test
    fun `a microphone that never works is given up`() {
        var opened = 0
        assertFalse(run { opened++; false })
        assertEquals(SipUplinkCaptureRetry.MAX_FAILURES_IN_A_ROW, opened)
    }

    @Test
    fun `audio in between starts the count again`() {
        var opened = 0
        assertFalse(run { opened++; opened == 9 })
        assertEquals(9 + SipUplinkCaptureRetry.MAX_FAILURES_IN_A_ROW - 1, opened)
    }

    @Test
    fun `the microphone stays closed after the call`() {
        active = false
        var opened = 0
        assertTrue(run { opened++; true })
        assertEquals(0, opened)
    }
}
