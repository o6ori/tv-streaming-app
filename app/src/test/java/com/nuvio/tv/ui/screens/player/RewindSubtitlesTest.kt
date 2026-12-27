package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RewindSubtitlesTest {
    private val rewind = RewindSubtitles()
    private fun seek(from: Long, to: Long, on: Boolean = false, enabled: Boolean = true, stream: String = "a") =
        rewind.onSeek(from, to, subtitlesOn = on, enabled = enabled, stream = stream)

    @Test fun `a short jump back shows them until the spot is passed again`() {
        assertTrue(seek(100_000, 90_000))
        assertFalse(rewind.onPosition(95_000, "a"))
        assertTrue(rewind.onPosition(100_000, "a"))
        assertFalse(rewind.onPosition(101_000, "a"))
    }

    @Test fun `forward, long and switched off jumps show nothing`() {
        assertFalse(seek(100_000, 110_000))
        assertFalse(seek(200_000, 100_000))
        assertFalse(seek(100_000, 90_000, enabled = false))
        assertFalse(seek(100_000, 99_600))
    }

    @Test fun `subtitles already on are left alone`() {
        assertFalse(seek(100_000, 90_000, on = true))
        assertFalse(rewind.onPosition(100_000, "a"))
    }

    @Test fun `going back again keeps the first spot`() {
        assertTrue(seek(100_000, 90_000))
        assertFalse(seek(92_000, 82_000, on = true))
        assertFalse(rewind.onPosition(93_000, "a"))
        assertTrue(rewind.onPosition(100_000, "a"))
    }

    @Test fun `once the viewer chooses, the choice stays`() {
        assertTrue(seek(100_000, 90_000))
        rewind.cancel()
        assertFalse(rewind.onPosition(100_000, "a"))
    }

    @Test fun `another stream keeps its own subtitles`() {
        assertTrue(seek(100_000, 90_000))
        assertFalse(rewind.onPosition(120_000, "b"))
        assertFalse(rewind.onPosition(120_000, "a"))
    }

    @Test fun `going far back ends it`() {
        assertTrue(seek(100_000, 90_000))
        seek(92_000, 1_000, on = true)
        assertTrue(rewind.onPosition(1_500, "a"))
    }
}
