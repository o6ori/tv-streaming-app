package com.nuvio.tv.ui.screens.home

import androidx.compose.ui.unit.Constraints
import org.junit.Assert.assertEquals
import org.junit.Test

class WholeLinesTest {
    @Test
    fun `a line that does not fit is left out`() {
        // Continue watching: three lines of facts left half a line for the description.
        assertEquals(0, wholeLinesHeight(room = 11, line = 20f))
        assertEquals(20, wholeLinesHeight(room = 38, line = 20f))
        assertEquals("a rounding pixel is no reason to drop a line", 39, wholeLinesHeight(room = 39, line = 20f))
        assertEquals(40, wholeLinesHeight(room = 40, line = 20f))
        assertEquals(40, wholeLinesHeight(room = 55, line = 20f))
    }

    @Test
    fun `without a limit or a known line nothing changes`() {
        assertEquals(Constraints.Infinity, wholeLinesHeight(Constraints.Infinity, 20f))
        assertEquals(33, wholeLinesHeight(33, 0f))
    }
}
