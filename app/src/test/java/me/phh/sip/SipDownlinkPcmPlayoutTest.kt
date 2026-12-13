// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SipDownlinkPcmPlayoutTest {
    private val callStopped = AtomicBoolean(false)
    private val callGeneration = AtomicInteger(5)
    private val buffers = SipDownlinkPcmPlayoutBuffers.create(SipAudioCodecs.AMR_NB)

    /** Records what each output took. [onWrite] gets the number of the write and the size. */
    private inner class FakeOutput(
        private val onReplace: () -> Unit = {},
        private val onWrite: (Int, Int) -> Int,
    ) : SipDownlinkPcmOutput {
        val taken = mutableListOf(mutableListOf<Byte>())
        var writes = 0
        var released = 0

        override fun write(pcm: ByteArray, offset: Int, size: Int): Int {
            val result = onWrite(++writes, size)
            if (result > 0) taken.last() += pcm.slice(offset until offset + result)
            return result
        }

        override fun replace() {
            onReplace()
            taken += mutableListOf<Byte>()
        }

        override fun stop() {}

        override fun release() {
            released++
        }
    }

    private fun frame(value: Int): ByteArray = ByteArray(buffers.frameBytes) { value.toByte() }

    private fun play(output: FakeOutput, clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
        val playout = SipDownlinkPcmPlayout.start(
            logTag = "test",
            output = output,
            audioCodec = SipAudioCodecs.AMR_NB,
            buffers = buffers,
            echoCancellation = SipEchoCancellationSession("test"),
            callStopped = callStopped,
            callGeneration = callGeneration,
            generation = 5,
            elapsedRealtimeMs = clock,
        )
        playout.join(10_000)
        assertFalse("playout has to end", playout.isAlive)
        assertFalse(buffers.running.get())
    }

    @Test
    fun `frames reach a working output unchanged and in order`() {
        (1..4).forEach { buffers.pcmQueue.add(frame(it)) }
        val output = FakeOutput { write, size -> if (write == 4) callStopped.set(true); size }
        play(output)
        assertEquals(1, output.taken.size)
        assertArrayEquals(
            frame(1) + frame(2) + frame(3) + frame(4),
            output.taken.single().toByteArray(),
        )
    }

    @Test
    fun `the rest of a short write follows`() {
        (1..3).forEach { buffers.pcmQueue.add(frame(it)) }
        val output = FakeOutput { write, size ->
            if (write == 4) callStopped.set(true)
            if (write == 1) size / 2 else size
        }
        play(output)
        assertArrayEquals(frame(1) + frame(2) + frame(3), output.taken.single().toByteArray())
    }

    @Test
    fun `a dead output is replaced and the sound goes on`() {
        (1..3).forEach { buffers.pcmQueue.add(frame(it)) }
        val output = FakeOutput { write, size ->
            if (write == 4) callStopped.set(true)
            if (write == 2) -6 else size
        }
        play(output)
        assertEquals(listOf(frame(1).size, 2 * frame(1).size), output.taken.map { it.size })
    }

    @Test
    fun `an output that throws is replaced as well`() {
        val output = FakeOutput { write, size ->
            if (write == 2) callStopped.set(true)
            if (write == 1) throw IllegalStateException("no track") else size
        }
        play(output)
        assertEquals(listOf(0, buffers.frameBytes), output.taken.map { it.size })
    }

    @Test
    fun `an output that takes nothing for a while is replaced`() {
        val output = FakeOutput { write, size ->
            if (write == 11) callStopped.set(true)
            if (write <= 10) 0 else size
        }
        play(output)
        assertEquals(listOf(0, buffers.frameBytes), output.taken.map { it.size })
    }

    @Test
    fun `nothing is replaced when the call ends during a write`() {
        val output = FakeOutput { _, _ -> callStopped.set(true); -6 }
        play(output)
        assertEquals(1, output.writes)
        assertEquals(1, output.taken.size)
        assertEquals(0, output.released)
    }

    @Test
    fun `an output that was created too late is released`() {
        val output = FakeOutput(onReplace = { callGeneration.incrementAndGet() }) { _, _ -> -6 }
        play(output)
        assertEquals(1, output.writes)
        assertEquals(1, output.released)
    }

    @Test
    fun `a change of the media generation during the pause keeps the frame back`() {
        (1..3).forEach { buffers.pcmQueue.add(frame(it)) }
        val output = FakeOutput { _, size -> size }
        var reads = 0
        // The second look at the clock is the one right before the pause.
        play(output) { if (++reads == 2) callGeneration.incrementAndGet(); 0L }
        assertEquals(0, output.writes)
        assertEquals(3, buffers.pcmQueue.size)
    }

    @Test
    fun `a failing replacement is repeated with growing pauses and given up`() {
        val sleeps = mutableListOf<Long>()
        var tries = 0
        val recovery = SipDownlinkOutputRecovery(
            logTag = "test",
            output = FakeOutput(onReplace = { tries++; error("no audio server") }) { _, size -> size },
            isActive = { true },
            sleep = { sleeps += it },
        )
        assertFalse(recovery.replaceFailedOutput())
        assertEquals(SipDownlinkOutputRecovery.MAX_FAILURES_IN_A_ROW, tries)
        assertEquals((1L..9L).map { it * 200 }, sleeps)
    }

    @Test
    fun `working output starts the count again`() {
        val sleeps = mutableListOf<Long>()
        val recovery = SipDownlinkOutputRecovery(
            logTag = "test",
            output = FakeOutput { _, size -> size },
            isActive = { true },
            sleep = { sleeps += it },
        )
        repeat(30) {
            assertTrue(recovery.replaceFailedOutput())
            recovery.outputWorks()
        }
        assertEquals(emptyList<Long>(), sleeps)
    }
}
