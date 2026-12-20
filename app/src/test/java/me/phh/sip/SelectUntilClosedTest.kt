// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ClosedChannelException
import java.nio.channels.DatagramChannel
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectUntilClosedTest {
    private val nowMs = { System.nanoTime() / 1_000_000L }

    private fun channel() =
        DatagramChannel.open().bind(InetSocketAddress(InetAddress.getLoopbackAddress(), 0))

    @Test
    fun `the wait ends when a channel is closed`() {
        for (closed in 0..1) {
            val channels = listOf(channel(), channel())
            var failure: Throwable? = null
            val reader = thread {
                try {
                    selectUntilClosed(channels, closeCheckMs = 50L, nowMs = nowMs)
                } catch (t: Throwable) {
                    failure = t
                }
            }
            Thread.sleep(120L)
            assertTrue(reader.isAlive)
            channels[closed].close()
            reader.join(5_000L)
            assertFalse(reader.isAlive)
            assertTrue("$failure", failure is ClosedChannelException)
            channels.forEach { it.close() }
        }
    }

    @Test
    fun `a datagram is seen after several checks`() {
        val channels = listOf(channel(), channel())
        val sender = channel()
        val target = channels[1].localAddress
        thread {
            Thread.sleep(200L)
            sender.send(ByteBuffer.wrap(byteArrayOf(1)), target)
        }
        assertEquals(1, selectUntilClosed(channels, timeoutMs = 5_000L, closeCheckMs = 20L, nowMs = nowMs))
        (channels + sender).forEach { it.close() }
    }

    @Test
    fun `the limit ends the wait`() {
        val channel = channel()
        val startNs = System.nanoTime()
        assertEquals(-1, selectUntilClosed(listOf(channel), timeoutMs = 150L, closeCheckMs = 40L, nowMs = nowMs))
        assertTrue(System.nanoTime() - startNs >= 140_000_000L)
        channel.close()
    }
}
