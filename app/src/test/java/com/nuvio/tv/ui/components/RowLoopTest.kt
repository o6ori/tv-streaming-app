package com.nuvio.tv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class RowLoopTest {
    @Test fun `only a fresh press on the last of several cards goes back to the start`() {
        assertEquals(true, rowLoops(focused = 9, count = 10, held = false))
        assertEquals("held", false, rowLoops(focused = 9, count = 10, held = true))
        assertEquals("before the end", false, rowLoops(focused = 8, count = 10, held = false))
        assertEquals("a single card", false, rowLoops(focused = 0, count = 1, held = false))
        assertEquals("nothing focused", false, rowLoops(focused = -1, count = 0, held = false))
    }
}
