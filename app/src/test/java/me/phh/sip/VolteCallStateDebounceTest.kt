// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VolteCallStateDebounceTest {
    private val scheduled = mutableListOf<Pair<Runnable, Long>>()
    private val written = mutableListOf<Boolean>()
    private var writeWorks = true
    private val debounce = VolteCallStateDebounce(
        endDelayMs = 1_000L,
        postDelayed = { runnable, delayMs -> scheduled += runnable to delayMs },
        removeCallbacks = { runnable -> scheduled.removeAll { it.first === runnable } },
        write = { active, _ ->
            if (writeWorks) written += active
            writeWorks
        },
    )

    private fun runScheduled() {
        val due = scheduled.toList()
        scheduled.clear()
        due.forEach { it.first.run() }
    }

    @Test
    fun `a call start is published at once`() {
        debounce.update(active = true, reason = "connected") { false }

        assertEquals(listOf(true), written)
        assertTrue(scheduled.isEmpty())
    }

    @Test
    fun `the end is published after the delay if the slots stayed empty`() {
        debounce.update(active = true, reason = "connected") { false }
        debounce.update(active = false, reason = "ended") { true }

        assertEquals(listOf(true), written)
        assertEquals(listOf(1_000L), scheduled.map { it.second })
        runScheduled()
        assertEquals(listOf(true, false), written)
    }

    @Test
    fun `a call back within the delay cancels the end`() {
        debounce.update(active = true, reason = "connected") { false }
        debounce.update(active = false, reason = "hold swap") { true }
        val end = scheduled.single().first
        debounce.update(active = true, reason = "resumed") { false }

        assertTrue(scheduled.isEmpty())
        end.run()
        assertEquals(listOf(true), written)
    }

    @Test
    fun `the end is dropped if a call is back when the delay runs out`() {
        debounce.update(active = true, reason = "connected") { false }
        debounce.update(active = false, reason = "swap") { false }
        runScheduled()

        assertEquals(listOf(true), written)
    }

    @Test
    fun `idle updates schedule one end, and none without a published call`() {
        debounce.update(active = false, reason = "idle") { true }
        assertTrue(scheduled.isEmpty())

        debounce.update(active = true, reason = "connected") { false }
        debounce.update(active = false, reason = "ended") { true }
        debounce.update(active = false, reason = "ended again") { true }
        assertEquals(1, scheduled.size)
    }

    @Test
    fun `reset publishes idle whatever was published, and cancels a pending end`() {
        debounce.reset("IMS start")
        debounce.update(active = true, reason = "connected") { false }
        debounce.update(active = false, reason = "ended") { true }
        debounce.reset("IMS start")

        assertTrue(scheduled.isEmpty())
        assertEquals(listOf(false, true, false), written)
        debounce.reset("IMS start")
        assertEquals(listOf(false, true, false, false), written)
    }

    @Test
    fun `a value that could not be written is written on the next update`() {
        writeWorks = false
        debounce.update(active = true, reason = "connected") { false }
        writeWorks = true
        debounce.update(active = true, reason = "still connected") { false }

        assertEquals(listOf(true), written)
    }
}
