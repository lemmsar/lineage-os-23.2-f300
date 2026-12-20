// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeldCallAutoResumeTest {
    @Test
    fun `a request during the resume gets its result`() {
        val results = mutableListOf<Boolean>()
        val resume = HeldCallAutoResume("call1")

        assertTrue(resume.join { results += it })
        resume.end().forEach { it(true) }
        resume.end().forEach { it(false) }

        assertEquals(listOf(true), results)
    }

    @Test
    fun `a request after the resume is not taken`() {
        val resume = HeldCallAutoResume("call1")

        assertTrue(resume.end().isEmpty())
        assertFalse(resume.join { error("not called") })
    }

    @Test
    fun `it is running until its result, and only for its call`() {
        val autoResume = HeldCallAutoResume("call1")
        assertTrue(autoResume.isRunning("call1"))
        assertFalse(autoResume.isRunning("call2"))
        autoResume.end()
        assertFalse(autoResume.isRunning("call1"))
    }
}
