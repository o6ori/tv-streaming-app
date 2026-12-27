package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadingWaitTest {
    private companion object {
        // The wait is one for the whole app, so its clock may not go back between tests.
        var now = 10_000_000L
    }

    private fun after(ms: Long): Float {
        // A cover that is up looks every frame.
        repeat((ms / 100).toInt()) { now += 100; LoadingWait.elapsed(now) }
        return LoadingWait.fill(now)
    }

    private fun aNewPress() { now += LoadingWait.BREAK_MS + 100 }

    @Test
    fun `the line fills fast at first and is never full before the picture`() {
        aNewPress()
        assertEquals(0f, LoadingWait.fill(now), 0.001f)
        val six = after(6_000)
        assertTrue("$six", six in 0.6f..0.75f)
        assertTrue(after(60_000) in 0.94f..0.951f)
    }

    @Test
    fun `the next page's cover goes on where the last one was`() {
        aNewPress()
        val before = after(3_000)
        now += 400
        assertTrue(LoadingWait.fill(now) > before)
    }

    @Test
    fun `another film starts at nothing`() {
        aNewPress()
        after(5_000)
        aNewPress()
        assertEquals(0f, LoadingWait.fill(now), 0.001f)
    }

    @Test
    fun `words come only when it takes long`() {
        aNewPress()
        after(11_000)
        assertFalse(LoadingWait.isLong(now))
        after(1_500)
        assertTrue(LoadingWait.isLong(now))
    }
}
