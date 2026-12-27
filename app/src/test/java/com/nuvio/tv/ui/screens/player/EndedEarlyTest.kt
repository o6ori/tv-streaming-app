package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EndedEarlyTest {
    private val minute = 60_000L

    @Test
    fun `a stream that dies in the middle ended early`() {
        assertTrue(endedEarly(12 * minute, 45 * minute))
        assertTrue(endedEarly(0L, 45 * minute))
        assertTrue(endedEarly(100 * minute, 120 * minute))
    }

    @Test
    fun `the end, and the credits skipped, are a finish`() {
        assertFalse(endedEarly(45 * minute, 45 * minute))
        assertFalse(endedEarly(40 * minute, 45 * minute))
        assertFalse(endedEarly(46 * minute, 45 * minute))
    }

    @Test
    fun `no length, or a notice clip, is not judged here`() {
        assertFalse(endedEarly(12 * minute, 0L))
        assertFalse(endedEarly(10_000L, 60_000L))
    }

    @Test
    fun `sound gone and the picture still for three seconds is told once`() {
        val dry = RanDry()
        assertFalse(dry.tick(0, soundEnded = false, framesShown = 100))
        assertFalse(dry.tick(500, soundEnded = true, framesShown = 100))
        assertFalse(dry.tick(3_000, soundEnded = true, framesShown = 100))
        assertTrue(dry.tick(3_600, soundEnded = true, framesShown = 100))
        assertFalse(dry.tick(9_000, soundEnded = true, framesShown = 100))
    }

    @Test
    fun `a film whose sound track is the shorter one keeps playing`() {
        val dry = RanDry()
        for (step in 0..60) assertFalse(dry.tick(step * 500L, soundEnded = true, framesShown = step * 12))
    }
}
