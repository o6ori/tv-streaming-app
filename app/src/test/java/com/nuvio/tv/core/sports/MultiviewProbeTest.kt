package com.nuvio.tv.core.sports

import org.junit.Assert.assertEquals
import org.junit.Test

class MultiviewProbeTest {
    private val good = MultiviewReading(decoders = 4, refused = false, shown = 36_000, dropped = 100, memoryLow = false)

    @Test
    fun `two games only where everything held`() {
        assertEquals(MultiviewSupport.TWO, multiviewSupport(good))
        assertEquals("one decoder", MultiviewSupport.SWITCH_ONLY, multiviewSupport(good.copy(decoders = 1)))
        assertEquals("a refused second decoder", MultiviewSupport.SWITCH_ONLY, multiviewSupport(good.copy(refused = true)))
        assertEquals("low memory", MultiviewSupport.SWITCH_ONLY, multiviewSupport(good.copy(memoryLow = true)))
        assertEquals("1 in 100 dropped", MultiviewSupport.SWITCH_ONLY, multiviewSupport(good.copy(shown = 990, dropped = 10)))
        assertEquals("nothing was shown", MultiviewSupport.SWITCH_ONLY, multiviewSupport(good.copy(shown = 0, dropped = 0)))
    }
}
