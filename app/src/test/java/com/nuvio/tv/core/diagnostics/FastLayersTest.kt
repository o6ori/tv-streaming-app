package com.nuvio.tv.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FastLayersTest {
    @Test
    fun `only Android 9 needs it, and it can be left out`() {
        assertEquals(listOf(28), (24..37).filter { FastLayers.isNeeded(it, setting = "") })
        assertTrue(FastLayers.isNeeded(28, setting = null))
        assertFalse(FastLayers.isNeeded(28, setting = "0"))
    }

    @Test
    fun `it opens the two drawing classes and nothing else`() {
        assertEquals(listOf("Landroid/view/RenderNode;", "Landroid/view/DisplayListCanvas;", "Ldalvik/system/VMRuntime;"), FastLayers.OPENED.toList())
    }
}
