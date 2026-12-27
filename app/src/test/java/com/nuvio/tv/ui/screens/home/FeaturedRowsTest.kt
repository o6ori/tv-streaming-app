package com.nuvio.tv.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Test

class FeaturedRowsTest {
    private val gap = 12f
    private val poster = 150f
    private val frame = 400f

    /** Where a poster is drawn: its place in the row plus the room made for the frame. */
    private fun drawnAt(index: Int, position: Float, open: Float = 1f): Float =
        (index - position) * (poster + gap) + featuredCardShift(index, position, { frame - poster }, open)

    @Test fun `at rest the next poster stands right after the frame`() {
        assertEquals(0f, drawnAt(3, 3f), 0.01f)
        assertEquals(frame + gap, drawnAt(4, 3f), 0.01f)
        assertEquals(frame + gap + poster + gap, drawnAt(5, 3f), 0.01f)
        assertEquals(-(poster + gap), drawnAt(2, 3f), 0.01f)
    }

    @Test fun `halfway the posters keep their distance and slide without a jump`() {
        assertEquals(frame - poster + (poster + gap) / 2, drawnAt(4, 3.5f), 0.01f)
        assertEquals(poster + gap, drawnAt(5, 3.5f) - drawnAt(4, 3.5f), 0.01f)
        assertEquals(drawnAt(5, 3f), drawnAt(5, 3.0001f), 0.1f)
        assertEquals(drawnAt(5, 4f), drawnAt(5, 3.9999f), 0.1f)
        assertEquals(frame + gap, drawnAt(5, 4f), 0.01f)
    }

    @Test fun `a card as wide as the frame makes no room of its own`() {
        val extra = { index: Int -> if (index == 1) 0f else 250f }
        assertEquals(0f, featuredCardShift(2, 1f, extra, 1f), 0.01f)
        assertEquals(125f, featuredCardShift(2, 1.5f, extra, 1f), 0.01f)
        assertEquals(125f, featuredCardShift(3, 1.5f, extra, 1f), 0.01f)
    }

    @Test fun `a row that is not the chosen one stands closed`() {
        assertEquals(poster + gap, drawnAt(4, 3f, open = 0f), 0.01f)
        assertEquals(0f, featuredOpenness(2, 1f), 0.01f)
        assertEquals(1f, featuredOpenness(1, 1f), 0.01f)
        assertEquals(0.25f, featuredOpenness(2, 1.25f), 0.01f)
    }

    @Test fun `rows below the chosen one leave room for its details`() {
        assertEquals(0f, featuredRowShift(1, 1f, 70f), 0.01f)
        assertEquals(70f, featuredRowShift(2, 1f, 70f), 0.01f)
        assertEquals(35f, featuredRowShift(2, 1.5f, 70f), 0.01f)
        assertEquals(70f, featuredRowShift(3, 1.5f, 70f), 0.01f)
    }

    @Test fun `the poster under the frame is hidden and comes back when the row is left`() {
        assertEquals(0f, featuredCardAlpha(3, 3f, 1f), 0.01f)
        assertEquals(1f, featuredCardAlpha(4, 3f, 1f), 0.01f)
        assertEquals(1f, featuredCardAlpha(3, 3f, 0f), 0.01f)
        assertEquals(1f, featuredCardAlpha(4, 3.5f, 1f), 0.01f)
        assertEquals(0.5f, featuredCardAlpha(3, 3f, 0.5f), 0.01f)
    }

    @Test fun `the scroll asked for is worked out from where the card really stands`() {
        val places = listOf(FeaturedPlace(0f, 0f), FeaturedPlace(162f, 250f), FeaturedPlace(324f, 250f))
        assertEquals(162f, featuredScrollDistance(seenAt = 412f, places), 0.01f)
        assertEquals(324f, featuredScrollDistance(seenAt = 575f, places), 0.01f)
        assertEquals(0f, featuredScrollDistance(seenAt = 0.4f, places), 0.01f)
        assertEquals(30f, featuredScrollDistance(seenAt = 30f, emptyList()), 0.01f)
    }
}
