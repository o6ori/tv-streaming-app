package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoadingSpeedTest {
    @Test
    fun `nothing is said until one second of data exists`() {
        val speed = LoadingSpeed()
        assertNull(speed.sample(0, 0))
        // Waiting for the first byte is not loading slowly.
        assertNull(speed.sample(4_000, 100_000))
        assertNull(speed.sample(4_900, 9_000_000))
        assertEquals(80.0, speed.sample(5_000, 10_100_000)!!, 0.01)
    }

    @Test
    fun `another source starts again from nothing`() {
        val speed = LoadingSpeed()
        speed.sample(0, 1)
        assertEquals(8.0, speed.sample(1_000, 1_000_001)!!, 0.01)
        assertNull(speed.sample(1_500, 0))
        assertNull(speed.sample(2_000, 500_000))
        assertEquals(4.0, speed.sample(3_000, 1_000_000)!!, 0.01)
    }

    @Test
    fun `a source that sends nothing more says nothing`() {
        val speed = LoadingSpeed()
        speed.sample(0, 500)
        assertNull(speed.sample(3_000, 500))
    }
}
